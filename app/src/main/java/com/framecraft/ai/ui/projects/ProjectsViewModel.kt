package com.framecraft.ai.ui.projects

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.framecraft.ai.data.local.db.ProjectDao
import com.framecraft.ai.data.local.db.toDetail
import com.framecraft.ai.data.local.db.toSummary
import com.framecraft.ai.data.local.storage.MediaStoreExporter
import com.framecraft.ai.data.local.storage.ProjectFileManager
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.VideoProjectDetail
import com.framecraft.ai.domain.model.VideoProjectSummary
import com.framecraft.ai.domain.model.WatermarkConfig
import com.framecraft.ai.pipeline.VideoAutomationOrchestrator
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import java.io.File

data class DetailActionFeedback(
    val isRerendering: Boolean = false,
    val rerenderProgress: Float = 0f,
    val rerenderStatus: String = "",
    val snackbarMessage: String? = null
)

class ProjectsViewModel(
    private val projectDao: ProjectDao,
    private val fileManager: ProjectFileManager,
    private val exporter: MediaStoreExporter,
    private val orchestrator: VideoAutomationOrchestrator
) : ViewModel() {

    private val _searchQuery = MutableStateFlow("")
    val searchQuery: StateFlow<String> = _searchQuery.asStateFlow()

    val projects: StateFlow<List<VideoProjectSummary>> = combine(
        projectDao.observeAllProjects().map { list -> list.map { it.toSummary() } },
        _searchQuery
    ) { all, query ->
        val q = query.trim()
        if (q.isEmpty()) all
        else all.filter {
            it.seoTitle.contains(q, ignoreCase = true) ||
                it.topicPrompt.contains(q, ignoreCase = true) ||
                it.niche.contains(q, ignoreCase = true) ||
                it.language.englishName.contains(q, ignoreCase = true)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    private val _detailFeedback = MutableStateFlow(DetailActionFeedback())
    val detailFeedback: StateFlow<DetailActionFeedback> = _detailFeedback.asStateFlow()

    fun setSearchQuery(query: String) {
        _searchQuery.value = query
    }

    fun observeProjectDetail(projectId: String): Flow<VideoProjectDetail?> =
        projectDao.observeProjectWithScenes(projectId).map { it?.toDetail() }

    fun deleteProject(projectId: String, onDeleted: () -> Unit = {}) {
        viewModelScope.launch {
            projectDao.deleteProjectById(projectId)
            fileManager.deleteProjectFiles(projectId)
            onDeleted()
        }
    }

    fun exportVideoToGallery(detail: VideoProjectDetail) {
        val path = detail.videoPath ?: return
        viewModelScope.launch {
            val result = exporter.exportVideoToGallery(File(path), detail.seoTitle)
            _detailFeedback.value = _detailFeedback.value.copy(
                snackbarMessage = result.fold(
                    onSuccess = { "Video saved to Movies/FrameCraftAI" },
                    onFailure = { "Export failed: ${it.message}" }
                )
            )
        }
    }

    fun exportThumbnailToGallery(detail: VideoProjectDetail) {
        val path = detail.thumbnailPath ?: return
        viewModelScope.launch {
            val result = exporter.exportThumbnailToGallery(File(path), detail.seoTitle)
            _detailFeedback.value = _detailFeedback.value.copy(
                snackbarMessage = result.fold(
                    onSuccess = { "16:9 Thumbnail saved to Pictures/FrameCraftAI" },
                    onFailure = { "Export failed: ${it.message}" }
                )
            )
        }
    }

    fun rerenderProjectOffline(
        projectId: String,
        captionStyle: CaptionStyleConfig,
        watermark: WatermarkConfig
    ) {
        if (_detailFeedback.value.isRerendering) return
        viewModelScope.launch {
            _detailFeedback.value = DetailActionFeedback(
                isRerendering = true,
                rerenderProgress = 0.05f,
                rerenderStatus = "Preparing offline re-render..."
            )
            val result = orchestrator.rerenderProject(
                projectId = projectId,
                captionStyle = captionStyle,
                watermark = watermark
            ) { pct, msg ->
                _detailFeedback.value = _detailFeedback.value.copy(
                    rerenderProgress = pct,
                    rerenderStatus = msg
                )
            }
            _detailFeedback.value = DetailActionFeedback(
                isRerendering = false,
                snackbarMessage = result.fold(
                    onSuccess = { "Video & 16:9 thumbnail re-rendered cleanly!" },
                    onFailure = { "Re-render failed: ${it.message}" }
                )
            )
        }
    }

    fun clearSnackbar() {
        _detailFeedback.value = _detailFeedback.value.copy(snackbarMessage = null)
    }

    class Factory(
        private val projectDao: ProjectDao,
        private val fileManager: ProjectFileManager,
        private val exporter: MediaStoreExporter,
        private val orchestrator: VideoAutomationOrchestrator
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            ProjectsViewModel(projectDao, fileManager, exporter, orchestrator) as T
    }
}
