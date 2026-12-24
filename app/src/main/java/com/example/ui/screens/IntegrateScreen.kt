package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.FolderZip
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Webhook
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.ApiCredential
import com.example.data.CredentialStatus
import com.example.data.GeneratedSecrets
import com.example.data.MerchantProfile
import com.example.data.WebhookEvent
import com.example.engine.IntegrationZipBuilder
import com.example.ui.components.CredentialStatusPill
import com.example.ui.components.DeliveryStatusPill
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MonospaceCopyBox
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.HeroObsidianStart
import com.example.ui.theme.JetBrainsMono

@Composable
fun IntegrateScreen(
    profile: MerchantProfile,
    credentials: List<ApiCredential>,
    webhooks: List<WebhookEvent>,
    revealedSecrets: GeneratedSecrets?,
    isBusy: Boolean,
    onGenerateKeys: (label: String, env: String) -> Unit,
    onRevokeKey: (credId: String) -> Unit,
    onDismissSecrets: () -> Unit,
    onSaveWebhookUrl: (String) -> Unit,
    onTestWebhook: (String) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var showGenerateDialog by remember { mutableStateOf(false) }
    var newKeyLabel by remember { mutableStateOf("Production Server Key") }
    var newKeyEnv by remember { mutableStateOf("LIVE") }
    var webhookInput by remember(profile.webhookUrl) { mutableStateOf(profile.webhookUrl) }
    var selectedFileIdx by remember { mutableIntStateOf(0) }

    val activePublicKey = credentials.firstOrNull { it.status == CredentialStatus.ACTIVE.name }?.publicKey
    val integrationFiles = remember(profile.merchantId, profile.upiId, profile.upiDisplayName, activePublicKey) {
        IntegrationZipBuilder.generateFiles(profile, activePublicKey)
    }
    val selectedFile = integrationFiles.getOrElse(selectedFileIdx) { integrationFiles.first() }

    val zipSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/zip")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val bytes = IntegrationZipBuilder.buildZipBytes(integrationFiles)
                context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            }.onSuccess {
                onMessage("Downloaded payverify-integration.zip")
            }.onFailure {
                onMessage("Export failed: ${it.localizedMessage}")
            }
        }
    }

    val envSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("text/plain")
    ) { uri ->
        if (uri != null) {
            runCatching {
                val envContent = integrationFiles.first { it.path == ".env.example" }.content
                context.contentResolver.openOutputStream(uri)?.use { it.write(envContent.toByteArray(Charsets.UTF_8)) }
            }.onSuccess {
                onMessage("Downloaded .env.example")
            }.onFailure {
                onMessage("Export failed: ${it.localizedMessage}")
            }
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // API Credentials section
        item {
            SectionHeader(
                title = "API Credentials",
                subtitle = "Secrets are SHA-256 hashed at rest & shown once",
                trailing = {
                    Button(
                        onClick = { showGenerateDialog = true },
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier.testTag("generate_api_key_button"),
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("New Key")
                    }
                },
            )
        }

        if (credentials.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No API keys generated",
                    message = "Generate a cryptographically secure key pair to connect your backend server and download the integration ZIP.",
                    icon = Icons.Rounded.Key,
                    action = {
                        Button(onClick = { showGenerateDialog = true }) {
                            Text("Generate Live Key Pair")
                        }
                    },
                )
            }
        } else {
            items(credentials, key = { it.id }) { cred ->
                val isActive = cred.status == CredentialStatus.ACTIVE.name
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = "${cred.label} (${cred.environment})",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "Created ${formatTimestamp(cred.createdAt?.toDate())}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            CredentialStatusPill(cred.status)
                        }

                        MonospaceCopyBox(
                            label = "Public API Key",
                            value = cred.publicKey,
                            onCopy = {
                                clipboard.setText(AnnotatedString(cred.publicKey))
                                onMessage("Copied Public API Key")
                            },
                            copyTestTag = "copy_public_key_${cred.id}",
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            MaskedHashTile("Secret", cred.secretKeyPrefix, Modifier.weight(1f))
                            MaskedHashTile("Webhook", cred.webhookSecretPrefix, Modifier.weight(1f))
                        }
                        MaskedHashTile("Device Token", cred.deviceTokenPrefix, Modifier.fillMaxWidth())

                        if (isActive) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TextButton(
                                    onClick = { onRevokeKey(cred.id) },
                                    modifier = Modifier.testTag("revoke_key_${cred.id}"),
                                ) {
                                    Icon(
                                        Icons.Rounded.Block,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.error,
                                        modifier = Modifier.size(16.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Revoke Key", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }

        // Integration ZIP Pack Generator
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Website Integration Pack",
                        subtitle = "${integrationFiles.size} ready-to-deploy backend & SDK files",
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                val slug = profile.merchantId.ifBlank { "merchant" }
                                zipSaver.launch("payverify-integration-$slug.zip")
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("download_zip_button"),
                        ) {
                            Icon(Icons.Rounded.FolderZip, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Download ZIP", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = { envSaver.launch("payverify.env.example") },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("download_env_button"),
                        ) {
                            Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(".env", maxLines = 1)
                        }
                        OutlinedButton(
                            onClick = {
                                IntegrationZipBuilder.shareZip(context, profile.merchantId, integrationFiles)
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("share_zip_button"),
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = "Share ZIP", modifier = Modifier.size(18.dp))
                        }
                    }

                    // File selector tabs
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        integrationFiles.forEachIndexed { idx, file ->
                            FilterChip(
                                selected = selectedFileIdx == idx,
                                onClick = { selectedFileIdx = idx },
                                label = { Text(file.title, maxLines = 1) },
                            )
                        }
                    }

                    // Monospace code preview
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(HeroObsidianStart)
                            .padding(14.dp)
                    ) {
                        Column {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    text = selectedFile.path,
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Color(0xFF93C5FD),
                                )
                                TextButton(
                                    onClick = {
                                        clipboard.setText(AnnotatedString(selectedFile.content))
                                        onMessage("Copied ${selectedFile.path}")
                                    },
                                ) {
                                    Icon(
                                        Icons.Rounded.ContentCopy,
                                        contentDescription = null,
                                        tint = Color(0xFF10B981),
                                        modifier = Modifier.size(14.dp),
                                    )
                                    Spacer(Modifier.width(4.dp))
                                    Text("Copy", color = Color(0xFF10B981), fontSize = 12.sp)
                                }
                            }
                            Spacer(Modifier.height(6.dp))
                            Box(modifier = Modifier.horizontalScroll(rememberScrollState())) {
                                Text(
                                    text = selectedFile.content,
                                    fontFamily = JetBrainsMono,
                                    fontSize = 11.5.sp,
                                    lineHeight = 16.sp,
                                    color = Color(0xFFE2E8F0),
                                )
                            }
                        }
                    }
                }
            }
        }

        // Webhook Tester
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Webhook Endpoint & Test Ping",
                        subtitle = "Signed with HMAC-SHA256 replay-protected header",
                    )
                    OutlinedTextField(
                        value = webhookInput,
                        onValueChange = { webhookInput = it },
                        label = { Text("HTTPS Webhook URL") },
                        placeholder = { Text("https://api.yourdomain.com/api/payverify/webhook") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("webhook_url_input"),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onSaveWebhookUrl(webhookInput) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Text("Save URL")
                        }
                        Button(
                            onClick = { onTestWebhook(webhookInput) },
                            enabled = !isBusy,
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("test_webhook_button"),
                        ) {
                            Icon(Icons.Rounded.Send, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Test Ping")
                        }
                    }

                    if (webhooks.isNotEmpty()) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            webhooks.take(5).forEach { ev ->
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                                ) {
                                    Row(
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .padding(10.dp),
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    ) {
                                        Icon(
                                            Icons.Rounded.Webhook,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.primary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "${ev.eventType} • HTTP ${ev.httpStatusCode}",
                                                style = MaterialTheme.typography.labelMedium,
                                            )
                                            Text(
                                                text = ev.responsePreview.ifBlank { ev.targetUrl },
                                                style = MaterialTheme.typography.bodySmall,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                            )
                                        }
                                        DeliveryStatusPill(ev.deliveryStatus)
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }

    // Generate Key Dialog
    if (showGenerateDialog) {
        AlertDialog(
            onDismissRequest = { showGenerateDialog = false },
            title = { Text("Generate API Key Pair") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "Generates cryptographically random Public Key, Secret Key, Webhook Secret, and Device Token.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OutlinedTextField(
                        value = newKeyLabel,
                        onValueChange = { newKeyLabel = it.take(60) },
                        label = { Text("Key Label") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = newKeyEnv == "LIVE",
                            onClick = { newKeyEnv = "LIVE" },
                            label = { Text("LIVE") },
                        )
                        FilterChip(
                            selected = newKeyEnv == "TEST",
                            onClick = { newKeyEnv = "TEST" },
                            label = { Text("TEST") },
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showGenerateDialog = false
                        onGenerateKeys(newKeyLabel, newKeyEnv)
                    },
                ) {
                    Text("Generate")
                }
            },
            dismissButton = {
                TextButton(onClick = { showGenerateDialog = false }) { Text("Cancel") }
            },
        )
    }

    // One-Time Secret Reveal Dialog
    if (revealedSecrets != null) {
        AlertDialog(
            onDismissRequest = onDismissSecrets,
            icon = {
                Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.secondary)
            },
            title = { Text("Save Your Secret Keys Now") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = "PayVerify stores only SHA-256 hashes in the database. Copy these values into your server .env file before closing — they will not be displayed again.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    MonospaceCopyBox(
                        label = "Public Key",
                        value = revealedSecrets.publicKey,
                        onCopy = {
                            clipboard.setText(AnnotatedString(revealedSecrets.publicKey))
                            onMessage("Copied Public Key")
                        },
                    )
                    MonospaceCopyBox(
                        label = "Secret API Key",
                        value = revealedSecrets.secretKey,
                        onCopy = {
                            clipboard.setText(AnnotatedString(revealedSecrets.secretKey))
                            onMessage("Copied Secret API Key")
                        },
                    )
                    MonospaceCopyBox(
                        label = "Webhook Secret",
                        value = revealedSecrets.webhookSecret,
                        onCopy = {
                            clipboard.setText(AnnotatedString(revealedSecrets.webhookSecret))
                            onMessage("Copied Webhook Secret")
                        },
                    )
                    MonospaceCopyBox(
                        label = "Device Auth Token",
                        value = revealedSecrets.deviceToken,
                        onCopy = {
                            clipboard.setText(AnnotatedString(revealedSecrets.deviceToken))
                            onMessage("Copied Device Auth Token")
                        },
                    )
                }
            },
            confirmButton = {
                Button(onClick = onDismissSecrets) {
                    Text("I Saved These Keys")
                }
            },
        )
    }
}

@Composable
private fun MaskedHashTile(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(10.dp),
        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = value,
                fontFamily = JetBrainsMono,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
