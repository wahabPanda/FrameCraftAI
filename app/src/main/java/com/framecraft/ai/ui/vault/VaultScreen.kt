package com.framecraft.ai.ui.vault

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.framecraft.ai.domain.model.CloudflareCredential
import com.framecraft.ai.domain.model.CredentialStatus
import com.framecraft.ai.domain.model.GeminiCredential
import com.framecraft.ai.ui.components.StatusPill
import com.framecraft.ai.ui.components.StudioSectionCard
import com.framecraft.ai.ui.theme.StudioAmber
import com.framecraft.ai.ui.theme.StudioBorder
import com.framecraft.ai.ui.theme.StudioCoral
import com.framecraft.ai.ui.theme.StudioCyan
import com.framecraft.ai.ui.theme.StudioEmerald
import com.framecraft.ai.ui.theme.StudioSurfaceElevated

@Composable
fun VaultScreen(viewModel: VaultViewModel) {
    val geminiKeys by viewModel.geminiKeys.collectAsState()
    val cfAccounts by viewModel.cloudflareAccounts.collectAsState()
    val settings by viewModel.settings.collectAsState()
    val testStatus by viewModel.testStatusMap.collectAsState()

    var showAddGeminiDialog by remember { mutableStateOf(false) }
    var showAddCloudflareDialog by remember { mutableStateOf(false) }

    val now = System.currentTimeMillis()
    val activeGemini = geminiKeys.count { it.isAvailableAt(now) }
    val activeCf = cfAccounts.count { it.isAvailableAt(now) }
    val totalNeuronsUsed = cfAccounts.sumOf { it.estimatedNeuronsUsed }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp),
        contentPadding = PaddingValues(top = 14.dp, bottom = 32.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                Column {
                    Text("Encrypted API Vault", style = MaterialTheme.typography.headlineMedium)
                    Text(
                        text = "Android Keystore AES-256 + Automatic 429/Auth Failover",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        // Policy & Free-Tier Quota Notice
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = StudioAmber.copy(alpha = 0.12f),
                border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.45f)),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(14.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.Top
                ) {
                    Icon(
                        Icons.Rounded.WarningAmber,
                        contentDescription = null,
                        tint = StudioAmber,
                        modifier = Modifier.size(22.dp)
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text(
                            text = "Free-Tier Quota & Key Safety Notice",
                            style = MaterialTheme.typography.titleSmall,
                            color = StudioAmber,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "Free-tier APIs enforce strict RPM/daily limits and acceptable-use policies (e.g., Cloudflare Workers AI free tier allocates ~10,000 Neurons/day). Always store dedicated test or secondary API keys here rather than main production keys.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }
        }

        // Live Quota / Usage Overview
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                VaultMetricCard(
                    title = "Gemini Keys",
                    value = "$activeGemini / ${geminiKeys.size}",
                    subtitle = "${geminiKeys.sumOf { it.requestCount }} calls",
                    accent = if (activeGemini > 0) StudioEmerald else StudioCoral,
                    modifier = Modifier.weight(1f)
                )
                VaultMetricCard(
                    title = "Cloudflare",
                    value = "$activeCf / ${cfAccounts.size}",
                    subtitle = "~$totalNeuronsUsed Neurons",
                    accent = if (activeCf > 0) StudioCyan else StudioAmber,
                    modifier = Modifier.weight(1f)
                )
            }
        }

        // Gemini Keys Section
        item {
            StudioSectionCard(
                title = "Gemini API Keys",
                subtitle = "Used for Script/SEO JSON & Gemini TTS voices",
                icon = Icons.Rounded.Key,
                trailing = {
                    Button(
                        onClick = { showAddGeminiDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add Key")
                    }
                }
            ) {
                if (geminiKeys.isEmpty()) {
                    Text(
                        text = "No Gemini API keys added yet. Add at least one key to generate scripts and voiceovers.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(geminiKeys, key = { it.id }) { cred ->
            GeminiCredentialCard(
                cred = cred,
                testFeedback = testStatus[cred.id],
                onToggle = { enabled -> viewModel.toggleGeminiKey(cred.id, enabled) },
                onTest = { viewModel.testGeminiKey(cred) },
                onReset = { viewModel.resetGeminiKey(cred.id) },
                onDelete = { viewModel.removeGeminiKey(cred.id) }
            )
        }

        // Cloudflare Workers AI Section
        item {
            StudioSectionCard(
                title = "Cloudflare Workers AI Accounts",
                subtitle = "@cf/black-forest-labs/flux-1-schnell visual generator",
                icon = Icons.Rounded.Cloud,
                trailing = {
                    Button(
                        onClick = { showAddCloudflareDialog = true },
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp)
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Add CF")
                    }
                }
            ) {
                if (cfAccounts.isEmpty()) {
                    Text(
                        text = "No Cloudflare accounts added. Stock & procedural fallback visuals will be used if enabled below.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        items(cfAccounts, key = { it.id }) { cred ->
            CloudflareCredentialCard(
                cred = cred,
                testFeedback = testStatus[cred.id],
                onToggle = { enabled -> viewModel.toggleCloudflareAccount(cred.id, enabled) },
                onTest = { viewModel.testCloudflareAccount(cred) },
                onReset = { viewModel.resetCloudflareAccount(cred.id) },
                onDelete = { viewModel.removeCloudflareAccount(cred.id) }
            )
        }

        // Failover & Render Preferences
        item {
            StudioSectionCard(
                title = "Failover & Render Engine",
                subtitle = "Automatic rotation, fallback & hardware encoder preferences",
                icon = Icons.Rounded.Tune
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Auto-Rotate on 429 / Auth Errors", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Automatically switch to next healthy key on quota or rate limits",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.autoRotateOnError,
                        onCheckedChange = { on -> viewModel.updateSettings { it.copy(autoRotateOnError = on) } }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Stock / Procedural Visual Fallback", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Use Wikimedia stock / procedural art if Cloudflare Flux fails",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.useStockFallbackOnCfFailure,
                        onCheckedChange = { on ->
                            viewModel.updateSettings { it.copy(useStockFallbackOnCfFailure = on) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("On-Device TTS Fallback on Quota", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Use Android TextToSpeech if all Gemini TTS keys exhaust quota",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.useDeviceTtsFallbackOnQuota,
                        onCheckedChange = { on ->
                            viewModel.updateSettings { it.copy(useDeviceTtsFallbackOnQuota = on) }
                        }
                    )
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Fast 720p MP4 Export Mode", style = MaterialTheme.typography.bodyMedium)
                        Text(
                            "Render 720p instead of 1080p for faster encoding on mid-range chips",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = settings.prefer720pRender,
                        onCheckedChange = { on -> viewModel.updateSettings { it.copy(prefer720pRender = on) } }
                    )
                }

                Text(
                    text = "Flux-1-Schnell Steps: ${settings.fluxSteps} (higher = more detail, more Neurons)",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = settings.fluxSteps.toFloat(),
                    onValueChange = { v -> viewModel.updateSettings { it.copy(fluxSteps = v.toInt()) } },
                    valueRange = 2f..8f,
                    steps = 5
                )
            }
        }
    }

    if (showAddGeminiDialog) {
        AddGeminiKeyDialog(
            onAdd = { label, key ->
                viewModel.addGeminiKey(label, key)
                showAddGeminiDialog = false
            },
            onDismiss = { showAddGeminiDialog = false }
        )
    }

    if (showAddCloudflareDialog) {
        AddCloudflareDialog(
            onAdd = { label, accId, token ->
                viewModel.addCloudflareAccount(label, accId, token)
                showAddCloudflareDialog = false
            },
            onDismiss = { showAddCloudflareDialog = false }
        )
    }
}

@Composable
private fun VaultMetricCard(
    title: String,
    value: String,
    subtitle: String,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.titleLarge, color = accent, fontWeight = FontWeight.Bold)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun GeminiCredentialCard(
    cred: GeminiCredential,
    testFeedback: String?,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = statusColor(cred.status)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(cred.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "${cred.maskedKey} • ${cred.requestCount} ok / ${cred.failureCount} err",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Switch(checked = cred.isEnabled, onCheckedChange = onToggle)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(text = cred.status.label, color = statusColor)
                val cooldownSec = ((cred.cooldownUntilEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                if (cooldownSec > 0L) {
                    StatusPill(text = "Cooldown ${cooldownSec}s", color = StudioAmber)
                }
            }

            if (!testFeedback.isNullOrBlank()) {
                Text(testFeedback, style = MaterialTheme.typography.labelSmall, color = StudioCyan)
            } else if (!cred.lastError.isNullOrBlank()) {
                Text(cred.lastError, style = MaterialTheme.typography.labelSmall, color = StudioCoral, maxLines = 2)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onTest) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Test")
                }
                OutlinedButton(onClick = onReset) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = StudioCoral)
                }
            }
        }
    }
}

@Composable
private fun CloudflareCredentialCard(
    cred: CloudflareCredential,
    testFeedback: String?,
    onToggle: (Boolean) -> Unit,
    onTest: () -> Unit,
    onReset: () -> Unit,
    onDelete: () -> Unit
) {
    val statusColor = statusColor(cred.status)
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = StudioSurfaceElevated,
        border = BorderStroke(1.dp, StudioBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(cred.label, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Bold)
                    Text(
                        text = "ID: ${cred.maskedAccountId} · Token: ${cred.maskedToken}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${cred.requestCount} images · ~${cred.estimatedNeuronsUsed} / 10,000 daily Neurons est.",
                        style = MaterialTheme.typography.labelSmall,
                        color = StudioCyan
                    )
                }
                Switch(checked = cred.isEnabled, onCheckedChange = onToggle)
            }

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                StatusPill(text = cred.status.label, color = statusColor)
                val cooldownSec = ((cred.cooldownUntilEpochMs - System.currentTimeMillis()) / 1000L).coerceAtLeast(0L)
                if (cooldownSec > 0L) {
                    StatusPill(text = "Cooldown ${cooldownSec}s", color = StudioAmber)
                }
            }

            if (!testFeedback.isNullOrBlank()) {
                Text(testFeedback, style = MaterialTheme.typography.labelSmall, color = StudioCyan)
            } else if (!cred.lastError.isNullOrBlank()) {
                Text(cred.lastError, style = MaterialTheme.typography.labelSmall, color = StudioCoral, maxLines = 2)
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                OutlinedButton(onClick = onTest) {
                    Icon(Icons.Rounded.Shield, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Test")
                }
                OutlinedButton(onClick = onReset) {
                    Icon(Icons.Rounded.Refresh, contentDescription = null, modifier = Modifier.size(15.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Reset")
                }
                Spacer(Modifier.weight(1f))
                IconButton(onClick = onDelete) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", tint = StudioCoral)
                }
            }
        }
    }
}

