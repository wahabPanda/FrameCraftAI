package com.framecraft.ai.ui.create

import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.framecraft.ai.data.local.storage.ProjectFileManager
import com.framecraft.ai.data.local.vault.ApiVaultStore
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.CaptionPosition
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.PipelineProgressState
import com.framecraft.ai.domain.model.PipelineStage
import com.framecraft.ai.domain.model.SupportedLanguages
import com.framecraft.ai.domain.model.VideoGenerationRequest
import com.framecraft.ai.domain.model.VisualStyle
import com.framecraft.ai.domain.model.WatermarkConfig
import com.framecraft.ai.domain.model.WatermarkMode
import com.framecraft.ai.domain.model.WatermarkPosition
import com.framecraft.ai.pipeline.VideoAutomationOrchestrator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class CreateUiState(
    val niche: String = "Space & Mystery",
    val topicPrompt: String = "",
    val visualStyle: VisualStyle = VisualStyle.CINEMATIC,
    val language: LanguageConfig = SupportedLanguages.presets.first(),
    val targetDurationSeconds: Int = 30,
    val aspectRatio: AspectRatio = AspectRatio.PORTRAIT_9_16,
    val voiceName: String = "Charon",
    val captionStyle: CaptionStyleConfig = CaptionStyleConfig(),
    val watermark: WatermarkConfig = WatermarkConfig(),
    val pipelineState: PipelineProgressState = PipelineProgressState(),
    val validationError: String? = null
)

data class VaultHealthSummary(
    val activeGeminiCount: Int = 0,
    val totalGeminiCount: Int = 0,
    val activeCloudflareCount: Int = 0,
    val totalCloudflareCount: Int = 0
)

class CreateViewModel(
    vaultStore: ApiVaultStore,
    private val fileManager: ProjectFileManager,
    private val orchestrator: VideoAutomationOrchestrator
) : ViewModel() {

    private val _uiState = MutableStateFlow(CreateUiState())
    val uiState: StateFlow<CreateUiState> = _uiState.asStateFlow()

    val vaultHealth: StateFlow<VaultHealthSummary> = combine(
        vaultStore.geminiKeys,
        vaultStore.cloudflareAccounts
    ) { geminiList, cfList ->
        val now = System.currentTimeMillis()
        VaultHealthSummary(
            activeGeminiCount = geminiList.count { it.isAvailableAt(now) },
            totalGeminiCount = geminiList.size,
            activeCloudflareCount = cfList.count { it.isAvailableAt(now) },
            totalCloudflareCount = cfList.size
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), VaultHealthSummary())

    private var activeJob: Job? = null

    fun setNiche(niche: String) {
        _uiState.update { it.copy(niche = niche, validationError = null) }
    }

    fun setTopicPrompt(prompt: String) {
        _uiState.update { it.copy(topicPrompt = prompt, validationError = null) }
    }

    fun setVisualStyle(style: VisualStyle) {
        _uiState.update { it.copy(visualStyle = style) }
    }

    fun setLanguage(language: LanguageConfig) {
        _uiState.update { it.copy(language = language) }
    }

    fun setDurationSeconds(seconds: Int) {
        _uiState.update { it.copy(targetDurationSeconds = seconds) }
    }

    fun setAspectRatio(aspectRatio: AspectRatio) {
        _uiState.update { it.copy(aspectRatio = aspectRatio) }
    }

    fun setVoiceName(voice: String) {
        _uiState.update { it.copy(voiceName = voice) }
    }

    fun updateCaptionStyle(transform: (CaptionStyleConfig) -> CaptionStyleConfig) {
        _uiState.update { it.copy(captionStyle = transform(it.captionStyle)) }
    }

    fun updateWatermark(transform: (WatermarkConfig) -> WatermarkConfig) {
        _uiState.update { it.copy(watermark = transform(it.watermark)) }
    }

    fun setCaptionPosition(position: CaptionPosition) = updateCaptionStyle { it.copy(position = position) }

    fun setWatermarkMode(mode: WatermarkMode) = updateWatermark { it.copy(mode = mode) }

    fun setWatermarkPosition(pos: WatermarkPosition) = updateWatermark { it.copy(position = pos) }

    fun importWatermarkImage(uri: Uri) {
        viewModelScope.launch {
            val savedPath = fileManager.copyPickedWatermarkImage(uri)
            if (savedPath != null) {
                _uiState.update {
                    it.copy(
                        watermark = it.watermark.copy(
                            mode = WatermarkMode.IMAGE,
                            imagePath = savedPath
                        )
                    )
                }
            }
        }
    }

    fun dismissValidationError() {
        _uiState.update { it.copy(validationError = null) }
    }

    fun dismissPipelineOverlay() {
        if (!_uiState.value.pipelineState.isRunning) {
            _uiState.update { it.copy(pipelineState = PipelineProgressState()) }
        }
    }

    fun cancelGeneration() {
        activeJob?.cancel()
    }

    fun startGeneration() {
        val state = _uiState.value
        if (state.pipelineState.isRunning) return

        if (state.topicPrompt.isBlank()) {
            _uiState.update { it.copy(validationError = "Please enter a topic or video prompt first.") }
            return
        }
        if (vaultHealth.value.activeGeminiCount == 0) {
            _uiState.update {
                it.copy(
                    validationError = "No active Gemini API key available. Add or reset a key in the API Vault tab."
                )
            }
            return
        }

        val request = VideoGenerationRequest(
            niche = state.niche.trim().ifEmpty { "General" },
            topicPrompt = state.topicPrompt.trim(),
            visualStyle = state.visualStyle,
            language = state.language,
            targetDurationSeconds = state.targetDurationSeconds,
            aspectRatio = state.aspectRatio,
            voiceName = state.voiceName,
            captionStyle = state.captionStyle,
            watermark = state.watermark
        )

        activeJob = viewModelScope.launch {
            try {
                orchestrator.runFullPipeline(request) { progress ->
                    _uiState.update { it.copy(pipelineState = progress) }
                }
            } catch (_: CancellationException) {
                _uiState.update {
                    it.copy(
                        pipelineState = it.pipelineState.copy(
                            isRunning = false,
                            stage = PipelineStage.CANCELLED
                        )
                    )
                }
            } catch (_: Throwable) {
                // Error already pushed to PipelineProgressState by orchestrator
            }
        }
    }

    class Factory(
        private val vaultStore: ApiVaultStore,
        private val fileManager: ProjectFileManager,
        private val orchestrator: VideoAutomationOrchestrator
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            CreateViewModel(vaultStore, fileManager, orchestrator) as T
    }
}
