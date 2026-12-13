package com.framecraft.ai.render

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily
import android.os.Build
import androidx.compose.ui.text.font.FontFamily as ComposeFontFamily
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.ScriptType
import java.io.File
import java.util.concurrent.ConcurrentHashMap

class ScriptFontResolver(private val context: Context) {

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()

    fun resolveTypeface(language: LanguageConfig, bold: Boolean = true): Typeface {
        val cacheKey = "${language.scriptType.name}_${language.code}_$bold"
        typefaceCache[cacheKey]?.let { return it }

        val probe = language.probeChars.ifEmpty { "A" }
        val baseTypeface = if (bold) Typeface.DEFAULT_BOLD else Typeface.DEFAULT

        val resolved = if (supportsAllGlyphs(baseTypeface, probe)) {
            if (language.scriptType == ScriptType.ARABIC_URDU && language.code.equals("ur", true)) {
                findUrduPreferredTypeface(bold) ?: baseTypeface
            } else {
                baseTypeface
            }
        } else {
            buildFallbackChainTypeface(language, probe, bold) ?: baseTypeface
        }

        typefaceCache[cacheKey] = resolved
        return resolved
    }

    fun resolveComposeFontFamily(language: LanguageConfig, bold: Boolean = true): ComposeFontFamily {
        val tf = resolveTypeface(language, bold)
        return ComposeFontFamily(tf)
    }

    private fun findUrduPreferredTypeface(bold: Boolean): Typeface? {
        val urduCandidates = listOf(
            "/system/fonts/NotoNastaliqUrdu-Regular.ttf",
            "/system/fonts/NotoNaskhArabic-Bold.ttf",
            "/system/fonts/NotoNaskhArabic-Regular.ttf",
            "/system/fonts/NotoSansArabic-Bold.ttf",
            "/system/fonts/NotoSansArabic-Regular.ttf"
        )
        return buildCompositeFromPaths(urduCandidates, probe = "پےٹ", bold = bold)
    }

    private fun buildFallbackChainTypeface(
        language: LanguageConfig,
        probe: String,
        bold: Boolean
    ): Typeface? {
        val candidates = mutableListOf<String>()

        // Check app-local custom fonts first if user drops any .ttf into files/fonts
        val localFontsDir = File(context.filesDir, "fonts")
        if (localFontsDir.exists()) {
            localFontsDir.listFiles()
                ?.filter { it.isFile && (it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true)) }
                ?.forEach { candidates += it.absolutePath }
        }

        candidates += when (language.scriptType) {
            ScriptType.ARABIC_URDU -> listOf(
                "/system/fonts/NotoNaskhArabic-Bold.ttf",
                "/system/fonts/NotoNaskhArabic-Regular.ttf",
                "/system/fonts/NotoSansArabic-Bold.ttf",
                "/system/fonts/NotoSansArabic-Regular.ttf",
                "/system/fonts/NotoNastaliqUrdu-Regular.ttf"
            )
            ScriptType.DEVANAGARI -> listOf(
                "/system/fonts/NotoSansDevanagari-Bold.ttf",
                "/system/fonts/NotoSansDevanagari-Regular.ttf",
                "/system/fonts/NotoSansDevanagariUI-Bold.ttf",
                "/system/fonts/NotoSansDevanagariUI-Regular.ttf"
            )
            ScriptType.BENGALI -> listOf(
                "/system/fonts/NotoSansBengali-Bold.ttf",
                "/system/fonts/NotoSansBengali-Regular.ttf",
                "/system/fonts/NotoSansBengaliUI-Bold.ttf"
            )
            ScriptType.TAMIL -> listOf(
                "/system/fonts/NotoSansTamil-Bold.ttf",
                "/system/fonts/NotoSansTamil-Regular.ttf",
                "/system/fonts/NotoSansTamilUI-Bold.ttf"
            )
            ScriptType.CJK -> listOf(
                "/system/fonts/NotoSansCJK-Bold.ttc",
                "/system/fonts/NotoSansCJK-Regular.ttc",
                "/system/fonts/NotoSerifCJK-Regular.ttc"
            )
            ScriptType.CYRILLIC,
            ScriptType.LATIN,
            ScriptType.GENERAL_UNICODE -> listOf(
                "/system/fonts/Roboto-Bold.ttf",
                "/system/fonts/Roboto-Regular.ttf",
                "/system/fonts/NotoSans-Bold.ttf",
                "/system/fonts/NotoSans-Regular.ttf"
            )
        }

        buildCompositeFromPaths(candidates, probe, bold)?.let { return it }

        // Dynamic scan of /system/fonts for any matching font supporting probe glyphs
        val sysFontsDir = File("/system/fonts")
        if (sysFontsDir.exists()) {
            val discovered = sysFontsDir.listFiles()
                ?.asSequence()
                ?.filter {
                    it.isFile && (it.name.endsWith(".ttf", true) ||
                        it.name.endsWith(".otf", true) ||
                        it.name.endsWith(".ttc", true))
                }
                ?.map { it.absolutePath }
                ?.toList()
                .orEmpty()
            return buildCompositeFromPaths(discovered, probe, bold)
        }
        return null
    }

    private fun buildCompositeFromPaths(
        paths: List<String>,
        probe: String,
        bold: Boolean
    ): Typeface? {
        val matchingFile = paths
            .map { File(it) }
            .firstOrNull { file ->
                file.exists() && file.canRead() && runCatching {
                    val tf = Typeface.createFromFile(file)
                    supportsAllGlyphs(tf, probe)
                }.getOrDefault(false)
            } ?: return null

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            runCatching {
                val latinFile = listOf(
                    "/system/fonts/Roboto-Bold.ttf",
                    "/system/fonts/Roboto-Regular.ttf"
                ).map { File(it) }.firstOrNull { it.exists() }

                val primaryFile = latinFile ?: matchingFile
                val primaryFamily = FontFamily.Builder(Font.Builder(primaryFile).build()).build()
                val builder = Typeface.CustomFallbackBuilder(primaryFamily)
                if (matchingFile.absolutePath != primaryFile.absolutePath) {
                    val scriptFamily = FontFamily.Builder(Font.Builder(matchingFile).build()).build()
                    builder.addCustomFallback(scriptFamily)
                }
                return builder.build()
            }
        }

        val tf = Typeface.createFromFile(matchingFile)
        return if (bold) Typeface.create(tf, Typeface.BOLD) else tf
    }

    private fun supportsAllGlyphs(typeface: Typeface, probe: String): Boolean {
        val paint = Paint().apply { this.typeface = typeface }
        var offset = 0
        while (offset < probe.length) {
            val cp = probe.codePointAt(offset)
            val charStr = String(Character.toChars(cp))
            if (!Character.isWhitespace(cp) && !paint.hasGlyph(charStr)) {
                return false
            }
            offset += Character.charCount(cp)
        }
        return true
    }
}
