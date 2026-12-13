package com.framecraft.ai.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class CredentialStatus(val label: String) {
    ACTIVE("Active"),
    COOLDOWN("Cooldown"),
    RATE_LIMITED("Quota / 429"),
    INVALID_AUTH("Auth Error"),
    DISABLED("Disabled")
}

@Serializable
data class GeminiCredential(
    val id: String,
    val label: String,
    val apiKey: String,
    val isEnabled: Boolean = true,
    val status: CredentialStatus = CredentialStatus.ACTIVE,
    val requestCount: Int = 0,
    val failureCount: Int = 0,
    val cooldownUntilEpochMs: Long = 0L,
    val lastError: String? = null,
    val lastUsedEpochMs: Long = 0L
) {
    val maskedKey: String
        get() = maskSecret(apiKey)

    fun isAvailableAt(nowMs: Long): Boolean =
        isEnabled &&
            status != CredentialStatus.DISABLED &&
            status != CredentialStatus.INVALID_AUTH &&
            nowMs >= cooldownUntilEpochMs
}

@Serializable
data class CloudflareCredential(
    val id: String,
    val label: String,
    val accountId: String,
    val apiToken: String,
    val isEnabled: Boolean = true,
    val status: CredentialStatus = CredentialStatus.ACTIVE,
    val requestCount: Int = 0,
    val estimatedNeuronsUsed: Int = 0,
    val failureCount: Int = 0,
    val cooldownUntilEpochMs: Long = 0L,
    val lastError: String? = null,
    val lastUsedEpochMs: Long = 0L
) {
    val maskedToken: String
        get() = maskSecret(apiToken)

    val maskedAccountId: String
        get() = maskSecret(accountId)

    fun isAvailableAt(nowMs: Long): Boolean =
        isEnabled &&
            status != CredentialStatus.DISABLED &&
            status != CredentialStatus.INVALID_AUTH &&
            nowMs >= cooldownUntilEpochMs
}

@Serializable
data class FailoverSettings(
    val autoRotateOnError: Boolean = true,
    val useStockFallbackOnCfFailure: Boolean = true,
    val useDeviceTtsFallbackOnQuota: Boolean = false,
    val fluxSteps: Int = 4,
    val prefer720pRender: Boolean = false
)

private fun maskSecret(raw: String): String {
    val clean = raw.trim()
    if (clean.length <= 8) return "••••"
    return "${clean.take(4)}••••${clean.takeLast(4)}"
}
