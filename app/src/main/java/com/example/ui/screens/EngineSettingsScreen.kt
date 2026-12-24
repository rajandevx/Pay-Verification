package com.example.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.CredentialStatus
import com.example.data.MerchantProfile
import com.example.data.RegisteredDevice
import com.example.engine.PaymentNotificationListenerService
import com.example.engine.PaymentSmsReceiver
import com.example.ui.components.CredentialStatusPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatInr
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.JetBrainsMono
import com.example.ui.viewmodel.ParserPreviewState

private data class SampleAlert(val label: String, val sender: String, val body: String)

private val SAMPLE_ALERTS = listOf(
    SampleAlert(
        "HDFC Credit",
        "VM-HDFCBK",
        "Amt Received: INR 499.00 credited to A/c XX1234 on 24-12-26 via UPI Ref 435912345678 from buyer@okicici."
    ),
    SampleAlert(
        "PhonePe UPI",
        "PhonePe Business",
        "Received ₹999.00 from Rahul S (rahul@ybl). UTR: 435987654321. Deposited to HDFC Bank A/c ending 1234."
    ),
    SampleAlert(
        "GPay Credit",
        "Google Pay",
        "You got paid Rs. 20.00 via UPI. Ref No 435911223344 credited to your linked account."
    ),
    SampleAlert(
        "Debit Alert",
        "AD-ICICIB",
        "INR 350.00 debited from A/c XX1234 on 24-12-26 to SWIGGY via UPI Ref 435900998877."
    ),
    SampleAlert(
        "OTP (Blocked)",
        "VK-HDFCBK",
        "Your OTP for UPI login is 482910. Do not share this verification code with anyone."
    ),
)