private fun statusColor(status: CredentialStatus): Color = when (status) {
    CredentialStatus.ACTIVE -> StudioEmerald
    CredentialStatus.COOLDOWN -> StudioAmber
    CredentialStatus.RATE_LIMITED -> StudioAmber
    CredentialStatus.INVALID_AUTH -> StudioCoral
    CredentialStatus.DISABLED -> Color.Gray
}

@Composable
private fun AddGeminiKeyDialog(
    onAdd: (String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember { mutableStateOf("") }
    var apiKey by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Gemini API Key") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (e.g. Test Key 1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text("Gemini API Key") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(onClick = { onAdd(label, apiKey) }, enabled = apiKey.isNotBlank()) {
                Text("Save to Vault")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun AddCloudflareDialog(
    onAdd: (String, String, String) -> Unit,
    onDismiss: () -> Unit
) {
    var label by remember { mutableStateOf("") }
    var accountId by remember { mutableStateOf("") }
    var apiToken by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add Cloudflare Workers AI") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Label (e.g. CF Account 1)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = accountId,
                    onValueChange = { accountId = it },
                    label = { Text("Cloudflare Account ID") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = apiToken,
                    onValueChange = { apiToken = it },
                    label = { Text("Workers AI API Token") },
                    visualTransformation = PasswordVisualTransformation(),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onAdd(label, accountId, apiToken) },
                enabled = accountId.isNotBlank() && apiToken.isNotBlank()
            ) {
                Text("Save to Vault")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
