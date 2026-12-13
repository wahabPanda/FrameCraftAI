package com.framecraft.ai.domain.model

enum class ProjectStatus(val label: String) {
    READY("Rendered"),
    RENDER_FAILED("Render Incomplete"),
    IN_PROGRESS("Generating")
}

enum class ImageSourceType(val label: String) {
    CLOUDFLARE_FLUX("Cloudflare Flux"),
    STOCK_FALLBACK("Stock Fallback"),
    PROCEDURAL_FALLBACK("Procedural Art")
}

data class VideoProjectSummary(
    val id: String,
    val niche: String,
    val topicPrompt: String,
    val seoTitle: String,
    val language: LanguageConfig,
    val visualStyle: VisualStyle,
    val aspectRatio: AspectRatio,
    val voiceName: String,
    val durationMs: Long,
    val videoPath: String?,
    val thumbnailPath: String?,
    val status: ProjectStatus,
    val sceneCount: Int,
    val createdAtEpochMs: Long
)

data class SceneDetail(
    val id: String,
    val sceneNumber: Int,
    val narration: String,
    val imagePrompt: String,
    val imagePath: String?,
    val imageSource: ImageSourceType,
    val cameraMotion: CameraMotion,
    val startMs: Long,
    val endMs: Long,
    val cues: List<TimedCaptionCue>
)

data class VideoProjectDetail(
    val id: String,
    val niche: String,
    val topicPrompt: String,
    val hook: String,
    val seoTitle: String,
    val seoDescription: String,
    val hashtags: List<String>,
    val thumbnailHeadline: String,
    val language: LanguageConfig,
    val visualStyle: VisualStyle,
    val aspectRatio: AspectRatio,
    val voiceName: String,
    val captionStyle: CaptionStyleConfig,
    val watermark: WatermarkConfig,
    val durationMs: Long,
    val videoPath: String?,
    val audioPath: String?,
    val thumbnailPath: String?,
    val status: ProjectStatus,
    val createdAtEpochMs: Long,
    val scenes: List<SceneDetail>
)
