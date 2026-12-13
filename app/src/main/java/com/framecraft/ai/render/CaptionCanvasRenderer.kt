package com.framecraft.ai.render

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.text.Layout
import android.text.Spannable
import android.text.SpannableStringBuilder
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.SupportedLanguages
import com.framecraft.ai.domain.model.TimedCaptionCue
import com.framecraft.ai.domain.model.TimedWord
import kotlin.math.max
import kotlin.math.min

class CaptionCanvasRenderer(
    private val fontResolver: ScriptFontResolver
) {

    fun renderCueToBitmap(
        cue: TimedCaptionCue,
        currentTimeMs: Long,
        style: CaptionStyleConfig,
        language: LanguageConfig,
        videoWidth: Int,
        stripHeight: Int,
        targetBitmap: Bitmap
    ) {
        val canvas = Canvas(targetBitmap)
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)

        val typeface = fontResolver.resolveTypeface(language, bold = true)
        val scaleFactor = videoWidth / 1080f
        val textSizePx = (style.fontSizeSp * 2.25f * scaleFactor).coerceIn(28f, 128f)
        val horizontalPadding = (videoWidth * 0.08f).toInt()
        val maxTextWidth = (videoWidth - horizontalPadding * 2).coerceAtLeast(100)

        val textDir = if (language.isRtl || SupportedLanguages.detectRtlFromText(cue.text)) {
            TextDirectionHeuristics.RTL
        } else {
            TextDirectionHeuristics.FIRSTSTRONG_LTR
        }

        val activeWord = if (style.wordByWordSync) findActiveWord(cue, currentTimeMs) else null

        val fillPaint = TextPaint(Paint.ANTI_ALIAS_FLAG or Paint.SUBPIXEL_TEXT_FLAG).apply {
            this.typeface = typeface
            this.textSize = textSizePx
            this.color = style.textColorArgb.toInt()
        }

        val spannable = SpannableStringBuilder(cue.text)
        if (activeWord != null) {
            val safeStart = activeWord.startCharIndex.coerceIn(0, spannable.length)
            val safeEnd = activeWord.endCharIndex.coerceIn(safeStart, spannable.length)
            if (safeEnd > safeStart) {
                spannable.setSpan(
                    ForegroundColorSpan(style.highlightColorArgb.toInt()),
                    safeStart,
                    safeEnd,
                    Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
                )
            }
        }

        val fillLayout = StaticLayout.Builder
            .obtain(spannable, 0, spannable.length, fillPaint, maxTextWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(textDir)
            .setIncludePad(true)
            .setLineSpacing(6f * scaleFactor, 1.22f)
            .build()

        val textHeight = fillLayout.height.toFloat()
        val originX = (videoWidth - maxTextWidth) / 2f
        val originY = ((stripHeight - textHeight) / 2f).coerceAtLeast(16f)

        // 1. Draw rounded container background behind the full caption block
        if (style.boxOpacity > 0.02f) {
            var minLeft = Float.MAX_VALUE
            var maxRight = Float.MIN_VALUE
            for (line in 0 until fillLayout.lineCount) {
                minLeft = min(minLeft, fillLayout.getLineLeft(line))
                maxRight = max(maxRight, fillLayout.getLineRight(line))
            }
            if (minLeft < maxRight) {
                val padX = 28f * scaleFactor
                val padY = 18f * scaleFactor
                val boxRect = RectF(
                    (originX + minLeft - padX).coerceAtLeast(16f),
                    (originY - padY).coerceAtLeast(8f),
                    (originX + maxRight + padX).coerceAtMost(videoWidth - 16f),
                    (originY + textHeight + padY).coerceAtMost(stripHeight - 8f)
                )
                val baseRgb = style.boxBackgroundArgb.toInt() and 0x00FFFFFF
                val alpha = (style.boxOpacity.coerceIn(0f, 1f) * 255).toInt()
                val boxPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                    color = (alpha shl 24) or baseRgb
                }
                canvas.drawRoundRect(boxRect, 22f * scaleFactor, 22f * scaleFactor, boxPaint)
            }
        }

        // 2. Draw rounded pill behind ONLY the active word using Layout.getSelectionPath (RTL + BiDi safe!)
        if (activeWord != null) {
            val safeStart = activeWord.startCharIndex.coerceIn(0, spannable.length)
            val safeEnd = activeWord.endCharIndex.coerceIn(safeStart, spannable.length)
            if (safeEnd > safeStart) {
                val startLine = fillLayout.getLineForOffset(safeStart)
                val endLine = fillLayout.getLineForOffset((safeEnd - 1).coerceAtLeast(safeStart))
                if (startLine == endLine) {
                    val selPath = Path()
                    fillLayout.getSelectionPath(safeStart, safeEnd, selPath)
                    val bounds = RectF()
                    selPath.computeBounds(bounds, true)
                    if (bounds.width() > 2f && bounds.height() > 2f) {
                        val pillPadX = 12f * scaleFactor
                        val pillPadY = 4f * scaleFactor
                        val pillRect = RectF(
                            originX + bounds.left - pillPadX,
                            originY + bounds.top - pillPadY,
                            originX + bounds.right + pillPadX,
                            originY + bounds.bottom + pillPadY
                        )
                        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                            color = style.highlightPillArgb.toInt()
                        }
                        canvas.drawRoundRect(pillRect, 14f * scaleFactor, 14f * scaleFactor, pillPaint)
                    }
                }
            }
        }

        canvas.save()
        canvas.translate(originX, originY)

        // 3. Draw crisp dark outline using plain text (so ForegroundColorSpan doesn't override stroke)
        if (style.outlineEnabled) {
            val strokePaint = TextPaint(fillPaint).apply {
                this.style = Paint.Style.STROKE
                this.strokeWidth = (textSizePx * 0.14f).coerceIn(4f, 16f)
                this.strokeJoin = Paint.Join.ROUND
                this.strokeCap = Paint.Cap.ROUND
                this.color = Color.argb(235, 8, 10, 14)
            }
            val strokeLayout = StaticLayout.Builder
                .obtain(cue.text, 0, cue.text.length, strokePaint, maxTextWidth)
                .setAlignment(Layout.Alignment.ALIGN_CENTER)
                .setTextDirection(textDir)
                .setIncludePad(true)
                .setLineSpacing(6f * scaleFactor, 1.22f)
                .build()
            strokeLayout.draw(canvas)
        }

        // 4. Draw filled multi-colored text layout
        fillLayout.draw(canvas)
        canvas.restore()
    }

    fun findActiveWord(cue: TimedCaptionCue, timeMs: Long): TimedWord? {
        if (cue.wordTimings.isEmpty()) return null
        return cue.wordTimings.firstOrNull { timeMs in it.startMs..it.endMs }
            ?: cue.wordTimings.lastOrNull { timeMs >= it.startMs }
            ?: cue.wordTimings.first()
    }
}
