package com.framecraft.ai.data.local.db

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.CameraMotion
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.ImageSourceType
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.ProjectStatus
import com.framecraft.ai.domain.model.SceneDetail
import com.framecraft.ai.domain.model.TimedCaptionCue
import com.framecraft.ai.domain.model.VideoProjectDetail
import com.framecraft.ai.domain.model.VideoProjectSummary
import com.framecraft.ai.domain.model.VisualStyle
import com.framecraft.ai.domain.model.WatermarkConfig

@Entity(tableName = "projects")
data class ProjectEntity(
    @PrimaryKey val id: String,
    val niche: String,
    val topicPrompt: String,
    val hook: String,
    val seoTitle: String,
    val seoDescription: String,
    val hashtags: List<String>,
    val thumbnailHeadline: String,
    val language: LanguageConfig,
    val visualStyleName: String,
    val aspectRatioName: String,
    val voiceName: String,
    val captionStyle: CaptionStyleConfig,
    val watermark: WatermarkConfig,
    val durationMs: Long,
    val videoPath: String?,
    val audioPath: String?,
    val thumbnailPath: String?,
    val statusName: String,
    val sceneCount: Int,
    val createdAtEpochMs: Long
)

@Entity(
    tableName = "scenes",
    foreignKeys = [
        ForeignKey(
            entity = ProjectEntity::class,
            parentColumns = ["id"],
            childColumns = ["projectId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["projectId"])]
)
data class SceneEntity(
    @PrimaryKey val id: String,
    val projectId: String,
    val sceneNumber: Int,
    val narration: String,
    val imagePrompt: String,
    val imagePath: String?,
    val imageSourceName: String,
    val cameraMotionName: String,
    val startMs: Long,
    val endMs: Long,
    val cues: List<TimedCaptionCue>
)

data class ProjectWithScenes(
    @Embedded val project: ProjectEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "projectId"
    )
    val scenes: List<SceneEntity>
)

fun ProjectEntity.toSummary(): VideoProjectSummary = VideoProjectSummary(
    id = id,
    niche = niche,
    topicPrompt = topicPrompt,
    seoTitle = seoTitle,
    language = language,
    visualStyle = runCatching { VisualStyle.valueOf(visualStyleName) }.getOrDefault(VisualStyle.CINEMATIC),
    aspectRatio = runCatching { AspectRatio.valueOf(aspectRatioName) }.getOrDefault(AspectRatio.PORTRAIT_9_16),
    voiceName = voiceName,
    durationMs = durationMs,
    videoPath = videoPath,
    thumbnailPath = thumbnailPath,
    status = runCatching { ProjectStatus.valueOf(statusName) }.getOrDefault(ProjectStatus.READY),
    sceneCount = sceneCount,
    createdAtEpochMs = createdAtEpochMs
)

fun ProjectWithScenes.toDetail(): VideoProjectDetail = VideoProjectDetail(
    id = project.id,
    niche = project.niche,
    topicPrompt = project.topicPrompt,
    hook = project.hook,
    seoTitle = project.seoTitle,
    seoDescription = project.seoDescription,
    hashtags = project.hashtags,
    thumbnailHeadline = project.thumbnailHeadline,
    language = project.language,
    visualStyle = runCatching { VisualStyle.valueOf(project.visualStyleName) }.getOrDefault(VisualStyle.CINEMATIC),
    aspectRatio = runCatching { AspectRatio.valueOf(project.aspectRatioName) }.getOrDefault(AspectRatio.PORTRAIT_9_16),
    voiceName = project.voiceName,
    captionStyle = project.captionStyle,
    watermark = project.watermark,
    durationMs = project.durationMs,
    videoPath = project.videoPath,
    audioPath = project.audioPath,
    thumbnailPath = project.thumbnailPath,
    status = runCatching { ProjectStatus.valueOf(project.statusName) }.getOrDefault(ProjectStatus.READY),
    createdAtEpochMs = project.createdAtEpochMs,
    scenes = scenes.sortedBy { it.sceneNumber }.map { scene ->
        SceneDetail(
            id = scene.id,
            sceneNumber = scene.sceneNumber,
            narration = scene.narration,
            imagePrompt = scene.imagePrompt,
            imagePath = scene.imagePath,
            imageSource = runCatching { ImageSourceType.valueOf(scene.imageSourceName) }
                .getOrDefault(ImageSourceType.CLOUDFLARE_FLUX),
            cameraMotion = runCatching { CameraMotion.valueOf(scene.cameraMotionName) }
                .getOrDefault(CameraMotion.ZOOM_IN),
            startMs = scene.startMs,
            endMs = scene.endMs,
            cues = scene.cues
        )
    }
)
