package com.framecraft.ai.ui.create

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrandingWatermark
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.MovieCreation
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.CaptionPosition
import com.framecraft.ai.domain.model.PipelineProgressState
import com.framecraft.ai.domain.model.PipelineStage
import com.framecraft.ai.domain.model.SupportedLanguages
import com.framecraft.ai.domain.model.VisualStyle
import com.framecraft.ai.domain.model.WatermarkMode
import com.framecraft.ai.domain.model.WatermarkPosition
import com.framecraft.ai.ui.components.CaptionPreviewBox
import com.framecraft.ai.ui.components.ColorSwatchRow
import com.framecraft.ai.ui.components.LanguagePickerDialog
import com.framecraft.ai.ui.components.StatusPill
import com.framecraft.ai.ui.components.StudioSectionCard
import com.framecraft.ai.ui.theme.ObsidianBg
import com.framecraft.ai.ui.theme.StudioBorder
import com.framecraft.ai.ui.theme.StudioCoral
import com.framecraft.ai.ui.theme.StudioCyan
import com.framecraft.ai.ui.theme.StudioEmerald
import com.framecraft.ai.ui.theme.StudioSurface
import com.framecraft.ai.ui.theme.StudioSurfaceElevated
import java.io.File
import kotlin.math.roundToInt

private val NICHE_PRESETS = listOf(
    "Space & Mystery",
    "History & Heritage",
    "Tech & Future AI",
    "Motivation & Mindset",
    "Science Facts",
    "Finance & Wealth",
    "Health & Longevity",
    "Storytelling"
)

private val DURATION_OPTIONS = listOf(15, 30, 45, 60, 90)

private val CAPTION_TEXT_COLORS = listOf(
    0xFFFFFFFF,
    0xFFFFF59D,
    0xFF80DEEA,
    0xFFA7F3D0
)

