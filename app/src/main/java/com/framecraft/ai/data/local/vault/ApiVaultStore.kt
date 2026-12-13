package com.framecraft.ai.data.local.vault

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import com.framecraft.ai.domain.model.CloudflareCredential
import com.framecraft.ai.domain.model.CredentialStatus
import com.framecraft.ai.domain.model.FailoverSettings
import com.framecraft.ai.domain.model.GeminiCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import java.util.UUID

class ApiVaultStore(context: Context) {

    private val appContext = context.applicationContext
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }
    private val mutex = Mutex()
    private val prefs: SharedPreferences = createEncryptedPrefs(appContext)

    private val _geminiKeys = MutableStateFlow(loadGeminiKeys())
    val geminiKeys: StateFlow<List<GeminiCredential>> = _geminiKeys.asStateFlow()

    private val _cloudflareAccounts = MutableStateFlow(loadCloudflareAccounts())
    val cloudflareAccounts: StateFlow<List<CloudflareCredential>> = _cloudflareAccounts.asStateFlow()

    private val _settings = MutableStateFlow(loadSettings())
    val settings: StateFlow<FailoverSettings> = _settings.asStateFlow()

    private var geminiRotationIndex = 0
    private var cloudflareRotationIndex = 0

    suspend fun addGeminiKey(label: String, apiKey: String) {
        val cleanKey = apiKey.trim()
        if (cleanKey.isEmpty()) return
        mutex.withLock {
            val next = _geminiKeys.value + GeminiCredential(
                id = UUID.randomUUID().toString(),
                label = label.trim().ifEmpty { "Gemini Key ${_geminiKeys.value.size + 1}" },
                apiKey = cleanKey
            )
            persistGemini(next)
        }
    }

    suspend fun removeGeminiKey(id: String) {
        mutex.withLock {
            persistGemini(_geminiKeys.value.filterNot { it.id == id })
        }
    }

    suspend fun toggleGeminiKey(id: String, enabled: Boolean) {
        mutex.withLock {
            val next = _geminiKeys.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        isEnabled = enabled,
                        status = if (enabled) CredentialStatus.ACTIVE else CredentialStatus.DISABLED,
                        cooldownUntilEpochMs = if (enabled) 0L else cred.cooldownUntilEpochMs
                    )
                } else cred
            }
            persistGemini(next)
        }
    }

    suspend fun resetGeminiStatus(id: String) {
        mutex.withLock {
            val next = _geminiKeys.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        status = if (cred.isEnabled) CredentialStatus.ACTIVE else CredentialStatus.DISABLED,
                        cooldownUntilEpochMs = 0L,
                        lastError = null
                    )
                } else cred
            }
            persistGemini(next)
        }
    }

    suspend fun addCloudflareAccount(label: String, accountId: String, apiToken: String) {
        val cleanAcc = accountId.trim()
        val cleanTok = apiToken.trim()
        if (cleanAcc.isEmpty() || cleanTok.isEmpty()) return
        mutex.withLock {
            val next = _cloudflareAccounts.value + CloudflareCredential(
                id = UUID.randomUUID().toString(),
                label = label.trim().ifEmpty { "CF Account ${_cloudflareAccounts.value.size + 1}" },
                accountId = cleanAcc,
                apiToken = cleanTok
            )
            persistCloudflare(next)
        }
    }

    suspend fun removeCloudflareAccount(id: String) {
        mutex.withLock {
            persistCloudflare(_cloudflareAccounts.value.filterNot { it.id == id })
        }
    }

    suspend fun toggleCloudflareAccount(id: String, enabled: Boolean) {
        mutex.withLock {
            val next = _cloudflareAccounts.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        isEnabled = enabled,
                        status = if (enabled) CredentialStatus.ACTIVE else CredentialStatus.DISABLED,
                        cooldownUntilEpochMs = if (enabled) 0L else cred.cooldownUntilEpochMs
                    )
                } else cred
            }
            persistCloudflare(next)
        }
    }

    suspend fun resetCloudflareStatus(id: String) {
        mutex.withLock {
            val next = _cloudflareAccounts.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        status = if (cred.isEnabled) CredentialStatus.ACTIVE else CredentialStatus.DISABLED,
                        cooldownUntilEpochMs = 0L,
                        lastError = null
                    )
                } else cred
            }
            persistCloudflare(next)
        }
    }

    suspend fun updateSettings(transform: (FailoverSettings) -> FailoverSettings) {
        mutex.withLock {
            val updated = transform(_settings.value)
            prefs.edit().putString(KEY_SETTINGS, json.encodeToString(updated)).apply()
            _settings.value = updated
        }
    }

    suspend fun orderedAvailableGeminiKeys(nowMs: Long = System.currentTimeMillis()): List<GeminiCredential> =
        mutex.withLock {
            val refreshed = _geminiKeys.value.map { cred ->
                if (cred.isEnabled &&
                    cred.status in setOf(CredentialStatus.RATE_LIMITED, CredentialStatus.COOLDOWN) &&
                    nowMs >= cred.cooldownUntilEpochMs
                ) {
                    cred.copy(status = CredentialStatus.ACTIVE, cooldownUntilEpochMs = 0L)
                } else cred
            }
            if (refreshed != _geminiKeys.value) {
                persistGemini(refreshed)
            }
            val eligible = refreshed.filter { it.isAvailableAt(nowMs) }
            if (eligible.isEmpty()) return@withLock emptyList()
            val start = geminiRotationIndex % eligible.size
            geminiRotationIndex = (geminiRotationIndex + 1) % eligible.size
            eligible.drop(start) + eligible.take(start)
        }

    suspend fun orderedAvailableCloudflareAccounts(
        nowMs: Long = System.currentTimeMillis()
    ): List<CloudflareCredential> = mutex.withLock {
        val refreshed = _cloudflareAccounts.value.map { cred ->
            if (cred.isEnabled &&
                cred.status in setOf(CredentialStatus.RATE_LIMITED, CredentialStatus.COOLDOWN) &&
                nowMs >= cred.cooldownUntilEpochMs
            ) {
                cred.copy(status = CredentialStatus.ACTIVE, cooldownUntilEpochMs = 0L)
            } else cred
        }
        if (refreshed != _cloudflareAccounts.value) {
            persistCloudflare(refreshed)
        }
        val eligible = refreshed.filter { it.isAvailableAt(nowMs) }
        if (eligible.isEmpty()) return@withLock emptyList()
        val start = cloudflareRotationIndex % eligible.size
        cloudflareRotationIndex = (cloudflareRotationIndex + 1) % eligible.size
        eligible.drop(start) + eligible.take(start)
    }

    suspend fun recordGeminiSuccess(id: String) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val next = _geminiKeys.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        status = if (cred.isEnabled) CredentialStatus.ACTIVE else CredentialStatus.DISABLED,
                        requestCount = cred.requestCount + 1,
                        cooldownUntilEpochMs = 0L,
                        lastError = null,
                        lastUsedEpochMs = now
                    )
                } else cred
            }
            persistGemini(next)
        }
    }

    suspend fun recordGeminiFailure(
        id: String,
        newStatus: CredentialStatus,
        cooldownMs: Long,
        errorSummary: String
    ) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val next = _geminiKeys.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        status = if (!cred.isEnabled) CredentialStatus.DISABLED else newStatus,
                        failureCount = cred.failureCount + 1,
                        cooldownUntilEpochMs = if (cooldownMs > 0L) now + cooldownMs else 0L,
                        lastError = errorSummary.take(180),
                        lastUsedEpochMs = now
                    )
                } else cred
            }
            persistGemini(next)
        }
    }

    suspend fun recordCloudflareSuccess(id: String, estimatedNeuronsDelta: Int) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val next = _cloudflareAccounts.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        status = if (cred.isEnabled) CredentialStatus.ACTIVE else CredentialStatus.DISABLED,
                        requestCount = cred.requestCount + 1,
                        estimatedNeuronsUsed = cred.estimatedNeuronsUsed + estimatedNeuronsDelta,
                        cooldownUntilEpochMs = 0L,
                        lastError = null,
                        lastUsedEpochMs = now
                    )
                } else cred
            }
            persistCloudflare(next)
        }
    }

    suspend fun recordCloudflareFailure(
        id: String,
        newStatus: CredentialStatus,
        cooldownMs: Long,
        errorSummary: String
    ) {
        mutex.withLock {
            val now = System.currentTimeMillis()
            val next = _cloudflareAccounts.value.map { cred ->
                if (cred.id == id) {
                    cred.copy(
                        status = if (!cred.isEnabled) CredentialStatus.DISABLED else newStatus,
                        failureCount = cred.failureCount + 1,
                        cooldownUntilEpochMs = if (cooldownMs > 0L) now + cooldownMs else 0L,
                        lastError = errorSummary.take(180),
                        lastUsedEpochMs = now
                    )
                } else cred
            }
            persistCloudflare(next)
        }
    }

    private fun persistGemini(list: List<GeminiCredential>) {
        prefs.edit().putString(KEY_GEMINI, json.encodeToString(list)).apply()
        _geminiKeys.value = list
    }

    private fun persistCloudflare(list: List<CloudflareCredential>) {
        prefs.edit().putString(KEY_CLOUDFLARE, json.encodeToString(list)).apply()
        _cloudflareAccounts.value = list
    }

    private fun loadGeminiKeys(): List<GeminiCredential> {
        val raw = prefs.getString(KEY_GEMINI, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<GeminiCredential>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun loadCloudflareAccounts(): List<CloudflareCredential> {
        val raw = prefs.getString(KEY_CLOUDFLARE, null) ?: return emptyList()
        return runCatching { json.decodeFromString<List<CloudflareCredential>>(raw) }
            .getOrDefault(emptyList())
    }

    private fun loadSettings(): FailoverSettings {
        val raw = prefs.getString(KEY_SETTINGS, null) ?: return FailoverSettings()
        return runCatching { json.decodeFromString<FailoverSettings>(raw) }
            .getOrDefault(FailoverSettings())
    }

    companion object {
        private const val PREF_FILE_NAME = "framecraft_api_vault"
        private const val KEY_GEMINI = "gemini_credentials_v1"
        private const val KEY_CLOUDFLARE = "cloudflare_credentials_v1"
        private const val KEY_SETTINGS = "failover_settings_v1"

        private fun createEncryptedPrefs(context: Context): SharedPreferences {
            return try {
                buildEncryptedPrefs(context)
            } catch (_: Exception) {
                context.deleteSharedPreferences(PREF_FILE_NAME)
                buildEncryptedPrefs(context)
            }
        }

        private fun buildEncryptedPrefs(context: Context): SharedPreferences {
            val masterKey = MasterKey.Builder(context)
                .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
                .build()
            return EncryptedSharedPreferences.create(
                context,
                PREF_FILE_NAME,
                masterKey,
                EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
            )
        }
    }
}
