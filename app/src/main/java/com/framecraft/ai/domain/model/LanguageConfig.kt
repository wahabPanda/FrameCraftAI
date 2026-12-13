package com.framecraft.ai.domain.model

import kotlinx.serialization.Serializable

enum class ScriptType {
    LATIN,
    ARABIC_URDU,
    DEVANAGARI,
    BENGALI,
    TAMIL,
    CJK,
    CYRILLIC,
    GENERAL_UNICODE
}

@Serializable
data class LanguageConfig(
    val code: String,
    val englishName: String,
    val nativeName: String,
    val isRtl: Boolean,
    val scriptType: ScriptType,
    val sampleCaption: String,
    val probeChars: String
) {
    val displayLabel: String
        get() = if (nativeName.equals(englishName, ignoreCase = true)) {
            englishName
        } else {
            "$nativeName ($englishName)"
        }
}

data class VoiceOption(
    val id: String,
    val displayName: String,
    val description: String
)

object SupportedLanguages {
    val presets: List<LanguageConfig> = listOf(
        LanguageConfig(
            code = "en",
            englishName = "English",
            nativeName = "English",
            isRtl = false,
            scriptType = ScriptType.LATIN,
            sampleCaption = "One single idea can reshape the entire future",
            probeChars = "Aag"
        ),
        LanguageConfig(
            code = "ur",
            englishName = "Urdu",
            nativeName = "اردو",
            isRtl = true,
            scriptType = ScriptType.ARABIC_URDU,
            sampleCaption = "ایک چھوٹا خیال پوری دنیا بدل سکتا ہے",
            probeChars = "پےٹ"
        ),
        LanguageConfig(
            code = "ar",
            englishName = "Arabic",
            nativeName = "العربية",
            isRtl = true,
            scriptType = ScriptType.ARABIC_URDU,
            sampleCaption = "فكرة واحدة قد تغيّر المستقبل بالكامل",
            probeChars = "ضصق"
        ),
        LanguageConfig(
            code = "hi",
            englishName = "Hindi",
            nativeName = "हिन्दी",
            isRtl = false,
            scriptType = ScriptType.DEVANAGARI,
            sampleCaption = "एक छोटा विचार पूरा भविष्य बदल सकता है",
            probeChars = "कखग"
        ),
        LanguageConfig(
            code = "fa",
            englishName = "Persian",
            nativeName = "فارسی",
            isRtl = true,
            scriptType = ScriptType.ARABIC_URDU,
            sampleCaption = "یک ایده کوچک می‌تواند آینده را بسازد",
            probeChars = "پچژ"
        ),
        LanguageConfig(
            code = "bn",
            englishName = "Bengali",
            nativeName = "বাংলা",
            isRtl = false,
            scriptType = ScriptType.BENGALI,
            sampleCaption = "একটি ছোট ধারণা ভবিষ্যৎ বদলে দিতে পারে",
            probeChars = "কখগ"
        ),
        LanguageConfig(
            code = "ta",
            englishName = "Tamil",
            nativeName = "தமிழ்",
            isRtl = false,
            scriptType = ScriptType.TAMIL,
            sampleCaption = "ஒரு சிறிய எண்ணம் எதிர்காலத்தை மாற்றும்",
            probeChars = "கஙச"
        ),
        LanguageConfig(
            code = "es",
            englishName = "Spanish",
            nativeName = "Español",
            isRtl = false,
            scriptType = ScriptType.LATIN,
            sampleCaption = "Una sola idea puede cambiar todo el futuro",
            probeChars = "Ñáé"
        ),
        LanguageConfig(
            code = "fr",
            englishName = "French",
            nativeName = "Français",
            isRtl = false,
            scriptType = ScriptType.LATIN,
            sampleCaption = "Une seule idée peut transformer votre avenir",
            probeChars = "Éçà"
        ),
        LanguageConfig(
            code = "pt",
            englishName = "Portuguese",
            nativeName = "Português",
            isRtl = false,
            scriptType = ScriptType.LATIN,
            sampleCaption = "Uma única ideia pode mudar o mundo inteiro",
            probeChars = "Ãõç"
        ),
        LanguageConfig(
            code = "id",
            englishName = "Indonesian",
            nativeName = "Bahasa Indonesia",
            isRtl = false,
            scriptType = ScriptType.LATIN,
            sampleCaption = "Satu ide sederhana mampu mengubah masa depan",
            probeChars = "Aag"
        ),
        LanguageConfig(
            code = "tr",
            englishName = "Turkish",
            nativeName = "Türkçe",
            isRtl = false,
            scriptType = ScriptType.LATIN,
            sampleCaption = "Tek bir fikir tüm geleceği değiştirebilir",
            probeChars = "Ğış"
        ),
        LanguageConfig(
            code = "ja",
            englishName = "Japanese",
            nativeName = "日本語",
            isRtl = false,
            scriptType = ScriptType.CJK,
            sampleCaption = "ひとつのアイデアが未来を大きく変える",
            probeChars = "あカ"
        ),
        LanguageConfig(
            code = "ko",
            englishName = "Korean",
            nativeName = "한국어",
            isRtl = false,
            scriptType = ScriptType.CJK,
            sampleCaption = "단 하나의 아이디어가 미래를 바꿀 수 있습니다",
            probeChars = "가나"
        ),
        LanguageConfig(
            code = "zh",
            englishName = "Chinese",
            nativeName = "中文",
            isRtl = false,
            scriptType = ScriptType.CJK,
            sampleCaption = "一个小小的想法就能改变未来",
            probeChars = "中文"
        ),
        LanguageConfig(
            code = "ru",
            englishName = "Russian",
            nativeName = "Русский",
            isRtl = false,
            scriptType = ScriptType.CYRILLIC,
            sampleCaption = "Одна смелая идея способна изменить будущее",
            probeChars = "БГД"
        )
    )

