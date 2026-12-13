package com.framecraft.ai.data.local.storage

import android.content.ContentValues
import android.content.Context
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

class MediaStoreExporter(private val context: Context) {

    suspend fun exportVideoToGallery(sourceFile: File, titleSlug: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(sourceFile.exists()) { "Rendered video file not found" }
                val safeName = sanitizeFilename(titleSlug) + "_${System.currentTimeMillis()}.mp4"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Video.Media.DISPLAY_NAME, safeName)
                        put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                        put(
                            MediaStore.Video.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_MOVIES}/FrameCraftAI"
                        )
                        put(MediaStore.Video.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Failed to create MediaStore entry for video")
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Cannot open MediaStore output stream")
                    values.clear()
                    values.put(MediaStore.Video.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } else {
                    @Suppress("DEPRECATION")
                    val moviesDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MOVIES),
                        "FrameCraftAI"
                    ).apply { mkdirs() }
                    val dest = File(moviesDir, safeName)
                    sourceFile.copyTo(dest, overwrite = true)
                    Uri.fromFile(dest)
                }
            }
        }

    suspend fun exportThumbnailToGallery(sourceFile: File, titleSlug: String): Result<Uri> =
        withContext(Dispatchers.IO) {
            runCatching {
                require(sourceFile.exists()) { "Thumbnail file not found" }
                val safeName = sanitizeFilename(titleSlug) + "_thumb_${System.currentTimeMillis()}.jpg"
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val values = ContentValues().apply {
                        put(MediaStore.Images.Media.DISPLAY_NAME, safeName)
                        put(MediaStore.Images.Media.MIME_TYPE, "image/jpeg")
                        put(
                            MediaStore.Images.Media.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/FrameCraftAI"
                        )
                        put(MediaStore.Images.Media.IS_PENDING, 1)
                    }
                    val resolver = context.contentResolver
                    val uri = resolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, values)
                        ?: error("Failed to create MediaStore entry for thumbnail")
                    resolver.openOutputStream(uri)?.use { out ->
                        sourceFile.inputStream().use { input -> input.copyTo(out) }
                    } ?: error("Cannot open MediaStore output stream")
                    values.clear()
                    values.put(MediaStore.Images.Media.IS_PENDING, 0)
                    resolver.update(uri, values, null, null)
                    uri
                } else {
                    @Suppress("DEPRECATION")
                    val picsDir = File(
                        Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_PICTURES),
                        "FrameCraftAI"
                    ).apply { mkdirs() }
                    val dest = File(picsDir, safeName)
                    sourceFile.copyTo(dest, overwrite = true)
                    Uri.fromFile(dest)
                }
            }
        }

    private fun sanitizeFilename(raw: String): String =
        raw.replace(Regex("[^a-zA-Z0-9_-]"), "_")
            .trim('_')
            .take(40)
            .ifEmpty { "framecraft" }
}
