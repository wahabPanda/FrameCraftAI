package com.framecraft.ai.render

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.SupportedLanguages
import com.framecraft.ai.domain.model.WatermarkConfig
import com.framecraft.ai.domain.model.WatermarkMode
import com.framecraft.ai.domain.model.WatermarkPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.max

class ThumbnailGenerator(
    private val fontResolver: ScriptFontResolver
) {

    suspend fun generate16x9Thumbnail(
        sourceImageFile: File,
        headlineText: String,
        language: LanguageConfig,
        watermark: WatermarkConfig,
        outputFile: File
    ): File = withContext(Dispatchers.Default) {
        val width = 1280
        val height = 720
        val outBmp = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
        val canvas = Canvas(outBmp)

        val srcBmp = BitmapFactory.decodeFile(sourceImageFile.absolutePath)
        if (srcBmp != null) {
            drawCenterCrop(canvas, srcBmp, width, height)
            srcBmp.recycle()
        } else {
            canvas.drawColor(Color.rgb(16, 22, 34))
        }

        // Cinematic lower vignette for headline legibility
        val vignette = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            shader = LinearGradient(
                0f, height * 0.30f, 0f, height.toFloat(),
                intArrayOf(Color.TRANSPARENT, Color.argb(140, 8, 10, 16), Color.argb(230, 8, 10, 16)),
                floatArrayOf(0f, 0.55f, 1f),
                Shader.TileMode.CLAMP
            )
        }
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), vignette)

        // Render localized RTL/LTR thumbnail headline
        val cleanHeadline = headlineText.trim()
        if (cleanHeadline.isNotEmpty()) {
            val typeface = fontResolver.resolveTypeface(language, bold = true)
            val isRtl = language.isRtl || SupportedLanguages.detectRtlFromText(cleanHeadline)
            val textDir = if (isRtl) TextDirectionHeuristics.RTL else TextDirectionHeuristics.FIRSTSTRONG_LTR
            val maxTextW = (width * 0.84f).toInt()
            val textSizePx = if (cleanHeadline.length > 26) 66f else 82f

            val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
                this.typeface = typeface
                this.textSize = textSizePx
                this.color = Color.rgb(255, 224, 102)
                setShadowLayer(12f, 0f, 6f, Color.argb(220, 0, 0, 0))
            }

            val strokePaint = TextPaint(fillPaint).apply {
                style = Paint.Style.STROKE
                strokeWidth = 14f
                strokeJoin = Paint.Join.ROUND
                color = Color.rgb(12, 14, 18)
                clearShadowLayer()
            }

            val strokeLayout = StaticLayout.Builder
                .obtain(cleanHeadline, 0, cleanHeadline.length, strokePaint, maxTextW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(textDir)
                .setIncludePad(true)
                .setLineSpacing(8f, 1.18f)
                .setMaxLines(2)
                .build()

            val fillLayout = StaticLayout.Builder
                .obtain(cleanHeadline, 0, cleanHeadline.length, fillPaint, maxTextW)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(textDir)
                .setIncludePad(true)
                .setLineSpacing(8f, 1.18f)
                .setMaxLines(2)
                .build()

            val x = (width - maxTextW) / 2f
            val y = (height - fillLayout.height - 56f).coerceAtLeast(height * 0.45f)

            canvas.save()
            canvas.translate(x, y)
            strokeLayout.draw(canvas)
            fillLayout.draw(canvas)
            canvas.restore()
        }

        // Optional watermark stamp on thumbnail
        drawWatermarkIfEnabled(canvas, watermark, language, width, height)

        outputFile.parentFile?.mkdirs()
        outputFile.outputStream().use { out ->
            outBmp.compress(Bitmap.CompressFormat.JPEG, 92, out)
        }
        outBmp.recycle()
        outputFile
    }

    private fun drawCenterCrop(canvas: Canvas, src: Bitmap, dstW: Int, dstH: Int) {
        val srcW = src.width.toFloat()
        val srcH = src.height.toFloat()
        val scale = max(dstW / srcW, dstH / srcH)
        val cropW = dstW / scale
        val cropH = dstH / scale
        val left = ((srcW - cropW) / 2f).toInt().coerceAtLeast(0)
        val top = ((srcH - cropH) / 2f).toInt().coerceAtLeast(0)
        val srcRect = Rect(left, top, (left + cropW).toInt(), (top + cropH).toInt())
        val dstRect = RectF(0f, 0f, dstW.toFloat(), dstH.toFloat())
        canvas.drawBitmap(src, srcRect, dstRect, Paint(Paint.FILTER_BITMAP_FLAG))
    }

    private fun drawWatermarkIfEnabled(
        canvas: Canvas,
        watermark: WatermarkConfig,
        language: LanguageConfig,
        w: Int,
        h: Int
    ) {
        if (watermark.mode == WatermarkMode.NONE) return
        val alphaInt = (watermark.opacity.coerceIn(0.1f, 1f) * 255).toInt()
        when (watermark.mode) {
            WatermarkMode.TEXT -> {
                val txt = watermark.text.trim()
                if (txt.isEmpty()) return
                val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    textSize = 32f
                    typeface = fontResolver.resolveTypeface(language, bold = true)
                    color = Color.argb(alphaInt, 255, 255, 255)
                    setShadowLayer(6f, 0f, 2f, Color.argb(180, 0, 0, 0))
                }
                val tw = paint.measureText(txt)
                val pad = 34f
                val x = when (watermark.position) {
                    WatermarkPosition.TOP_LEFT, WatermarkPosition.BOTTOM_LEFT -> pad
                    WatermarkPosition.TOP_RIGHT, WatermarkPosition.BOTTOM_RIGHT -> w - pad - tw
                }
                val y = when (watermark.position) {
                    WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> pad + 28f
                    WatermarkPosition.BOTTOM_LEFT, WatermarkPosition.BOTTOM_RIGHT -> h - pad
                }
                canvas.drawText(txt, x, y, paint)
            }
            WatermarkMode.IMAGE -> {
                val path = watermark.imagePath ?: return
                val bmp = BitmapFactory.decodeFile(path) ?: return
                val targetW = w * 0.14f
                val targetH = targetW * (bmp.height.toFloat() / bmp.width.coerceAtLeast(1))
                val pad = 28f
                val left = when (watermark.position) {
                    WatermarkPosition.TOP_LEFT, WatermarkPosition.BOTTOM_LEFT -> pad
                    WatermarkPosition.TOP_RIGHT, WatermarkPosition.BOTTOM_RIGHT -> w - pad - targetW
                }
                val top = when (watermark.position) {
                    WatermarkPosition.TOP_LEFT, WatermarkPosition.TOP_RIGHT -> pad
                    WatermarkPosition.BOTTOM_LEFT, WatermarkPosition.BOTTOM_RIGHT -> h - pad - targetH
                }
                val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { alpha = alphaInt }
                canvas.drawBitmap(bmp, null, RectF(left, top, left + targetW, top + targetH), paint)
                bmp.recycle()
            }
            WatermarkMode.NONE -> Unit
        }
    }
}
