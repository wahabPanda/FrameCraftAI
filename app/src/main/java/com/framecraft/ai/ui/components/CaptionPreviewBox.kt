package com.framecraft.ai.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.AsyncImage
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.CaptionPosition
import com.framecraft.ai.domain.model.CaptionStyleConfig
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.WatermarkConfig
import com.framecraft.ai.domain.model.WatermarkMode
import com.framecraft.ai.domain.model.WatermarkPosition
import com.framecraft.ai.pipeline.CaptionTimingEngine
import com.framecraft.ai.render.ScriptFontResolver
import com.framecraft.ai.ui.theme.StudioBorder
import kotlinx.coroutines.delay
import java.io.File

@Composable
fun CaptionPreviewBox(
    language: LanguageConfig,
    aspectRatio: AspectRatio,
    captionStyle: CaptionStyleConfig,
    watermark: WatermarkConfig,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val fontResolver = remember { ScriptFontResolver(context) }
    val composeFontFamily = remember(language.code, language.scriptType) {
        fontResolver.resolveComposeFontFamily(language, bold = true)
    }

    val sampleText = language.sampleCaption
    val wordSpans = remember(sampleText, language.code) {
        CaptionTimingEngine.tokenizeWordSpans(sampleText, language)
    }

    var activeWordIndex by remember(sampleText) { mutableIntStateOf(0) }
    LaunchedEffect(sampleText, captionStyle.wordByWordSync) {
        if (!captionStyle.wordByWordSync || wordSpans.isEmpty()) return@LaunchedEffect
        while (true) {
            delay(650L)
            activeWordIndex = (activeWordIndex + 1) % wordSpans.size
        }
    }

    val annotatedText: AnnotatedString = remember(sampleText, activeWordIndex, captionStyle) {
        buildAnnotatedString {
            append(sampleText)
            if (captionStyle.wordByWordSync && wordSpans.isNotEmpty()) {
                val active = wordSpans[activeWordIndex % wordSpans.size]
                val safeStart = active.start.coerceIn(0, sampleText.length)
                val safeEnd = active.end.coerceIn(safeStart, sampleText.length)
                if (safeEnd > safeStart) {
                    addStyle(
                        style = SpanStyle(
                            color = Color(captionStyle.highlightColorArgb),
                            background = Color(captionStyle.highlightPillArgb)
                        ),
                        start = safeStart,
                        end = safeEnd
                    )
                }
            }
        }
    }

    val previewRatio = if (aspectRatio == AspectRatio.PORTRAIT_9_16) 9f / 12f else 16f / 9f
    val captionAlignment = when (captionStyle.position) {
        CaptionPosition.TOP -> Alignment.TopCenter
        CaptionPosition.CENTER -> Alignment.Center
        CaptionPosition.BOTTOM -> Alignment.BottomCenter
    }

    val wmAlignment = when (watermark.position) {
        WatermarkPosition.TOP_LEFT -> Alignment.TopStart
        WatermarkPosition.TOP_RIGHT -> Alignment.TopEnd
        WatermarkPosition.BOTTOM_LEFT -> Alignment.BottomStart
        WatermarkPosition.BOTTOM_RIGHT -> Alignment.BottomEnd
    }

    Box(
        modifier = modifier
            .fillMaxWidth()
            .heightIn(max = 260.dp),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .aspectRatio(previewRatio)
                .clip(RoundedCornerShape(16.dp))
                .background(
                    Brush.linearGradient(
                        listOf(
                            Color(0xFF0E172A),
                            Color(0xFF1D3557),
                            Color(0xFF131B2E)
                        )
                    )
                )
                .border(1.dp, StudioBorder, RoundedCornerShape(16.dp))
                .padding(14.dp)
        ) {
            // Subtle aspect label
            Text(
                text = "Live ${aspectRatio.label} Preview • ${if (language.isRtl) "RTL" else "LTR"}",
                style = MaterialTheme.typography.labelSmall,
                color = Color.White.copy(alpha = 0.55f),
                modifier = Modifier.align(Alignment.TopCenter)
            )

            // Watermark Preview
            if (watermark.mode != WatermarkMode.NONE) {
                Box(
                    modifier = Modifier
                        .align(wmAlignment)
                        .alpha(watermark.opacity.coerceIn(0.15f, 1f))
                ) {
                    when (watermark.mode) {
                        WatermarkMode.TEXT -> {
                            if (watermark.text.isNotBlank()) {
                                Text(
                                    text = watermark.text,
                                    color = Color.White,
                                    fontSize = 11.sp,
                                    fontWeight = FontWeight.Bold,
                                    modifier = Modifier
                                        .clip(RoundedCornerShape(6.dp))
                                        .background(Color.Black.copy(alpha = 0.5f))
                                        .padding(horizontal = 8.dp, vertical = 3.dp)
                                )
                            }
                        }
                        WatermarkMode.IMAGE -> {
                            val imgFile = watermark.imagePath?.let { File(it) }
                            if (imgFile != null && imgFile.exists()) {
                                AsyncImage(
                                    model = imgFile,
                                    contentDescription = "Watermark Logo",
                                    modifier = Modifier.heightIn(max = 32.dp)
                                )
                            }
                        }
                        WatermarkMode.NONE -> Unit
                    }
                }
            }

            // Caption Preview Box
            val boxAlpha = captionStyle.boxOpacity.coerceIn(0f, 1f)
            val boxColor = Color(captionStyle.boxBackgroundArgb).copy(alpha = boxAlpha)
            Column(
                modifier = Modifier
                    .align(captionAlignment)
                    .padding(vertical = 18.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .background(boxColor)
                    .padding(horizontal = 12.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(
                    text = annotatedText,
                    style = TextStyle(
                        fontFamily = composeFontFamily,
                        fontSize = (captionStyle.fontSizeSp * 0.65f).coerceIn(13f, 24f).sp,
                        fontWeight = FontWeight.Bold,
                        color = Color(captionStyle.textColorArgb),
                        textAlign = TextAlign.Center,
                        textDirection = if (language.isRtl) TextDirection.Rtl else TextDirection.Ltr,
                        shadow = if (captionStyle.outlineEnabled) {
                            Shadow(
                                color = Color.Black,
                                blurRadius = 6f
                            )
                        } else null
                    )
                )
            }
        }
    }
}
