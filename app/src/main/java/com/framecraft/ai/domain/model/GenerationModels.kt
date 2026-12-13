package com.framecraft.ai.domain.model

import kotlinx.serialization.Serializable

enum class VisualStyle(
    val displayName: String,
    val promptSuffix: String,
    val accentHint: String
) {
    CINEMATIC(
        displayName = "Cinematic",
        promptSuffix = "cinematic film still, anamorphic lens, dramatic rim lighting, shallow depth of field, rich color grading, 8k",
        accentHint = "Amber & Teal Cinema"
    ),
    THREE_D_RENDER(
        displayName = "3D Render",
        promptSuffix = "stylized 3D Pixar-grade CGI render, octane volumetric lighting, subsurface scattering, ultra clean textures, 8k",
        accentHint = "Volumetric 3D Studio"
    ),
    ANIME(
        displayName = "Anime",
        promptSuffix = "high-budget anime key visual, Makoto Shinkai inspired sky and lighting, expressive linework, vibrant atmosphere",
        accentHint = "Anime Key Art"
    ),
    REALISTIC(
        displayName = "Realistic",
        promptSuffix = "ultra photorealistic photography, natural golden hour lighting, 35mm lens, sharp micro-detail, lifelike",
        accentHint = "35mm Photoreal"
    ),
    DOCUMENTARY(
        displayName = "Documentary",
        promptSuffix = "National Geographic documentary photography, authentic atmospheric framing, natural contrast, editorial realism",
        accentHint = "Editorial Documentary"
    )
}

enum class AspectRatio(
    val label: String,
    val shortTitle: String,
    val width1080: Int,
    val height1080: Int,
    val width720: Int,
    val height720: Int
) {
    PORTRAIT_9_16(
        label = "9:16",
        shortTitle = "Shorts / Reels",
        width1080 = 1080,
        height1080 = 1920,
        width720 = 720,
        height720 = 1280
    ),
    LANDSCAPE_16_9(
        label = "16:9",
        shortTitle = "YouTube",
        width1080 = 1920,
        height1080 = 1080,
        width720 = 1280,
        height720 = 720
    );

    fun resolution(prefer720p: Boolean): Pair<Int, Int> =
        if (prefer720p) width720 to height720 else width1080 to height1080
}

@Serializable
enum class CaptionPosition(val label: String) {
    BOTTOM("Bottom"),
    CENTER("Center"),
    TOP("Top")
}

@Serializable
data class CaptionStyleConfig(
    val fontSizeSp: Float = 26f,
    val textColorArgb: Long = 0xFFFFFFFF,
    val highlightColorArgb: Long = 0xFFFFD54F,
    val highlightPillArgb: Long = 0xCC111827,
    val boxBackgroundArgb: Long = 0x99000000,
    val boxOpacity: Float = 0.55f,
    val position: CaptionPosition = CaptionPosition.BOTTOM,
    val wordByWordSync: Boolean = true,
    val outlineEnabled: Boolean = true
)

@Serializable
enum class WatermarkMode(val label: String) {
    NONE("None"),
    TEXT("Text"),
    IMAGE("Logo Image")
}

@Serializable
enum class WatermarkPosition(val label: String) {
    TOP_LEFT("Top Left"),
    TOP_RIGHT("Top Right"),
    BOTTOM_LEFT("Bottom Left"),
    BOTTOM_RIGHT("Bottom Right")
}

@Serializable
data class WatermarkConfig(
    val mode: WatermarkMode = WatermarkMode.NONE,
    val text: String = "@FrameCraftAI",
    val imagePath: String? = null,
    val opacity: Float = 0.7f,
    val position: WatermarkPosition = WatermarkPosition.TOP_RIGHT,
    val sizeFraction: Float = 0.14f
)

@Serializable
enum class CameraMotion {
    ZOOM_IN,
    ZOOM_OUT,
    PAN_LEFT,
    PAN_RIGHT
}

data class VideoGenerationRequest(
    val niche: String,
    val topicPrompt: String,
    val visualStyle: VisualStyle,
    val language: LanguageConfig,
    val targetDurationSeconds: Int,
    val aspectRatio: AspectRatio,
    val voiceName: String,
    val captionStyle: CaptionStyleConfig,
    val watermark: WatermarkConfig
)

@Serializable
data class GeminiBlueprint(
    val seoTitle: String,
    val seoDescription: String,
    val hashtags: List<String>,
    val hook: String,
    val thumbnailHeadline: String,
    val thumbnailPrompt: String,
    val scenes: List<GeminiSceneBlueprint>
)

@Serializable
data class GeminiSceneBlueprint(
    val sceneNumber: Int,
    val narration: String,
    val captionPhrases: List<String> = emptyList(),
    val imagePrompt: String,
    val cameraMotion: String = "ZOOM_IN"
)

@Serializable
data class TimedWord(
    val word: String,
    val startCharIndex: Int,
    val endCharIndex: Int,
    val startMs: Long,
    val endMs: Long
)

@Serializable
data class TimedCaptionCue(
    val text: String,
    val startMs: Long,
    val endMs: Long,
    val wordTimings: List<TimedWord>
)

data class PreparedSceneAsset(
    val sceneIndex: Int,
    val narration: String,
    val imagePrompt: String,
    val imagePath: String,
    val imageSource: ImageSourceType,
    val cameraMotion: CameraMotion,
    val startMs: Long,
    val endMs: Long,
    val cues: List<TimedCaptionCue>
)

enum class PipelineStage(val title: String) {
    IDLE("Ready"),
    SCRIPTING("Generating Script, Captions & SEO"),
    VOICEOVER("Synthesizing Voiceover (Gemini TTS)"),
    VISUALS("Generating Scene Visuals"),
    RENDERING_VIDEO("Rendering MP4 on Device"),
    RENDERING_THUMBNAIL("Creating 16:9 Thumbnail"),
    SAVING("Saving Project to Database"),
    COMPLETED("Video Ready"),
    FAILED("Generation Failed"),
    CANCELLED("Cancelled")
}

data class PipelineProgressState(
    val isRunning: Boolean = false,
    val stage: PipelineStage = PipelineStage.IDLE,
    val progress: Float = 0f,
    val statusDetail: String = "",
    val activeCredentialInfo: String = "",
    val logs: List<String> = emptyList(),
    val errorMessage: String? = null,
    val completedProjectId: String? = null
)
