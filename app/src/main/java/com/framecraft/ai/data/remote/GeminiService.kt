package com.framecraft.ai.data.remote

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Base64
import com.framecraft.ai.domain.model.AspectRatio
import com.framecraft.ai.domain.model.GeminiBlueprint
import com.framecraft.ai.domain.model.GeminiSceneBlueprint
import com.framecraft.ai.domain.model.LanguageConfig
import com.framecraft.ai.domain.model.VisualStyle
import com.framecraft.ai.pipeline.AudioProcessor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File
import java.util.Locale
import java.util.UUID
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

data class TtsAudioResult(
    val pcm24kMono: ByteArray,
    val sampleRateHz: Int
)

class GeminiService(
    private val context: Context,
    private val okHttpClient: OkHttpClient = defaultClient()
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = true
    }

    suspend fun generateVideoBlueprint(
        apiKey: String,
        niche: String,
        topicPrompt: String,
        visualStyle: VisualStyle,
        language: LanguageConfig,
        targetDurationSeconds: Int,
        aspectRatio: AspectRatio
    ): GeminiBlueprint = withContext(Dispatchers.IO) {
        val recommendedScenes = (targetDurationSeconds / 5).coerceIn(3, 14)
        val approxWordsPerScene = ((targetDurationSeconds * 2.3) / recommendedScenes).toInt().coerceIn(8, 22)
        val aspectComposition = if (aspectRatio == AspectRatio.PORTRAIT_9_16) {
            "vertical 9:16 portrait composition, strong central focal subject"
        } else {
            "widescreen 16:9 horizontal cinematic composition, balanced rule of thirds"
        }

        val prompt = buildString {
            appendLine("You are an expert viral video scriptwriter, visual director, and YouTube/Shorts SEO strategist.")
            appendLine("Create a complete video production blueprint in strict JSON.")
            appendLine()
            appendLine("Parameters:")
            appendLine("- Niche: $niche")
            appendLine("- Topic / User Prompt: $topicPrompt")
            appendLine("- Target Spoken & Written Language: ${language.englishName} (${language.nativeName}, BCP-47: ${language.code})")
            appendLine("- Target Total Duration: ~$targetDurationSeconds seconds ($recommendedScenes scenes)")
            appendLine("- Visual Style: ${visualStyle.displayName} (${visualStyle.promptSuffix})")
            appendLine("- Aspect Framing: $aspectComposition")
            appendLine()
            appendLine("STRICT LANGUAGE RULES:")
            appendLine("1. hook, seoTitle, seoDescription, hashtags, thumbnailHeadline, scenes[].narration, and scenes[].captionPhrases MUST be written natively in ${language.englishName} (${language.nativeName}) using its authentic native script (for Urdu use Urdu Arabic script اردو, for Hindi use Devanagari हिन्दी, for Arabic use Arabic script العربية, etc. Do NOT Romanize unless the selected language is English/Latin).")
            appendLine("2. scenes[].imagePrompt and thumbnailPrompt MUST be written in rich, vivid ENGLISH so image diffusion models understand them clearly. Include '${visualStyle.promptSuffix}' and '$aspectComposition' cues inside each image prompt. Never include text/letters inside imagePrompt.")
            appendLine("3. Produce exactly $recommendedScenes scenes. Each scene narration should be ~$approxWordsPerScene natural spoken words so the full voiceover matches ~$targetDurationSeconds seconds.")
            appendLine("4. For each scene, split its narration cleanly into short 2-to-5 word captionPhrases in the exact same words & script as narration.")
            appendLine("5. cameraMotion must be one of: ZOOM_IN, ZOOM_OUT, PAN_LEFT, PAN_RIGHT.")
            appendLine("6. thumbnailHeadline should be 2-4 punchy words in ${language.englishName} suitable for a high-CTR 16:9 YouTube thumbnail.")
        }

        val requestPayload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", prompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("temperature", 0.75)
                put("responseMimeType", "application/json")
                put("responseSchema", buildBlueprintSchema())
            })
        }

        val url = "$GEMINI_BASE_URL/models/$SCRIPT_MODEL:generateContent"
        val responseBody = executePost(url, apiKey, requestPayload.toString())
        val rawText = extractFirstTextPart(responseBody)
        val cleanedJson = cleanJsonEnvelope(rawText)

        val parsed = json.decodeFromString<GeminiBlueprint>(cleanedJson)
        validateAndNormalizeBlueprint(parsed)
    }

    suspend fun generateTtsPcm(
        apiKey: String,
        narrationText: String,
        voiceName: String,
        language: LanguageConfig
    ): TtsAudioResult = withContext(Dispatchers.IO) {
        val styledPrompt =
            "Speak naturally in ${language.englishName} (${language.nativeName}) with clear pacing and expressive storytelling:\n$narrationText"

        val payload = buildJsonObject {
            put("contents", buildJsonArray {
                add(buildJsonObject {
                    put("parts", buildJsonArray {
                        add(buildJsonObject { put("text", styledPrompt) })
                    })
                })
            })
            put("generationConfig", buildJsonObject {
                put("responseModalities", buildJsonArray { add(JsonPrimitive("AUDIO")) })
                put("speechConfig", buildJsonObject {
                    put("voiceConfig", buildJsonObject {
                        put("prebuiltVoiceConfig", buildJsonObject {
                            put("voiceName", voiceName)
                        })
                    })
                })
            })
        }

        val url = "$GEMINI_BASE_URL/models/$TTS_MODEL:generateContent"
        val responseStr = executePost(url, apiKey, payload.toString())
        val root = json.parseToJsonElement(responseStr).jsonObject
        val parts = root["candidates"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("content")
            ?.jsonObject
            ?.get("parts")
            ?.jsonArray
            ?: error("Gemini TTS returned no content parts")

        for (element in parts) {
            val inlineData = element.jsonObject["inlineData"]?.jsonObject ?: continue
            val dataB64 = inlineData["data"]?.jsonPrimitive?.contentOrNull ?: continue
            val mimeType = inlineData["mimeType"]?.jsonPrimitive?.contentOrNull ?: "audio/L16;rate=24000"
            val rate = parseSampleRateFromMime(mimeType) ?: 24_000
            val rawBytes = Base64.decode(dataB64, Base64.DEFAULT)
            val normalized24k = if (rate == 24_000) {
                rawBytes
            } else {
                AudioProcessor.resampleMono16BitPcm(rawBytes, rate, 24_000)
            }
            return@withContext TtsAudioResult(pcm24kMono = normalized24k, sampleRateHz = 24_000)
        }
        error("Gemini TTS response contained no inlineData audio payload")
    }

    suspend fun synthesizeDeviceTtsFallback(
        text: String,
        language: LanguageConfig
    ): TtsAudioResult = withContext(Dispatchers.Main) {
        val tempWav = File(context.cacheDir, "tts_fallback_${UUID.randomUUID()}.wav")
        try {
            synthesizeToWavFile(text, language, tempWav)
            withContext(Dispatchers.IO) {
                AudioProcessor.readWavAs24kMonoPcm(tempWav)
            }
        } finally {
            tempWav.delete()
        }
    }

    suspend fun testApiKey(apiKey: String): Result<String> = withContext(Dispatchers.IO) {
        runCatching {
            val request = Request.Builder()
                .url("$GEMINI_BASE_URL/models?pageSize=1")
                .addHeader("x-goog-api-key", apiKey.trim())
                .get()
                .build()
            okHttpClient.newCall(request).execute().use { resp ->
                val body = resp.body?.string().orEmpty()
                if (!resp.isSuccessful) {
                    throw ApiHttpException(resp.code, body)
                }
                "Connected (Gemini API verified)"
            }
        }
    }

    private suspend fun synthesizeToWavFile(
        text: String,
        language: LanguageConfig,
        outputFile: File
    ) = suspendCancellableCoroutine { cont ->
        var tts: TextToSpeech? = null
        val utteranceId = UUID.randomUUID().toString()
        tts = TextToSpeech(context) { status ->
            if (status != TextToSpeech.SUCCESS) {
                tts?.shutdown()
                if (cont.isActive) cont.resumeWithException(IllegalStateException("Device TTS init failed"))
                return@TextToSpeech
            }
            val engine = tts ?: return@TextToSpeech
            val locale = Locale.forLanguageTag(language.code)
            val langResult = engine.setLanguage(locale)
            if (langResult == TextToSpeech.LANG_MISSING_DATA || langResult == TextToSpeech.LANG_NOT_SUPPORTED) {
                engine.language = Locale.US
            }
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(id: String?) = Unit
                override fun onDone(id: String?) {
                    engine.shutdown()
                    if (cont.isActive) cont.resume(Unit)
                }

                @Deprecated("Deprecated in Java")
                override fun onError(id: String?) {
                    engine.shutdown()
                    if (cont.isActive) cont.resumeWithException(IllegalStateException("Device TTS synthesis failed"))
                }

                override fun onError(id: String?, errorCode: Int) {
                    engine.shutdown()
                    if (cont.isActive) {
                        cont.resumeWithException(IllegalStateException("Device TTS error code $errorCode"))
                    }
                }
            })
            val params = Bundle()
            val res = engine.synthesizeToFile(text, params, outputFile, utteranceId)
            if (res != TextToSpeech.SUCCESS) {
                engine.shutdown()
                if (cont.isActive) cont.resumeWithException(IllegalStateException("synthesizeToFile failed"))
            }
        }
        cont.invokeOnCancellation {
            tts?.stop()
            tts?.shutdown()
        }
    }

    private fun executePost(url: String, apiKey: String, jsonBody: String): String {
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toRequestBody(JSON_MEDIA_TYPE))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val bodyStr = response.body?.string().orEmpty()
            if (!response.isSuccessful) {
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                throw ApiHttpException(response.code, bodyStr, retryAfter)
            }
            return bodyStr
        }
    }

    private fun extractFirstTextPart(responseJson: String): String {
        val root = json.parseToJsonElement(responseJson).jsonObject
        val parts = root["candidates"]
            ?.jsonArray
            ?.firstOrNull()
            ?.jsonObject
            ?.get("content")
            ?.jsonObject
            ?.get("parts")
            ?.jsonArray
            ?: error("Gemini returned empty candidates")

        return parts.firstNotNullOfOrNull { it.jsonObject["text"]?.jsonPrimitive?.contentOrNull }
            ?: error("Gemini returned no text in parts")
    }

    private fun cleanJsonEnvelope(raw: String): String {
        val trimmed = raw.trim()
        return if (trimmed.startsWith("```")) {
            trimmed
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
        } else {
            trimmed
        }
    }

    private fun validateAndNormalizeBlueprint(bp: GeminiBlueprint): GeminiBlueprint {
        require(bp.scenes.isNotEmpty()) { "Gemini returned 0 scenes" }
        val normalizedScenes = bp.scenes.mapIndexed { idx, s ->
            val cleanNarration = s.narration.trim()
            val phrases = s.captionPhrases.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty {
                splitNarrationIntoPhrases(cleanNarration)
            }
            GeminiSceneBlueprint(
                sceneNumber = if (s.sceneNumber > 0) s.sceneNumber else idx + 1,
                narration = cleanNarration,
                captionPhrases = phrases,
                imagePrompt = s.imagePrompt.trim().ifEmpty { "Cinematic atmospheric landscape, dramatic lighting" },
                cameraMotion = s.cameraMotion.uppercase().trim()
            )
        }
        return bp.copy(
            seoTitle = bp.seoTitle.trim().ifEmpty { "AI Generated Video" },
            seoDescription = bp.seoDescription.trim(),
            hashtags = bp.hashtags.map { tag ->
                val clean = tag.trim()
                if (clean.startsWith("#")) clean else "#$clean"
            }.filter { it.length > 1 }.distinct(),
            hook = bp.hook.trim(),
            thumbnailHeadline = bp.thumbnailHeadline.trim().ifEmpty { bp.seoTitle.take(28) },
            thumbnailPrompt = bp.thumbnailPrompt.trim().ifEmpty { normalizedScenes.first().imagePrompt },
            scenes = normalizedScenes
        )
    }

    private fun splitNarrationIntoPhrases(narration: String): List<String> {
        val words = narration.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.isEmpty()) return listOf(narration)
        return words.chunked(4).map { it.joinToString(" ") }
    }

    private fun parseSampleRateFromMime(mimeType: String): Int? {
        val match = Regex("rate=(\\d+)").find(mimeType)
        return match?.groupValues?.getOrNull(1)?.toIntOrNull()
    }

    private fun buildBlueprintSchema(): JsonObject = buildJsonObject {
        put("type", "OBJECT")
        put("properties", buildJsonObject {
            put("seoTitle", buildStringSchema("Click-worthy SEO video title in target language"))
            put("seoDescription", buildStringSchema("SEO video description with keywords in target language"))
            put("hashtags", buildJsonObject {
                put("type", "ARRAY")
                put("items", buildStringSchema("Hashtag starting with #"))
            })
            put("hook", buildStringSchema("Opening 1-sentence hook in target language"))
            put("thumbnailHeadline", buildStringSchema("Short 2-4 word catchy headline in target language"))
            put("thumbnailPrompt", buildStringSchema("Detailed English visual image prompt for 16:9 thumbnail"))
            put("scenes", buildJsonObject {
                put("type", "ARRAY")
                put("items", buildJsonObject {
                    put("type", "OBJECT")
                    put("properties", buildJsonObject {
                        put("sceneNumber", buildJsonObject { put("type", "INTEGER") })
                        put("narration", buildStringSchema("Spoken voiceover line in target language"))
                        put("captionPhrases", buildJsonObject {
                            put("type", "ARRAY")
                            put("items", buildStringSchema("2-5 word caption phrase matching narration"))
                        })
                        put("imagePrompt", buildStringSchema("Detailed English diffusion visual prompt"))
                        put("cameraMotion", buildStringSchema("One of ZOOM_IN, ZOOM_OUT, PAN_LEFT, PAN_RIGHT"))
                    })
                    put(
                        "required",
                        JsonArray(
                            listOf(
                                JsonPrimitive("sceneNumber"),
                                JsonPrimitive("narration"),
                                JsonPrimitive("captionPhrases"),
                                JsonPrimitive("imagePrompt"),
                                JsonPrimitive("cameraMotion")
                            )
                        )
                    )
                })
            })
        })
        put(
            "required",
            JsonArray(
                listOf(
                    JsonPrimitive("seoTitle"),
                    JsonPrimitive("seoDescription"),
                    JsonPrimitive("hashtags"),
                    JsonPrimitive("hook"),
                    JsonPrimitive("thumbnailHeadline"),
                    JsonPrimitive("thumbnailPrompt"),
                    JsonPrimitive("scenes")
                )
            )
        )
    }

    private fun buildStringSchema(desc: String): JsonObject = buildJsonObject {
        put("type", "STRING")
        put("description", desc)
    }

    companion object {
        private const val GEMINI_BASE_URL = "https://generativelanguage.googleapis.com/v1beta"
        private const val SCRIPT_MODEL = "gemini-2.5-flash"
        private const val TTS_MODEL = "gemini-2.5-flash-preview-tts"
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(120, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .build()
    }
}
