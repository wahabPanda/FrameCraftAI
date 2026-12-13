package com.framecraft.ai.data.remote

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RadialGradient
import android.graphics.Shader
import com.framecraft.ai.domain.model.ImageSourceType
import com.framecraft.ai.domain.model.VisualStyle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.net.URLEncoder
import java.util.concurrent.TimeUnit
import kotlin.math.cos
import kotlin.math.sin
import kotlin.random.Random

class StockFallbackImageService(
    private val okHttpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(25, TimeUnit.SECONDS)
        .build()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun acquireFallbackVisual(
        prompt: String,
        visualStyle: VisualStyle,
        sceneSeed: Int,
        outputFile: File
    ): ImageSourceType = withContext(Dispatchers.IO) {
        val stockSuccess = tryDownloadWikimediaImage(prompt, outputFile)
        if (stockSuccess) {
            return@withContext ImageSourceType.STOCK_FALLBACK
        }
        generateProceduralBackdrop(visualStyle, sceneSeed, outputFile)
        ImageSourceType.PROCEDURAL_FALLBACK
    }

    private fun tryDownloadWikimediaImage(prompt: String, outputFile: File): Boolean {
        return runCatching {
            val keywords = extractSearchKeywords(prompt)
            if (keywords.isBlank()) return false
            val encoded = URLEncoder.encode(keywords, "UTF-8")
            val apiUrl = "https://commons.wikimedia.org/w/api.php" +
                "?action=query&generator=search&gsrnamespace=6&gsrlimit=8" +
                "&gsrsearch=$encoded&prop=imageinfo&iiprop=url|mime&iiurlwidth=1280&format=json"

            val request = Request.Builder()
                .url(apiUrl)
                .addHeader("User-Agent", "FrameCraftAI/1.0 (Android Video Creator)")
                .get()
                .build()

            val candidateUrl: String? = okHttpClient.newCall(request).execute().use { resp ->
                if (!resp.isSuccessful) return false
                val body = resp.body?.string() ?: return false
                val root = json.parseToJsonElement(body).jsonObject
                val pages = root["query"]?.jsonObject?.get("pages")?.jsonObject ?: return false
                var foundUrl: String? = null
                for ((_, pageEl) in pages) {
                    val arr = runCatching {
                        pageEl.jsonObject["imageinfo"] as? kotlinx.serialization.json.JsonArray
                    }.getOrNull() ?: continue
                    val firstInfo = arr.firstOrNull()?.jsonObject ?: continue
                    val mime = firstInfo["mime"]?.jsonPrimitive?.contentOrNull?.lowercase().orEmpty()
                    if (mime == "image/jpeg" || mime == "image/png" || mime == "image/webp") {
                        foundUrl = firstInfo["thumburl"]?.jsonPrimitive?.contentOrNull
                            ?: firstInfo["url"]?.jsonPrimitive?.contentOrNull
                        if (foundUrl != null) break
                    }
                }
                foundUrl
            }

            if (candidateUrl.isNullOrBlank()) return false
            val imgReq = Request.Builder()
                .url(candidateUrl)
                .addHeader("User-Agent", "FrameCraftAI/1.0 (Android Video Creator)")
                .get()
                .build()

            okHttpClient.newCall(imgReq).execute().use { imgResp ->
                if (!imgResp.isSuccessful) return false
                val bytes = imgResp.body?.bytes() ?: return false
                if (bytes.size < 4096) return false
                outputFile.parentFile?.mkdirs()
                outputFile.writeBytes(bytes)
                true
            }
        }.getOrDefault(false)
    }

    private fun generateProceduralBackdrop(
        visualStyle: VisualStyle,
        seed: Int,
        outputFile: File
    ) {
        val size = 1080
        val bmp = Bitmap.createBitmap(size, size, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bmp)
        val rng = Random(seed * 7919 + visualStyle.ordinal * 131)

        val (cTop, cMid, cBottom, cGlow) = when (visualStyle) {
            VisualStyle.CINEMATIC -> intArrayOf(
                Color.rgb(12, 20, 38),
                Color.rgb(24, 48, 72),
                Color.rgb(15, 18, 28),
                Color.argb(175, 255, 165, 64)
            )
            VisualStyle.THREE_D_RENDER -> intArrayOf(
                Color.rgb(20, 14, 48),
                Color.rgb(58, 34, 110),
                Color.rgb(18, 20, 40),
                Color.argb(180, 72, 224, 255)
            )
            VisualStyle.ANIME -> intArrayOf(
                Color.rgb(28, 18, 66),
                Color.rgb(112, 54, 128),
                Color.rgb(255, 130, 96),
                Color.argb(190, 255, 214, 150)
            )
            VisualStyle.REALISTIC -> intArrayOf(
                Color.rgb(18, 30, 34),
                Color.rgb(42, 66, 68),
                Color.rgb(22, 26, 24),
                Color.argb(165, 232, 198, 132)
            )
            VisualStyle.DOCUMENTARY -> intArrayOf(
                Color.rgb(16, 24, 22),
                Color.rgb(34, 52, 46),
                Color.rgb(14, 16, 18),
                Color.argb(160, 210, 180, 110)
            )
        }.let { QuadColor(it[0], it[1], it[2], it[3]) }

        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, 0f, size.toFloat(), size.toFloat(),
                intArrayOf(cTop, cMid, cBottom),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, size.toFloat(), size.toFloat(), bgPaint)

        val glowX = size * (0.25f + rng.nextFloat() * 0.5f)
        val glowY = size * (0.25f + rng.nextFloat() * 0.35f)
        val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = RadialGradient(
                glowX, glowY, size * 0.65f,
                intArrayOf(cGlow, Color.TRANSPARENT),
                floatArrayOf(0f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawCircle(glowX, glowY, size * 0.65f, glowPaint)

        // Layered atmospheric ridge / depth silhouettes
        for (layer in 0..2) {
            val baseHeight = size * (0.58f + layer * 0.13f)
            val path = Path().apply {
                moveTo(0f, size.toFloat())
                lineTo(0f, baseHeight)
                val segments = 6
                for (i in 1..segments) {
                    val x = (size.toFloat() / segments) * i
                    val offset = (rng.nextFloat() - 0.5f) * size * 0.12f
                    lineTo(x, baseHeight + offset)
                }
                lineTo(size.toFloat(), size.toFloat())
                close()
            }
            val ridgePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.argb(55 + layer * 45, 8, 12, 18)
            }
            canvas.drawPath(path, ridgePaint)
        }

        // Subtle bokeh / light particles
        val particlePaint = Paint(Paint.ANTI_ALIAS_FLAG)
        repeat(28) {
            val px = rng.nextFloat() * size
            val py = rng.nextFloat() * size * 0.78f
            val r = 4f + rng.nextFloat() * 18f
            particlePaint.color = Color.argb(22 + rng.nextInt(55), 255, 255, 255)
            canvas.drawCircle(px, py, r, particlePaint)
        }

        // Subtle volumetric light rays
        val rayPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            color = Color.argb(18, 255, 255, 255)
            strokeWidth = 34f
        }
        repeat(4) { i ->
            val angle = (0.6 + i * 0.22).toFloat()
            canvas.drawLine(
                glowX, glowY,
                glowX + cos(angle) * size,
                glowY + sin(angle) * size,
                rayPaint
            )
        }

        outputFile.parentFile?.mkdirs()
        outputFile.outputStream().use { out ->
            bmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        bmp.recycle()
    }

    private fun extractSearchKeywords(prompt: String): String {
        val stopWords = setOf(
            "cinematic", "film", "still", "anamorphic", "lens", "dramatic", "lighting",
            "shallow", "depth", "field", "color", "grading", "8k", "render", "stylized",
            "photorealistic", "photography", "vertical", "portrait", "widescreen", "composition",
            "with", "and", "the", "for", "from", "into", "that", "this", "ultra", "detailed"
        )
        return prompt
            .replace(Regex("[^a-zA-Z0-9\\s]"), " ")
            .split(Regex("\\s+"))
            .map { it.lowercase().trim() }
            .filter { it.length >= 4 && it !in stopWords }
            .distinct()
            .take(3)
            .joinToString(" ")
    }

    private data class QuadColor(val top: Int, val mid: Int, val bottom: Int, val glow: Int)
}
