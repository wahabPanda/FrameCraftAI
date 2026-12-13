package com.framecraft.ai.data.remote

import com.framecraft.ai.data.local.vault.ApiVaultStore
import com.framecraft.ai.domain.model.CloudflareCredential
import com.framecraft.ai.domain.model.CredentialStatus
import com.framecraft.ai.domain.model.GeminiCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import java.io.IOException

class ApiHttpException(
    val statusCode: Int,
    val responseBody: String,
    val retryAfterSeconds: Long? = null
) : Exception("HTTP $statusCode: ${responseBody.take(240)}")

class FailoverClient(private val vault: ApiVaultStore) {

    suspend fun <T> executeWithGemini(
        onLog: (String) -> Unit,
        onActiveCredential: (String) -> Unit = {},
        block: suspend (GeminiCredential) -> T
    ): T {
        val settings = vault.settings.value
        val candidates = vault.orderedAvailableGeminiKeys()
        if (candidates.isEmpty()) {
            val all = vault.geminiKeys.value
            val hint = if (all.isEmpty()) {
                "No Gemini API keys configured. Add at least one key in the API Vault tab."
            } else {
                "All Gemini API keys are disabled, invalid, or cooling down. Check API Vault."
            }
            throw IllegalStateException(hint)
        }

        val maxAttempts = if (settings.autoRotateOnError) candidates.size else 1
        var lastError: Throwable? = null

        for (index in 0 until maxAttempts) {
            val cred = candidates[index]
            onActiveCredential("Gemini: ${cred.label} (${cred.maskedKey})")
            try {
                val result = block(cred)
                vault.recordGeminiSuccess(cred.id)
                return result
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                lastError = e
                val classification = classifyError(e)
                vault.recordGeminiFailure(
                    id = cred.id,
                    newStatus = classification.status,
                    cooldownMs = classification.cooldownMs,
                    errorSummary = e.message ?: "Request failed"
                )
                onLog("Gemini [${cred.label}] failed (${classification.reason}).")

                if (index + 1 < maxAttempts) {
                    val nextCred = candidates[index + 1]
                    onLog("Rotating to next Gemini key: [${nextCred.label}]...")
                    if (classification.status == CredentialStatus.COOLDOWN) {
                        delay(750L)
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("All Gemini API keys failed.")
    }

    suspend fun <T> executeWithCloudflare(
        estimatedNeuronsPerCall: Int,
        onLog: (String) -> Unit,
        onActiveCredential: (String) -> Unit = {},
        block: suspend (CloudflareCredential) -> T
    ): T {
        val settings = vault.settings.value
        val candidates = vault.orderedAvailableCloudflareAccounts()
        if (candidates.isEmpty()) {
            val all = vault.cloudflareAccounts.value
            val hint = if (all.isEmpty()) {
                "No Cloudflare accounts configured in API Vault."
            } else {
                "All Cloudflare accounts are disabled, invalid, or in cooldown."
            }
            throw IllegalStateException(hint)
        }

        val maxAttempts = if (settings.autoRotateOnError) candidates.size else 1
        var lastError: Throwable? = null

        for (index in 0 until maxAttempts) {
            val cred = candidates[index]
            onActiveCredential("Cloudflare: ${cred.label} (${cred.maskedAccountId})")
            try {
                val result = block(cred)
                vault.recordCloudflareSuccess(cred.id, estimatedNeuronsPerCall)
                return result
            } catch (ce: CancellationException) {
                throw ce
            } catch (e: Throwable) {
                lastError = e
                val classification = classifyError(e)
                vault.recordCloudflareFailure(
                    id = cred.id,
                    newStatus = classification.status,
                    cooldownMs = classification.cooldownMs,
                    errorSummary = e.message ?: "Cloudflare request failed"
                )
                onLog("Cloudflare [${cred.label}] failed (${classification.reason}).")

                if (index + 1 < maxAttempts) {
                    val nextCred = candidates[index + 1]
                    onLog("Failing over to Cloudflare account: [${nextCred.label}]...")
                    if (classification.status == CredentialStatus.COOLDOWN) {
                        delay(750L)
                    }
                }
            }
        }
        throw lastError ?: IllegalStateException("All Cloudflare accounts failed.")
    }

    private data class ErrorClassification(
        val status: CredentialStatus,
        val cooldownMs: Long,
        val reason: String
    )

    private fun classifyError(e: Throwable): ErrorClassification {
        return when (e) {
            is ApiHttpException -> {
                val bodyLower = e.responseBody.lowercase()
                when {
                    e.statusCode == 401 || e.statusCode == 403 ||
                        bodyLower.contains("api_key_invalid") ||
                        bodyLower.contains("authentication error") -> {
                        ErrorClassification(
                            status = CredentialStatus.INVALID_AUTH,
                            cooldownMs = 0L,
                            reason = "HTTP ${e.statusCode} auth/key rejected"
                        )
                    }

                    e.statusCode == 429 || bodyLower.contains("resource_exhausted") ||
                        bodyLower.contains("quota") || bodyLower.contains("rate limit") -> {
                        val waitMs = ((e.retryAfterSeconds ?: 60L).coerceIn(15L, 600L)) * 1000L
                        ErrorClassification(
                            status = CredentialStatus.RATE_LIMITED,
                            cooldownMs = waitMs,
                            reason = "HTTP 429 quota/rate limit, cooldown ${waitMs / 1000}s"
                        )
                    }

                    e.statusCode in 500..599 -> {
                        ErrorClassification(
                            status = CredentialStatus.COOLDOWN,
                            cooldownMs = 15_000L,
                            reason = "HTTP ${e.statusCode} upstream error"
                        )
                    }

                    else -> {
                        ErrorClassification(
                            status = CredentialStatus.COOLDOWN,
                            cooldownMs = 10_000L,
                            reason = "HTTP ${e.statusCode}"
                        )
                    }
                }
            }

            is IOException -> ErrorClassification(
                status = CredentialStatus.COOLDOWN,
                cooldownMs = 10_000L,
                reason = "Network I/O error: ${e.message}"
            )

            else -> ErrorClassification(
                status = CredentialStatus.COOLDOWN,
                cooldownMs = 10_000L,
                reason = e.message?.take(60) ?: "Unknown error"
            )
        }
    }
}