private val CAPTION_HIGHLIGHT_COLORS = listOf(
    0xFFFFD54F,
    0xFF22D3EE,
    0xFF34D399,
    0xFFFB7185,
    0xFFFF8A65
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun CreateScreen(
    viewModel: CreateViewModel,
    onOpenVault: () -> Unit,
    onOpenProject: (String) -> Unit
) {
    val state by viewModel.uiState.collectAsState()
    val vaultHealth by viewModel.vaultHealth.collectAsState()

    var showLanguagePicker by remember { mutableStateOf(false) }
    var showVoicePicker by remember { mutableStateOf(false) }

    val logoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            viewModel.importWatermarkImage(uri)
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        // Header + Vault Quick Status
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column {
                    Text(
                        text = "FrameCraft AI",
                        style = MaterialTheme.typography.headlineMedium,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "1-Tap On-Device AI Video Studio",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                Surface(
                    shape = RoundedCornerShape(999.dp),
                    color = StudioSurfaceElevated,
                    border = BorderStroke(1.dp, StudioBorder),
                    modifier = Modifier.clickable { onOpenVault() }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Icon(
                            Icons.Rounded.Key,
                            contentDescription = null,
                            tint = if (vaultHealth.activeGeminiCount > 0) StudioEmerald else StudioCoral,
                            modifier = Modifier.size(16.dp)
                        )
                        Text(
                            text = "${vaultHealth.activeGeminiCount} Gem · ${vaultHealth.activeCloudflareCount} CF",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }
            }
        }

        // Niche & Topic Prompt
        item {
            StudioSectionCard(
                title = "Concept & Prompt",
                subtitle = "Choose a niche and describe your video idea",
                icon = Icons.Rounded.AutoAwesome
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    NICHE_PRESETS.forEach { niche ->
                        val selected = state.niche == niche
                        FilterChip(
                            selected = selected,
                            onClick = { viewModel.setNiche(niche) },
                            label = { Text(niche) },
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        )
                    }
                }

                OutlinedTextField(
                    value = state.topicPrompt,
                    onValueChange = viewModel::setTopicPrompt,
                    label = { Text("Topic / Video Prompt") },
                    placeholder = {
                        Text("e.g., Why black holes bend time near the event horizon — 3 mind-bending facts")
                    },
                    minLines = 3,
                    maxLines = 5,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    listOf(
                        "3 astonishing secrets of deep ocean trenches",
                        "How compound habits silently transform your 20s",
                        "The lost library of Baghdad and golden age inventions"
                    ).forEach { quickIdea ->
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = StudioSurfaceElevated,
                            modifier = Modifier.clickable { viewModel.setTopicPrompt(quickIdea) }
                        ) {
                            Text(
                                text = "Try: ${quickIdea.take(30)}…",
                                style = MaterialTheme.typography.labelSmall,
                                color = StudioCyan,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }
                }
            }
        }

        // Language & Voice Selection
        item {
            StudioSectionCard(
                title = "Language & Gemini TTS Voice",
                subtitle = "Full native script, RTL & complex script support",
                icon = Icons.Rounded.Language
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StudioSurfaceElevated,
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showLanguagePicker = true }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Language",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Text(
                                text = state.language.displayLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.SemiBold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Spacer(Modifier.height(4.dp))
                            StatusPill(
                                text = if (state.language.isRtl) "RTL Script" else "LTR Script",
                                color = if (state.language.isRtl) StudioCyan else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = StudioSurfaceElevated,
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .weight(1f)
                            .clickable { showVoicePicker = true }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = "Gemini Voice",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(4.dp))
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                Icon(
                                    Icons.Rounded.GraphicEq,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(16.dp)
                                )
                                Text(
                                    text = state.voiceName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold
                                )
                            }
                            Spacer(Modifier.height(4.dp))
                            val voiceDesc = SupportedLanguages.voices
                                .firstOrNull { it.id == state.voiceName }
                                ?.description
                                .orEmpty()
                            Text(
                                text = voiceDesc,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Visual Style, Aspect Ratio & Target Duration
        item {
            StudioSectionCard(
                title = "Visual Style & Format",
                subtitle = "Cloudflare Flux visuals + Ken Burns motion",
                icon = Icons.Rounded.Palette
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    VisualStyle.entries.forEach { style ->
                        val selected = state.visualStyle == style
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.primaryContainer else StudioSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else StudioBorder
                            ),
                            modifier = Modifier.clickable { viewModel.setVisualStyle(style) }
                        ) {
                            Column(modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
                                Text(
                                    text = style.displayName,
                                    style = MaterialTheme.typography.bodyMedium,
                                    fontWeight = FontWeight.SemiBold,
                                    color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = style.accentHint,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Text(
                    text = "Aspect Ratio",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    AspectRatio.entries.forEach { ratio ->
                        val selected = state.aspectRatio == ratio
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (selected) MaterialTheme.colorScheme.secondaryContainer else StudioSurfaceElevated,
                            border = BorderStroke(
                                1.dp,
                                if (selected) StudioCyan else StudioBorder
                            ),
                            modifier = Modifier
                                .weight(1f)
                                .clickable { viewModel.setAspectRatio(ratio) }
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text(
                                    text = ratio.label,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = if (selected) StudioCyan else MaterialTheme.colorScheme.onSurface
                                )
                                Text(
                                    text = ratio.shortTitle,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        Icons.Rounded.Timer,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp)
                    )
                    Text(
                        text = "Target Duration",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    DURATION_OPTIONS.forEach { sec ->
                        FilterChip(
                            selected = state.targetDurationSeconds == sec,
                            onClick = { viewModel.setDurationSeconds(sec) },
                            label = { Text("${sec}s") }
                        )
                    }
                }
            }
        }

        // Caption Studio + Live Preview
        item {
            StudioSectionCard(
                title = "Caption Studio (Multi-Language Sync)",
                subtitle = "Live ${state.language.displayLabel} RTL/LTR shaping & highlight preview",
                icon = Icons.Rounded.Subtitles
            ) {
                CaptionPreviewBox(
                    language = state.language,
                    aspectRatio = state.aspectRatio,
                    captionStyle = state.captionStyle,
                    watermark = state.watermark
                )

                Text(
                    text = "Caption Position",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CaptionPosition.entries.forEach { pos ->
                        FilterChip(
                            selected = state.captionStyle.position == pos,
                            onClick = { viewModel.setCaptionPosition(pos) },
                            label = { Text(pos.label) }
                        )
                    }
                }

                Text(
                    text = "Font Size: ${state.captionStyle.fontSizeSp.roundToInt()} sp",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = state.captionStyle.fontSizeSp,
                    onValueChange = { sz -> viewModel.updateCaptionStyle { it.copy(fontSizeSp = sz) } },
                    valueRange = 18f..38f
                )

                Text(
                    text = "Backdrop Box Opacity: ${(state.captionStyle.boxOpacity * 100).roundToInt()}%",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = state.captionStyle.boxOpacity,
                    onValueChange = { op -> viewModel.updateCaptionStyle { it.copy(boxOpacity = op) } },
                    valueRange = 0f..0.95f
                )

                ColorSwatchRow(
                    label = "Text Color",
                    options = CAPTION_TEXT_COLORS,
                    selectedArgb = state.captionStyle.textColorArgb,
                    onSelect = { c -> viewModel.updateCaptionStyle { it.copy(textColorArgb = c) } }
                )

                ColorSwatchRow(
                    label = "Active Word Highlight",
                    options = CAPTION_HIGHLIGHT_COLORS,
                    selectedArgb = state.captionStyle.highlightColorArgb,
                    onSelect = { c -> viewModel.updateCaptionStyle { it.copy(highlightColorArgb = c) } }
                )

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Word-by-Word Highlight Sync", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.captionStyle.wordByWordSync,
                        onCheckedChange = { on -> viewModel.updateCaptionStyle { it.copy(wordByWordSync = on) } }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text("Crisp Dark Outline", style = MaterialTheme.typography.bodyMedium)
                    Switch(
                        checked = state.captionStyle.outlineEnabled,
                        onCheckedChange = { on -> viewModel.updateCaptionStyle { it.copy(outlineEnabled = on) } }
                    )
                }
            }
        }

        // Watermark / Brand Logo
        item {
            StudioSectionCard(
                title = "Watermark & Channel Branding",
                subtitle = "Applied to both MP4 frames and 16:9 thumbnail",
                icon = Icons.Rounded.BrandingWatermark
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    WatermarkMode.entries.forEach { mode ->
                        FilterChip(
                            selected = state.watermark.mode == mode,
                            onClick = { viewModel.setWatermarkMode(mode) },
                            label = { Text(mode.label) }
                        )
                    }
                }

                when (state.watermark.mode) {
                    WatermarkMode.NONE -> Unit
                    WatermarkMode.TEXT -> {
                        OutlinedTextField(
                            value = state.watermark.text,
                            onValueChange = { txt -> viewModel.updateWatermark { it.copy(text = txt) } },
                            label = { Text("Channel / Brand Text") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    WatermarkMode.IMAGE -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = {
                                    logoPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                    )
                                }
                            ) {
                                Icon(Icons.Rounded.Image, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Choose Logo PNG/JPG")
                            }
                            val fileName = state.watermark.imagePath?.let { File(it).name } ?: "No image selected"
                            Text(
                                text = fileName,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f)
                            )
                        }
                    }
                }

                if (state.watermark.mode != WatermarkMode.NONE) {
                    Text(
                        text = "Watermark Opacity: ${(state.watermark.opacity * 100).roundToInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Slider(
                        value = state.watermark.opacity,
                        onValueChange = { op -> viewModel.updateWatermark { it.copy(opacity = op) } },
                        valueRange = 0.15f..1f
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        WatermarkPosition.entries.forEach { pos ->
                            FilterChip(
                                selected = state.watermark.position == pos,
                                onClick = { viewModel.setWatermarkPosition(pos) },
                                label = { Text(pos.label) }
                            )
                        }
                    }
                }
            }
        }

        // 1-Tap Generate CTA
        item {
            Button(
                onClick = viewModel::startGeneration,
                enabled = !state.pipelineState.isRunning,
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(56.dp)
            ) {
                Icon(Icons.Rounded.MovieCreation, contentDescription = null)
                Spacer(Modifier.width(10.dp))
                Text(
                    text = "Generate Video & 16:9 Thumbnail",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
    }

    if (showLanguagePicker) {
        LanguagePickerDialog(
            selectedLanguage = state.language,
            onSelect = viewModel::setLanguage,
            onDismiss = { showLanguagePicker = false }
        )
    }

    if (showVoicePicker) {
        VoicePickerDialog(
            selectedVoiceId = state.voiceName,
            onSelect = {
                viewModel.setVoiceName(it)
                showVoicePicker = false
            },
            onDismiss = { showVoicePicker = false }
        )
    }

    if (state.validationError != null) {
        AlertDialog(
            onDismissRequest = viewModel::dismissValidationError,
            title = { Text("Setup Required") },
            text = { Text(state.validationError.orEmpty()) },
            confirmButton = {
                if (vaultHealth.activeGeminiCount == 0) {
                    Button(onClick = {
                        viewModel.dismissValidationError()
                        onOpenVault()
                    }) {
                        Text("Open API Vault")
                    }
                } else {
                    Button(onClick = viewModel::dismissValidationError) {
                        Text("OK")
                    }
                }
            },
            dismissButton = {
                TextButton(onClick = viewModel::dismissValidationError) { Text("Dismiss") }
            }
        )
    }

    if (state.pipelineState.stage != PipelineStage.IDLE) {
        PipelineProgressDialog(
            progressState = state.pipelineState,
            onCancel = viewModel::cancelGeneration,
            onDismiss = viewModel::dismissPipelineOverlay,
            onOpenCompletedProject = { projectId ->
                viewModel.dismissPipelineOverlay()
                onOpenProject(projectId)
            }
        )
    }
}

@Composable
private fun VoicePickerDialog(
    selectedVoiceId: String,
    onSelect: (String) -> Unit,
    onDismiss: () -> Unit
) {
    Dialog(onDismissRequest = onDismiss) {
        Surface(
            shape = RoundedCornerShape(20.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Select Gemini TTS Voice", style = MaterialTheme.typography.titleMedium)
                SupportedLanguages.voices.forEach { voice ->
                    val selected = voice.id == selectedVoiceId
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = if (selected) MaterialTheme.colorScheme.primaryContainer else StudioSurfaceElevated,
                        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.primary) else null,
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { onSelect(voice.id) }
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            Text(
                                text = voice.displayName,
                                style = MaterialTheme.typography.bodyMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = voice.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = onDismiss) { Text("Close") }
                }
            }
        }
    }
}

@Composable
private fun PipelineProgressDialog(
    progressState: PipelineProgressState,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
    onOpenCompletedProject: (String) -> Unit
) {
    Dialog(
        onDismissRequest = { if (!progressState.isRunning) onDismiss() },
        properties = DialogProperties(dismissOnBackPress = !progressState.isRunning, dismissOnClickOutside = false)
    ) {
        Surface(
            shape = RoundedCornerShape(22.dp),
            color = StudioSurface,
            border = BorderStroke(1.dp, StudioBorder),
            modifier = Modifier.fillMaxWidth()
        ) {
            Column(
                modifier = Modifier.padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    when (progressState.stage) {
                        PipelineStage.COMPLETED -> Icon(
                            Icons.Rounded.CheckCircle,
                            contentDescription = null,
                            tint = StudioEmerald
                        )
                        PipelineStage.FAILED -> Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = StudioCoral
                        )
                        else -> Icon(
                            Icons.Rounded.MovieCreation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = progressState.stage.title,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = progressState.statusDetail,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                LinearProgressIndicator(
                    progress = { progressState.progress },
                    modifier = Modifier.fillMaxWidth(),
                    color = when (progressState.stage) {
                        PipelineStage.COMPLETED -> StudioEmerald
                        PipelineStage.FAILED -> StudioCoral
                        else -> MaterialTheme.colorScheme.primary
                    }
                )

                if (progressState.activeCredentialInfo.isNotBlank()) {
                    StatusPill(
                        text = progressState.activeCredentialInfo,
                        color = StudioCyan
                    )
                }

                if (!progressState.errorMessage.isNullOrBlank()) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = StudioCoral.copy(alpha = 0.12f),
                        border = BorderStroke(1.dp, StudioCoral.copy(alpha = 0.4f))
                    ) {
                        Text(
                            text = progressState.errorMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = StudioCoral,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (progressState.logs.isNotEmpty()) {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = ObsidianBg,
                        border = BorderStroke(1.dp, StudioBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 80.dp, max = 160.dp)
                    ) {
                        LazyColumn(
                            modifier = Modifier.padding(10.dp),
                            verticalArrangement = Arrangement.spacedBy(4.dp)
                        ) {
                            items(progressState.logs.size) { i ->
                                Text(
                                    text = "• ${progressState.logs[i]}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.End
                ) {
                    if (progressState.isRunning) {
                        OutlinedButton(onClick = onCancel) {
                            Icon(Icons.Rounded.Close, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Cancel")
                        }
                    } else if (progressState.stage == PipelineStage.COMPLETED && progressState.completedProjectId != null) {
                        TextButton(onClick = onDismiss) { Text("Close") }
                        Spacer(Modifier.width(8.dp))
                        Button(onClick = { onOpenCompletedProject(progressState.completedProjectId) }) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Watch & Export")
                        }
                    } else {
                        Button(onClick = onDismiss) { Text("Done") }
                    }
                }
            }
        }
    }
}
