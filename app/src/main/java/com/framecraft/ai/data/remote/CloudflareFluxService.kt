package com.framecraft.ai.data.remote

import android.util.Base64
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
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
import java.util.concurrent.TimeUnit
import kotlin.random.Random

class CloudflareFluxService(
    private val okHttpClient: OkHttpClient = defaultClient()
) {
    private val json = Json { ignoreUnknownKeys = true }

    suspend fun generateFluxImage(
        accountId: String,
        apiToken: String,
        prompt: String,
        steps: Int,
        outputFile: File
    ): File = withContext(Dispatchers.IO) {
        val cleanPrompt = prompt.trim().take(2000)
        val clampedSteps = steps.coerceIn(1, 8)
        val payload = buildJsonObject {
            put("prompt", cleanPrompt)
            put("steps", clampedSteps)
            put("seed", Random.nextInt(1, 999_999))
        }

        val url =
            "https://api.cloudflare.com/client/v4/accounts/${accountId.trim()}/ai/run/@cf/black-forest-labs/flux-1-schnell"

        val request = Request.Builder()
            .url(url)
            .addHeader("Authorization", "Bearer ${apiToken.trim()}")
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody(JSON_MEDIA_TYPE))
            .build()

        okHttpClient.newCall(request).execute().use { response ->
            val contentType = response.header("Content-Type").orEmpty().lowercase()
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                val retryAfter = response.header("Retry-After")?.toLongOrNull()
                throw ApiHttpException(response.code, errBody, retryAfter)
            }

            val bytes: ByteArray = if (contentType.startsWith("image/")) {
                response.body?.bytes() ?: error("Empty binary image response from Cloudflare")
            } else {
                val bodyStr = response.body?.string().orEmpty()
                val root = json.parseToJsonElement(bodyStr).jsonObject
                val success = root["success"]?.jsonPrimitive?.contentOrNull?.toBooleanStrictOrNull() ?: true
                if (!success) {
                    val errors = root["errors"]?.jsonArray?.toString() ?: bodyStr
                    throw ApiHttpException(400, "Cloudflare error: $errors")
                }
                val b64 = root["result"]?.jsonObject?.get("image")?.jsonPrimitive?.contentOrNull
                    ?: error("Cloudflare response missing result.image base64 payload")
                Base64.decode(b64, Base64.DEFAULT)
            }

            outputFile.parentFile?.mkdirs()
            outputFile.writeBytes(bytes)
            outputFile
        }
    }

    suspend fun testCredential(accountId: String, apiToken: String): Result<String> =
        withContext(Dispatchers.IO) {
            runCatching {
                val url =
                    "https://api.cloudflare.com/client/v4/accounts/${accountId.trim()}/ai/models/search?search=flux&per_page=1"
                val request = Request.Builder()
                    .url(url)
                    .addHeader("Authorization", "Bearer ${apiToken.trim()}")
                    .get()
                    .build()

                okHttpClient.newCall(request).execute().use { resp ->
                    val body = resp.body?.string().orEmpty()
                    if (!resp.isSuccessful) {
                        throw ApiHttpException(resp.code, body)
                    }
                    "Connected (Workers AI verified)"
                }
            }
        }

    companion object {
        private val JSON_MEDIA_TYPE = "application/json; charset=utf-8".toMediaType()

        fun defaultClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(30, TimeUnit.SECONDS)
            .readTimeout(90, TimeUnit.SECONDS)
            .writeTimeout(30, TimeUnit.SECONDS)
            .build()
    }
}
