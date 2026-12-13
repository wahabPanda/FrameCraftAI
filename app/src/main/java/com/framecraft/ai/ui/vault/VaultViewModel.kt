package com.framecraft.ai.ui.vault

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import com.framecraft.ai.data.local.vault.ApiVaultStore
import com.framecraft.ai.data.remote.CloudflareFluxService
import com.framecraft.ai.data.remote.GeminiService
import com.framecraft.ai.domain.model.CloudflareCredential
import com.framecraft.ai.domain.model.CredentialStatus
import com.framecraft.ai.domain.model.FailoverSettings
import com.framecraft.ai.domain.model.GeminiCredential
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

class VaultViewModel(
    private val vaultStore: ApiVaultStore,
    private val geminiService: GeminiService,
    private val cloudflareFluxService: CloudflareFluxService
) : ViewModel() {

    val geminiKeys: StateFlow<List<GeminiCredential>> = vaultStore.geminiKeys
    val cloudflareAccounts: StateFlow<List<CloudflareCredential>> = vaultStore.cloudflareAccounts
    val settings: StateFlow<FailoverSettings> = vaultStore.settings

    private val _testStatusMap = MutableStateFlow<Map<String, String>>(emptyMap())
    val testStatusMap: StateFlow<Map<String, String>> = _testStatusMap.asStateFlow()

    fun addGeminiKey(label: String, apiKey: String) {
        viewModelScope.launch { vaultStore.addGeminiKey(label, apiKey) }
    }

    fun removeGeminiKey(id: String) {
        viewModelScope.launch { vaultStore.removeGeminiKey(id) }
    }

    fun toggleGeminiKey(id: String, enabled: Boolean) {
        viewModelScope.launch { vaultStore.toggleGeminiKey(id, enabled) }
    }

    fun resetGeminiKey(id: String) {
        viewModelScope.launch { vaultStore.resetGeminiStatus(id) }
    }

    fun testGeminiKey(cred: GeminiCredential) {
        viewModelScope.launch {
            _testStatusMap.value = _testStatusMap.value + (cred.id to "Testing...")
            val result = geminiService.testApiKey(cred.apiKey)
            result.fold(
                onSuccess = { msg ->
                    vaultStore.resetGeminiStatus(cred.id)
                    _testStatusMap.value = _testStatusMap.value + (cred.id to msg)
                },
                onFailure = { err ->
                    vaultStore.recordGeminiFailure(
                        id = cred.id,
                        newStatus = CredentialStatus.INVALID_AUTH,
                        cooldownMs = 0L,
                        errorSummary = err.message ?: "Test failed"
                    )
                    _testStatusMap.value = _testStatusMap.value + (cred.id to "Failed: ${err.message}")
                }
            )
        }
    }

    fun addCloudflareAccount(label: String, accountId: String, apiToken: String) {
        viewModelScope.launch { vaultStore.addCloudflareAccount(label, accountId, apiToken) }
    }

    fun removeCloudflareAccount(id: String) {
        viewModelScope.launch { vaultStore.removeCloudflareAccount(id) }
    }

    fun toggleCloudflareAccount(id: String, enabled: Boolean) {
        viewModelScope.launch { vaultStore.toggleCloudflareAccount(id, enabled) }
    }

    fun resetCloudflareAccount(id: String) {
        viewModelScope.launch { vaultStore.resetCloudflareStatus(id) }
    }

    fun testCloudflareAccount(cred: CloudflareCredential) {
        viewModelScope.launch {
            _testStatusMap.value = _testStatusMap.value + (cred.id to "Testing...")
            val result = cloudflareFluxService.testCredential(cred.accountId, cred.apiToken)
            result.fold(
                onSuccess = { msg ->
                    vaultStore.resetCloudflareStatus(cred.id)
                    _testStatusMap.value = _testStatusMap.value + (cred.id to msg)
                },
                onFailure = { err ->
                    vaultStore.recordCloudflareFailure(
                        id = cred.id,
                        newStatus = CredentialStatus.INVALID_AUTH,
                        cooldownMs = 0L,
                        errorSummary = err.message ?: "Test failed"
                    )
                    _testStatusMap.value = _testStatusMap.value + (cred.id to "Failed: ${err.message}")
                }
            )
        }
    }

    fun updateSettings(transform: (FailoverSettings) -> FailoverSettings) {
        viewModelScope.launch { vaultStore.updateSettings(transform) }
    }

    class Factory(
        private val vaultStore: ApiVaultStore,
        private val geminiService: GeminiService,
        private val cloudflareFluxService: CloudflareFluxService
    ) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T =
            VaultViewModel(vaultStore, geminiService, cloudflareFluxService) as T
    }
}