    val voices: List<VoiceOption> = listOf(
        VoiceOption("Charon", "Charon", "Informative, deep, authoritative narrator"),
        VoiceOption("Kore", "Kore", "Clear, firm, poised storytelling voice"),
        VoiceOption("Puck", "Puck", "Upbeat, energetic, fast-paced Shorts tone"),
        VoiceOption("Fenrir", "Fenrir", "Excitable, dramatic, cinematic delivery"),
        VoiceOption("Aoede", "Aoede", "Warm, smooth, conversational narration"),
        VoiceOption("Zephyr", "Zephyr", "Bright, crisp, modern explainer voice"),
        VoiceOption("Leda", "Leda", "Youthful, expressive, engaging presenter"),
        VoiceOption("Orus", "Orus", "Calm, measured documentary tone")
    )

    fun findByCodeOrName(codeOrName: String): LanguageConfig? {
        val norm = codeOrName.trim()
        return presets.firstOrNull {
            it.code.equals(norm, ignoreCase = true) ||
                it.englishName.equals(norm, ignoreCase = true) ||
                it.nativeName.equals(norm, ignoreCase = true)
        }
    }

    fun customLanguage(
        englishOrNativeName: String,
        bcp47Code: String = "",
        forceRtl: Boolean? = null
    ): LanguageConfig {
        val trimmedName = englishOrNativeName.trim().ifEmpty { "Custom" }
        val trimmedCode = bcp47Code.trim().ifEmpty {
            trimmedName.lowercase().take(2).ifEmpty { "en" }
        }
        val detectedRtl = forceRtl ?: detectRtlFromText(trimmedName)
        val script = detectScriptType(trimmedName, detectedRtl)
        return LanguageConfig(
            code = trimmedCode,
            englishName = trimmedName,
            nativeName = trimmedName,
            isRtl = detectedRtl,
            scriptType = script,
            sampleCaption = if (detectedRtl) "$trimmedName — 123" else "Sample caption in $trimmedName",
            probeChars = trimmedName.filter { !it.isWhitespace() }.take(3).ifEmpty { "A" }
        )
    }

    fun detectRtlFromText(text: String): Boolean {
        for (ch in text) {
            if (ch.isWhitespace()) continue
            val dir = Character.getDirectionality(ch)
            if (dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT ||
                dir == Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC
            ) {
                return true
            }
            if (dir == Character.DIRECTIONALITY_LEFT_TO_RIGHT) {
                return false
            }
        }
        return false
    }

    private fun detectScriptType(text: String, isRtl: Boolean): ScriptType {
        if (isRtl) return ScriptType.ARABIC_URDU
        for (ch in text) {
            when (Character.UnicodeBlock.of(ch)) {
                Character.UnicodeBlock.ARABIC,
                Character.UnicodeBlock.ARABIC_SUPPLEMENT -> return ScriptType.ARABIC_URDU
                Character.UnicodeBlock.DEVANAGARI -> return ScriptType.DEVANAGARI
                Character.UnicodeBlock.BENGALI -> return ScriptType.BENGALI
                Character.UnicodeBlock.TAMIL -> return ScriptType.TAMIL
                Character.UnicodeBlock.HIRAGANA,
                Character.UnicodeBlock.KATAKANA,
                Character.UnicodeBlock.HANGUL_SYLLABLES,
                Character.UnicodeBlock.CJK_UNIFIED_IDEOGRAPHS -> return ScriptType.CJK
                Character.UnicodeBlock.CYRILLIC -> return ScriptType.CYRILLIC
                else -> Unit
            }
        }
        return ScriptType.GENERAL_UNICODE
    }
}