@Composable
fun EngineSettingsScreen(
    profile: MerchantProfile,
    devices: List<RegisteredDevice>,
    parserPreview: ParserPreviewState,
    isBusy: Boolean,
    onRunParserTest: (rawMessage: String, sender: String, record: Boolean) -> Unit,
    onRegisterDevice: (name: String, smsGranted: Boolean, notificationGranted: Boolean) -> Unit,
    onSyncDevice: (deviceId: String, smsGranted: Boolean, notificationGranted: Boolean) -> Unit,
    onRevokeDevice: (deviceId: String) -> Unit,
    onSaveSettings: (
        businessName: String,
        displayName: String,
        websiteUrl: String,
        businessEmail: String,
        contactNumber: String,
        upiId: String,
        upiDisplayName: String,
        bankName: String,
        accountLastFour: String,
        webhookUrl: String,
    ) -> Unit,
    onSignOut: () -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val prefs = remember { context.getSharedPreferences(PaymentSmsReceiver.PREFS_NAME, Context.MODE_PRIVATE) }

    var notificationAccess by remember { mutableStateOf(PaymentNotificationListenerService.isEnabled(context)) }
    var smsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }
    var smsEnabled by remember { mutableStateOf(prefs.getBoolean(PaymentSmsReceiver.KEY_SMS_ENABLED, false)) }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        smsPermission = granted
        if (granted) {
            smsEnabled = true
            prefs.edit().putBoolean(PaymentSmsReceiver.KEY_SMS_ENABLED, true).apply()
        }
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                notificationAccess = PaymentNotificationListenerService.isEnabled(context)
                smsPermission = ContextCompat.checkSelfPermission(
                    context, Manifest.permission.RECEIVE_SMS
                ) == PackageManager.PERMISSION_GRANTED
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var testSender by remember { mutableStateOf(SAMPLE_ALERTS.first().sender) }
    var testBody by remember { mutableStateOf(SAMPLE_ALERTS.first().body) }

    var businessName by remember(profile.businessName) { mutableStateOf(profile.businessName) }
    var displayName by remember(profile.displayName) { mutableStateOf(profile.displayName) }
    var websiteUrl by remember(profile.websiteUrl) { mutableStateOf(profile.websiteUrl) }
    var businessEmail by remember(profile.businessEmail) { mutableStateOf(profile.businessEmail) }
    var contactNumber by remember(profile.contactNumber) { mutableStateOf(profile.contactNumber) }
    var upiId by remember(profile.upiId) { mutableStateOf(profile.upiId) }
    var upiDisplayName by remember(profile.upiDisplayName) { mutableStateOf(profile.upiDisplayName) }
    var bankName by remember(profile.bankName) { mutableStateOf(profile.bankName) }
    var accountLastFour by remember(profile.accountLastFour) { mutableStateOf(profile.accountLastFour) }
    var webhookUrl by remember(profile.webhookUrl) { mutableStateOf(profile.webhookUrl) }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Android Listener Permissions
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Payment Verification Engine",
                        subtitle = "Privacy-first alert listeners (never reads OTPs or chats)",
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Rounded.NotificationsActive,
                                contentDescription = null,
                                tint = if (notificationAccess) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                            )
                            Column {
                                Text("Notification Listener", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = if (notificationAccess) "Active for UPI & bank alerts" else "Tap Enable to grant access",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        OutlinedButton(
                            onClick = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier.testTag("enable_notif_listener_button"),
                        ) {
                            Text(if (notificationAccess) "Manage" else "Enable")
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                Icons.Rounded.Sms,
                                contentDescription = null,
                                tint = if (smsEnabled && smsPermission) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Column {
                                Text("SMS Credit Alerts (Optional)", style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "Supplementary signal only",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        Switch(
                            checked = smsEnabled && smsPermission,
                            onCheckedChange = { enable ->
                                if (enable) {
                                    if (!smsPermission) {
                                        smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                                    } else {
                                        smsEnabled = true
                                        prefs.edit().putBoolean(PaymentSmsReceiver.KEY_SMS_ENABLED, true).apply()
                                    }
                                } else {
                                    smsEnabled = false
                                    prefs.edit().putBoolean(PaymentSmsReceiver.KEY_SMS_ENABLED, false).apply()
                                }
                            },
                            modifier = Modifier.testTag("sms_detection_switch"),
                        )
                    }

                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.5f),
                    ) {
                        Row(
                            modifier = Modifier.padding(10.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                Icons.Rounded.Shield,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "SMS alerts can be spoofed or delayed. Never treat SMS text containing \"SUCCESS\" as final settlement without gateway confirmation.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                            )
                        }
                    }
                }
            }
        }

        // Interactive Test SMS / Notification Detection Console
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Test SMS / Alert Detection",
                        subtitle = "Verify credit/debit filtering, UTR extraction & dedup hash",
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        SAMPLE_ALERTS.forEach { sample ->
                            FilterChip(
                                selected = testBody == sample.body,
                                onClick = {
                                    testSender = sample.sender
                                    testBody = sample.body
                                },
                                label = { Text(sample.label, maxLines = 1) },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = testSender,
                        onValueChange = { testSender = it },
                        label = { Text("Sender / App Header") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = testBody,
                        onValueChange = { testBody = it },
                        label = { Text("Notification / SMS Body") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("test_sms_input"),
                    )

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { onRunParserTest(testBody, testSender, false) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1f)
                                .testTag("parse_only_button"),
                        ) {
                            Text("Analyze")
                        }
                        Button(
                            onClick = { onRunParserTest(testBody, testSender, true) },
                            shape = RoundedCornerShape(10.dp),
                            modifier = Modifier
                                .weight(1.3f)
                                .testTag("simulate_ingest_button"),
                        ) {
                            Icon(Icons.Rounded.PlayArrow, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Parse & Log")
                        }
                    }

                    val parsed = parserPreview.result
                    if (parsed != null) {
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (parsed.accepted && !parserPreview.duplicateDetected) {
                                MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                            } else {
                                MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.55f)
                            },
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(6.dp),
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        imageVector = if (parsed.accepted && !parserPreview.duplicateDetected) {
                                            Icons.Rounded.CheckCircle
                                        } else {
                                            Icons.Rounded.WarningAmber
                                        },
                                        contentDescription = null,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Text(
                                        text = when {
                                            !parsed.accepted -> parsed.rejectReason
                                            parserPreview.duplicateDetected -> "Duplicate blocked (SHA-256 match)"
                                            else -> "Accepted incoming credit signal"
                                        },
                                        style = MaterialTheme.typography.labelLarge,
                                        fontWeight = FontWeight.Bold,
                                    )
                                }
                                if (parsed.accepted) {
                                    Text(
                                        text = "Amount: ${formatInr(parsed.amountInr)} • UTR: ${parsed.utrReference.ifBlank { "None" }} • ${parsed.bankOrApp}",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                    if (parsed.accountLastFour.isNotBlank()) {
                                        Text(
                                            text = "Account suffix: •••• ${parsed.accountLastFour}",
                                            fontFamily = JetBrainsMono,
                                            style = MaterialTheme.typography.labelSmall,
                                        )
                                    }
                                    Text(
                                        text = "Fingerprint: ${parsed.fingerprint.take(24)}…",
                                        fontFamily = JetBrainsMono,
                                        style = MaterialTheme.typography.labelSmall,
                                    )
                                    if (parserPreview.matchedOrderRef != null) {
                                        StatusPill(
                                            label = "Matched Order: ${parserPreview.matchedOrderRef}",
                                            containerColor = MaterialTheme.colorScheme.primary,
                                            contentColor = MaterialTheme.colorScheme.onPrimary,
                                        )
                                    }
                                    if (parserPreview.recordedMessage != null) {
                                        Text(
                                            text = parserPreview.recordedMessage,
                                            style = MaterialTheme.typography.labelMedium,
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Registered Devices
        item {
            SectionHeader(
                title = "Registered Devices",
                subtitle = "${devices.count { it.status == CredentialStatus.ACTIVE.name }} active listener(s)",
                trailing = {
                    TextButton(
                        onClick = {
                            onRegisterDevice(
                                "${Build.MANUFACTURER} ${Build.MODEL}",
                                smsPermission,
                                notificationAccess,
                            )
                        },
                        modifier = Modifier.testTag("register_device_button"),
                    ) {
                        Text("+ Link This")
                    }
                },
            )
        }

        items(devices, key = { it.id }) { dev ->
            val isActive = dev.status == CredentialStatus.ACTIVE.name
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.PhoneAndroid, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                            Column {
                                Text(dev.deviceName, style = MaterialTheme.typography.titleSmall)
                                Text(
                                    text = "${dev.androidVersion} • Synced ${formatTimestamp(dev.lastSyncAt?.toDate())}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                        CredentialStatusPill(dev.status)
                    }
                    Text(
                        text = "Notifications: ${if (dev.notificationAccessGranted) "On" else "Off"} • SMS: ${if (dev.smsPermissionGranted) "On" else "Off"}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    if (isActive) {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            TextButton(onClick = { onSyncDevice(dev.id, smsPermission, notificationAccess) }) {
                                Icon(Icons.Rounded.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Sync Status")
                            }
                            TextButton(onClick = { onRevokeDevice(dev.id) }) {
                                Icon(
                                    Icons.Rounded.Block,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(16.dp),
                                )
                                Spacer(Modifier.width(4.dp))
                                Text("Revoke", color = MaterialTheme.colorScheme.error)
                            }
                        }
                    }
                }
            }
        }

        // Merchant & UPI Settings
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = "Merchant & UPI Settings",
                        subtitle = profile.merchantId,
                    )
                    OutlinedTextField(
                        value = businessName,
                        onValueChange = { businessName = it },
                        label = { Text("Business Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = upiId,
                        onValueChange = { upiId = it },
                        label = { Text("UPI ID / VPA") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = upiDisplayName,
                        onValueChange = { upiDisplayName = it },
                        label = { Text("UPI Display Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedTextField(
                            value = bankName,
                            onValueChange = { bankName = it },
                            label = { Text("Bank Name") },
                            singleLine = true,
                            modifier = Modifier.weight(1.3f),
                        )
                        OutlinedTextField(
                            value = accountLastFour,
                            onValueChange = { accountLastFour = it.filter(Char::isDigit).take(4) },
                            label = { Text("Last 4") },
                            singleLine = true,
                            modifier = Modifier.weight(1f),
                        )
                    }
                    OutlinedTextField(
                        value = websiteUrl,
                        onValueChange = { websiteUrl = it },
                        label = { Text("Website URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Button(
                        onClick = {
                            onSaveSettings(
                                businessName,
                                displayName,
                                websiteUrl,
                                businessEmail,
                                contactNumber,
                                upiId,
                                upiDisplayName,
                                bankName,
                                accountLastFour,
                                webhookUrl,
                            )
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("save_merchant_settings_button"),
                    ) {
                        Icon(Icons.Rounded.Save, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Save Merchant Settings")
                    }
                }
            }
        }

        // Sign Out
        item {
            OutlinedButton(
                onClick = onSignOut,
                shape = RoundedCornerShape(12.dp),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(50.dp)
                    .testTag("sign_out_button"),
            ) {
                Icon(
                    Icons.AutoMirrored.Rounded.Logout,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.error,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(Modifier.width(8.dp))
                Text("Sign Out", color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}
