package com.framecraft.ai.data.local.storage

import android.content.Context
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class ProjectFileManager(private val context: Context) {

    private val projectsRoot: File
        get() = File(context.filesDir, "projects").apply { mkdirs() }

    private val watermarksRoot: File
        get() = File(context.filesDir, "watermarks").apply { mkdirs() }

    fun createProjectWorkspace(projectId: String): ProjectPaths {
        val root = File(projectsRoot, projectId).apply { mkdirs() }
        val scenesDir = File(root, "scenes").apply { mkdirs() }
        val audioDir = File(root, "audio").apply { mkdirs() }
        val renderDir = File(root, "render").apply { mkdirs() }
        return ProjectPaths(
            rootDir = root,
            scenesDir = scenesDir,
            audioDir = audioDir,
            renderDir = renderDir,
            masterWavFile = File(audioDir, "voiceover.wav"),
            outputMp4File = File(renderDir, "video.mp4"),
            thumbnailRawFile = File(renderDir, "thumbnail_raw.jpg"),
            thumbnailFinalFile = File(renderDir, "thumbnail_16x9.jpg")
        )
    }

    fun getProjectPaths(projectId: String): ProjectPaths = createProjectWorkspace(projectId)

    suspend fun copyPickedWatermarkImage(uri: Uri): String? = withContext(Dispatchers.IO) {
        runCatching {
            val dest = File(watermarksRoot, "wm_${UUID.randomUUID()}.png")
            context.contentResolver.openInputStream(uri)?.use { input ->
                dest.outputStream().use { output ->
                    input.copyTo(output)
                }
            } ?: return@withContext null
            dest.absolutePath
        }.getOrNull()
    }

    suspend fun deleteProjectFiles(projectId: String) = withContext(Dispatchers.IO) {
        val dir = File(projectsRoot, projectId)
        if (dir.exists()) {
            dir.deleteRecursively()
        }
    }
}

data class ProjectPaths(
    val rootDir: File,
    val scenesDir: File,
    val audioDir: File,
    val renderDir: File,
    val masterWavFile: File,
    val outputMp4File: File,
    val thumbnailRawFile: File,
    val thumbnailFinalFile: File
) {
    fun sceneImageFile(sceneNumber: Int): File =
        File(scenesDir, "scene_${sceneNumber.toString().padStart(2, '0')}.jpg")

    fun sceneAudioPcmFile(sceneNumber: Int): File =
        File(audioDir, "scene_${sceneNumber.toString().padStart(2, '0')}.pcm")
}
