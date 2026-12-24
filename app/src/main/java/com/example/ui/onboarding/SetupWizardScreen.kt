package com.example.ui.onboarding

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.ArrowForward
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.Business
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.example.data.MerchantProfile
import com.example.engine.PaymentNotificationListenerService
import com.example.engine.QrCodeEngine
import com.example.ui.components.PayVerifyLogoMark
import com.example.ui.theme.JetBrainsMono

@Composable
fun SetupWizardScreen(
    profile: MerchantProfile,
    isBusy: Boolean,
    canDismiss: Boolean,
    onDismiss: () -> Unit,
    onComplete: (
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
        smsGranted: Boolean,
        notificationGranted: Boolean,
        autoGenerateKeys: Boolean,
    ) -> Unit,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var step by remember { mutableIntStateOf(0) }
    var businessName by remember { mutableStateOf(profile.businessName) }
    var displayName by remember { mutableStateOf(profile.displayName) }
    var websiteUrl by remember { mutableStateOf(profile.websiteUrl) }
    var businessEmail by remember { mutableStateOf(profile.businessEmail) }
    var contactNumber by remember { mutableStateOf(profile.contactNumber) }

    var upiId by remember { mutableStateOf(profile.upiId) }
    var upiDisplayName by remember { mutableStateOf(profile.upiDisplayName.ifBlank { profile.businessName }) }
    var bankName by remember { mutableStateOf(profile.bankName) }
    var accountLastFour by remember { mutableStateOf(profile.accountLastFour) }
    var webhookUrl by remember { mutableStateOf(profile.webhookUrl) }
    var autoGenerateKeys by remember { mutableStateOf(true) }
    var stepError by remember { mutableStateOf<String?>(null) }

    var notificationAccess by remember {
        mutableStateOf(PaymentNotificationListenerService.isEnabled(context))
    }
    var smsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) ==
                PackageManager.PERMISSION_GRANTED
        )
    }

    val smsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted -> smsPermission = granted }

    val notifLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* optional alert posting */ }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
        ) {
            // Top bar
            Column(modifier = Modifier.padding(horizontal = 20.dp, vertical = 14.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        PayVerifyLogoMark(size = 36.dp)
                        Column {
                            Text(
                                text = "Merchant Setup",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onBackground,
                            )
                            Text(
                                text = profile.merchantId.ifBlank { "PV-MER-PENDING" },
                                fontFamily = JetBrainsMono,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                    }
                    if (canDismiss) {
                        TextButton(onClick = onDismiss) {
                            Text("Close")
                        }
                    }
                }
                Spacer(Modifier.height(14.dp))
                LinearProgressIndicator(
                    progress = { (step + 1) / 3f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(CircleShape),
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    StepLabel("1. Business", active = step == 0, done = step > 0)
                    StepLabel("2. UPI Setup", active = step == 1, done = step > 1)
                    StepLabel("3. Device & Keys", active = step == 2, done = false)
                }
            }

            // Content
            Column(
                modifier = Modifier
                    .weight(1f)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp, vertical = 8.dp),
            ) {
                AnimatedContent(targetState = step, label = "setup_step") { currentStep ->
                    when (currentStep) {
                        0 -> BusinessStep(
                            businessName = businessName,
                            onBusinessName = {
                                businessName = it
                                if (displayName.isBlank()) displayName = it
                                stepError = null
                            },
                            displayName = displayName,
                            onDisplayName = { displayName = it },
                            websiteUrl = websiteUrl,
                            onWebsiteUrl = { websiteUrl = it },
                            businessEmail = businessEmail,
                            onBusinessEmail = { businessEmail = it },
                            contactNumber = contactNumber,
                            onContactNumber = { contactNumber = it },
                        )

                        1 -> UpiStep(
                            upiId = upiId,
                            onUpiId = { upiId = it; stepError = null },
                            upiDisplayName = upiDisplayName,
                            onUpiDisplayName = { upiDisplayName = it },
                            bankName = bankName,
                            onBankName = { bankName = it },
                            accountLastFour = accountLastFour,
                            onAccountLastFour = { accountLastFour = it.filter(Char::isDigit).take(4) },
                            webhookUrl = webhookUrl,
                            onWebhookUrl = { webhookUrl = it },
                        )

                        else -> DeviceStep(
                            notificationAccess = notificationAccess,
                            smsPermission = smsPermission,
                            autoGenerateKeys = autoGenerateKeys,
                            onAutoGenerateKeys = { autoGenerateKeys = it },
                            onOpenNotificationSettings = {
                                context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                            },
                            onRequestSms = {
                                smsLauncher.launch(Manifest.permission.RECEIVE_SMS)
                            },
                            onRequestPostNotifications = {
                                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                    notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                }
                            },
                        )
                    }
                }

                if (stepError != null) {
                    Spacer(Modifier.height(12.dp))
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(
                            text = stepError.orEmpty(),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onErrorContainer,
                            modifier = Modifier.padding(12.dp),
                        )
                    }
                }
                Spacer(Modifier.height(20.dp))
            }

            // Bottom buttons
            Surface(
                tonalElevation = 2.dp,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    if (step > 0) {
                        OutlinedButton(
                            onClick = { step -= 1; stepError = null },
                            modifier = Modifier
                                .weight(1f)
                                .height(50.dp),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Back")
                        }
                    }

                    Button(
                        onClick = {
                            when (step) {
                                0 -> {
                                    if (businessName.trim().length < 2) {
                                        stepError = "Enter your business or website name."
                                    } else {
                                        if (upiDisplayName.isBlank()) upiDisplayName = businessName.trim()
                                        step = 1
                                        stepError = null
                                    }
                                }

                                1 -> {
                                    if (!QrCodeEngine.isValidUpiId(upiId)) {
                                        stepError = "Enter a valid UPI ID (e.g., merchant@okaxis)."
                                    } else {
                                        step = 2
                                        stepError = null
                                    }
                                }

                                else -> {
                                    onComplete(
                                        businessName.trim(),
                                        displayName.trim().ifBlank { businessName.trim() },
                                        websiteUrl.trim(),
                                        businessEmail.trim(),
                                        contactNumber.trim(),
                                        upiId.trim(),
                                        upiDisplayName.trim().ifBlank { businessName.trim() },
                                        bankName.trim(),
                                        accountLastFour.trim(),
                                        webhookUrl.trim(),
                                        smsPermission,
                                        notificationAccess,
                                        autoGenerateKeys,
                                    )
                                }
                            }
                        },
                        enabled = !isBusy,
                        modifier = Modifier
                            .weight(if (step > 0) 1.5f else 1f)
                            .height(50.dp)
                            .testTag("wizard_next_button"),
                        shape = RoundedCornerShape(12.dp),
                    ) {
                        if (isBusy) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(20.dp),
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                            )
                        } else {
                            Text(if (step < 2) "Continue" else "Finish & Launch")
                            Spacer(Modifier.width(6.dp))
                            Icon(
                                if (step < 2) Icons.AutoMirrored.Rounded.ArrowForward else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepLabel(text: String, active: Boolean, done: Boolean) {
    val color = when {
        active -> MaterialTheme.colorScheme.primary
        done -> MaterialTheme.colorScheme.secondary
        else -> MaterialTheme.colorScheme.onSurfaceVariant
    }
    Text(
        text = text,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (active || done) FontWeight.Bold else FontWeight.Medium,
        color = color,
    )
}

@Composable
private fun BusinessStep(
    businessName: String,
    onBusinessName: (String) -> Unit,
    displayName: String,
    onDisplayName: (String) -> Unit,
    websiteUrl: String,
    onWebsiteUrl: (String) -> Unit,
    businessEmail: String,
    onBusinessEmail: (String) -> Unit,
    contactNumber: String,
    onContactNumber: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WizardHeroHeader(
            icon = Icons.Rounded.Business,
            title = "Business Information",
            subtitle = "Tell customers and webhooks who is receiving UPI payments.",
        )
        OutlinedTextField(
            value = businessName,
            onValueChange = onBusinessName,
            label = { Text("Business / Website Name *") },
            placeholder = { Text("ABC Technologies") },
            singleLine = true,
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wizard_business_name_input"),
        )
        OutlinedTextField(
            value = displayName,
            onValueChange = onDisplayName,
            label = { Text("Merchant Display Name") },
            placeholder = { Text("ABC Tech") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = websiteUrl,
            onValueChange = onWebsiteUrl,
            label = { Text("Website URL") },
            placeholder = { Text("https://abctech.in") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = businessEmail,
            onValueChange = onBusinessEmail,
            label = { Text("Business Email") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        OutlinedTextField(
            value = contactNumber,
            onValueChange = onContactNumber,
            label = { Text("Contact Number") },
            placeholder = { Text("+91 98765 43210") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun UpiStep(
    upiId: String,
    onUpiId: (String) -> Unit,
    upiDisplayName: String,
    onUpiDisplayName: (String) -> Unit,
    bankName: String,
    onBankName: (String) -> Unit,
    accountLastFour: String,
    onAccountLastFour: (String) -> Unit,
    webhookUrl: String,
    onWebhookUrl: (String) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WizardHeroHeader(
            icon = Icons.Rounded.AccountBalance,
            title = "UPI Configuration",
            subtitle = "Used automatically for every dynamic QR code and account suffix check.",
        )
        OutlinedTextField(
            value = upiId,
            onValueChange = onUpiId,
            label = { Text("UPI ID / VPA *") },
            placeholder = { Text("merchant@okaxis") },
            singleLine = true,
            isError = upiId.isNotBlank() && !QrCodeEngine.isValidUpiId(upiId),
            supportingText = { Text("Format: handle@bank (e.g., store@okaxis, business@ybl)") },
            modifier = Modifier
                .fillMaxWidth()
                .testTag("wizard_upi_id_input"),
        )
        OutlinedTextField(
            value = upiDisplayName,
            onValueChange = onUpiDisplayName,
            label = { Text("Account Holder / Display Name") },
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(
                value = bankName,
                onValueChange = onBankName,
                label = { Text("Bank Name (Optional)") },
                placeholder = { Text("HDFC Bank") },
                singleLine = true,
                modifier = Modifier.weight(1.3f),
            )
            OutlinedTextField(
                value = accountLastFour,
                onValueChange = onAccountLastFour,
                label = { Text("Last 4 Digits") },
                placeholder = { Text("1234") },
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                singleLine = true,
                modifier = Modifier.weight(1f),
            )
        }
        OutlinedTextField(
            value = webhookUrl,
            onValueChange = onWebhookUrl,
            label = { Text("Webhook URL (Optional)") },
            placeholder = { Text("https://api.yourdomain.com/webhook") },
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
            singleLine = true,
            modifier = Modifier.fillMaxWidth(),
        )
    }
}

@Composable
private fun DeviceStep(
    notificationAccess: Boolean,
    smsPermission: Boolean,
    autoGenerateKeys: Boolean,
    onAutoGenerateKeys: (Boolean) -> Unit,
    onOpenNotificationSettings: () -> Unit,
    onRequestSms: () -> Unit,
    onRequestPostNotifications: () -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        WizardHeroHeader(
            icon = Icons.Rounded.PhoneAndroid,
            title = "Device & Credentials",
            subtitle = "Connect payment alerts and generate your first cryptographically secure API key pair.",
        )

        PermissionCard(
            icon = Icons.Rounded.NotificationsActive,
            title = "Payment Notification Access",
            description = "Recommended: reads only UPI/bank credit alerts from GPay, PhonePe, Paytm & banking apps.",
            granted = notificationAccess,
            buttonLabel = if (notificationAccess) "Connected" else "Enable Access",
            onClick = onOpenNotificationSettings,
        )

        PermissionCard(
            icon = Icons.Rounded.Sms,
            title = "SMS Payment Alerts (Optional)",
            description = "Supplementary only. PayVerify discards OTPs and personal SMS conversations immediately.",
            granted = smsPermission,
            buttonLabel = if (smsPermission) "Granted" else "Grant Permission",
            onClick = onRequestSms,
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            OutlinedButton(
                onClick = onRequestPostNotifications,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
            ) {
                Text("Allow PayVerify Status Notifications")
            }
        }

        Surface(
            shape = MaterialTheme.shapes.medium,
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(14.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "Auto-generate Live API Keys",
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "Creates public key, secret key, webhook secret & device token with SHA-256 hashing.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Spacer(Modifier.width(8.dp))
                Switch(
                    checked = autoGenerateKeys,
                    onCheckedChange = onAutoGenerateKeys,
                )
            }
        }

        Surface(
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        ) {
            Row(
                modifier = Modifier.padding(12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(20.dp),
                )
                Text(
                    text = "For production settlements, pair PayVerify with an authorized payment gateway webhook as your primary proof of payment.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onPrimaryContainer,
                )
            }
        }
    }
}

@Composable
private fun WizardHeroHeader(
    icon: ImageVector,
    title: String,
    subtitle: String,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        modifier = Modifier.padding(bottom = 6.dp),
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.primaryContainer),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(24.dp))
        }
        Column {
            Text(title, style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.onBackground)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    description: String,
    granted: Boolean,
    buttonLabel: String,
    onClick: () -> Unit,
) {
    Surface(
        shape = MaterialTheme.shapes.medium,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            1.dp,
            if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.outlineVariant
        ),
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Icon(
                    icon,
                    contentDescription = null,
                    tint = if (granted) MaterialTheme.colorScheme.secondary else MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurface)
                    Text(description, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
            OutlinedButton(
                onClick = onClick,
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Text(buttonLabel)
            }
        }
    }
}
