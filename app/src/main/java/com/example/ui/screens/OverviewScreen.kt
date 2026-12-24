package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalanceWallet
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.HourglassTop
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.PhoneAndroid
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.Sms
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.ApiCredential
import com.example.data.CredentialStatus
import com.example.data.IntegrationStatus
import com.example.data.MerchantProfile
import com.example.data.OrderStatus
import com.example.data.PaymentOrder
import com.example.data.PaymentTransaction
import com.example.data.RegisteredDevice
import com.example.data.VerificationSource
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MetricCard
import com.example.ui.components.MonospaceCopyBox
import com.example.ui.components.OrderStatusPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.StatusPill
import com.example.ui.components.formatCompactInr
import com.example.ui.components.formatInr
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.AmberBright
import com.example.ui.theme.CobaltBright
import com.example.ui.theme.EmeraldBright
import com.example.ui.theme.HeroObsidianEnd
import com.example.ui.theme.HeroObsidianMid
import com.example.ui.theme.HeroObsidianStart
import com.example.ui.theme.JetBrainsMono

@Composable
fun OverviewScreen(
    profile: MerchantProfile,
    orders: List<PaymentOrder>,
    transactions: List<PaymentTransaction>,
    credentials: List<ApiCredential>,
    devices: List<RegisteredDevice>,
    onNavigateToQr: () -> Unit,
    onNavigateToIntegrate: () -> Unit,
    onNavigateToActivity: () -> Unit,
    onNavigateToEngine: () -> Unit,
    onOpenWizard: () -> Unit,
    onCopyFeedback: (String) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    val settledOrders = orders.filter { it.status == OrderStatus.SUCCESS.name }
    val pendingOrders = orders.filter {
        it.status == OrderStatus.PENDING.name ||
            it.status == OrderStatus.CREATED.name ||
            it.status == OrderStatus.UNDER_REVIEW.name
    }
    val failedOrders = orders.filter {
        it.status == OrderStatus.FAILED.name || it.status == OrderStatus.EXPIRED.name
    }
    val totalCollected = settledOrders.sumOf { it.amountInr }
    val activeKeys = credentials.count { it.status == CredentialStatus.ACTIVE.name }
    val activeDevices = devices.count { it.status == CredentialStatus.ACTIVE.name }
    val integration = IntegrationStatus.safeValueOf(profile.integrationStatus)

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        // Obsidian Hero Collection Card
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = Color.Transparent,
                modifier = Modifier.fillMaxWidth(),
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(
                            Brush.linearGradient(
                                listOf(HeroObsidianStart, HeroObsidianMid, HeroObsidianEnd)
                            )
                        )
                        .padding(20.dp)
                ) {
                    Column {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Column {
                                Text(
                                    text = "Verified Collections",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Color(0xFF94A3B8),
                                )
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    text = formatInr(totalCollected),
                                    style = MaterialTheme.typography.displayLarge,
                                    color = Color.White,
                                )
                            }
                            StatusPill(
                                label = integration.label,
                                containerColor = if (integration == IntegrationStatus.CONNECTED || integration == IntegrationStatus.KEYS_GENERATED) {
                                    EmeraldBright.copy(alpha = 0.2f)
                                } else {
                                    AmberBright.copy(alpha = 0.22f)
                                },
                                contentColor = if (integration == IntegrationStatus.CONNECTED || integration == IntegrationStatus.KEYS_GENERATED) {
                                    EmeraldBright
                                } else {
                                    Color(0xFFFCD34D)
                                },
                            )
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            HeroStatChip("Merchant ID", profile.merchantId.ifBlank { "PV-MER" }, Modifier.weight(1f))
                            HeroStatChip("Active Keys", "$activeKeys", Modifier.weight(0.65f))
                            HeroStatChip("Devices", "$activeDevices", Modifier.weight(0.6f))
                        }

                        Spacer(Modifier.height(16.dp))

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            HeroActionButton(
                                icon = Icons.Rounded.QrCode2,
                                label = "New QR",
                                accent = EmeraldBright,
                                onClick = onNavigateToQr,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("overview_new_qr_button"),
                            )
                            HeroActionButton(
                                icon = Icons.Rounded.Key,
                                label = "API Keys",
                                accent = CobaltBright,
                                onClick = onNavigateToIntegrate,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("overview_api_keys_button"),
                            )
                            HeroActionButton(
                                icon = Icons.Rounded.Sms,
                                label = "Test SMS",
                                accent = Color(0xFF38BDF8),
                                onClick = onNavigateToEngine,
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("overview_test_sms_button"),
                            )
                        }
                    }
                }
            }
        }

        // Metric Grid (2x2)
        item {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = "Successful",
                        value = "${settledOrders.size}",
                        icon = Icons.Rounded.CheckCircle,
                        tint = MaterialTheme.colorScheme.secondary,
                        containerTint = MaterialTheme.colorScheme.secondaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                    MetricCard(
                        label = "Pending / Review",
                        value = "${pendingOrders.size}",
                        icon = Icons.Rounded.HourglassTop,
                        tint = MaterialTheme.colorScheme.tertiary,
                        containerTint = MaterialTheme.colorScheme.tertiaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    MetricCard(
                        label = "Failed / Expired",
                        value = "${failedOrders.size}",
                        icon = Icons.Rounded.ErrorOutline,
                        tint = MaterialTheme.colorScheme.error,
                        containerTint = MaterialTheme.colorScheme.errorContainer,
                        modifier = Modifier.weight(1f),
                    )
                    MetricCard(
                        label = "Total Orders",
                        value = "${orders.size}",
                        icon = Icons.Rounded.AccountBalanceWallet,
                        tint = MaterialTheme.colorScheme.primary,
                        containerTint = MaterialTheme.colorScheme.primaryContainer,
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }

        // Merchant Profile Card
        item {
            Surface(
                shape = MaterialTheme.shapes.medium,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    SectionHeader(
                        title = profile.businessName.ifBlank { "Complete Merchant Profile" },
                        subtitle = if (profile.accountLastFour.isNotBlank()) {
                            "${profile.bankName.ifBlank { "Linked Bank" }} •••• ${profile.accountLastFour}"
                        } else {
                            profile.businessEmail.ifBlank { "Configure UPI details for QR payments" }
                        },
                        trailing = {
                            TextButton(onClick = onOpenWizard) {
                                Icon(Icons.Rounded.Tune, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Wizard")
                            }
                        },
                    )
                    if (profile.upiId.isNotBlank()) {
                        MonospaceCopyBox(
                            label = "Configured UPI ID / VPA",
                            value = profile.upiId,
                            onCopy = {
                                clipboard.setText(AnnotatedString(profile.upiId))
                                onCopyFeedback("Copied UPI ID")
                            },
                            copyTestTag = "overview_copy_upi_button",
                        )
                    }
                    if (devices.isEmpty()) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f),
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onNavigateToEngine() },
                        ) {
                            Row(
                                modifier = Modifier.padding(12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(
                                    Icons.Rounded.PhoneAndroid,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onTertiaryContainer,
                                    modifier = Modifier.size(20.dp),
                                )
                                Text(
                                    text = "No Android listener linked yet. Tap to connect payment alerts.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onTertiaryContainer,
                                )
                            }
                        }
                    }
                }
            }
        }

        // Recent Activity
        item {
            SectionHeader(
                title = "Recent Activity",
                subtitle = "Live orders and payment notifications",
                trailing = {
                    if (orders.isNotEmpty() || transactions.isNotEmpty()) {
                        TextButton(onClick = onNavigateToActivity) {
                            Text("View all")
                        }
                    }
                },
            )
        }

        if (transactions.isEmpty() && orders.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No payment activity yet",
                    message = "Generate your first dynamic UPI QR or test a bank credit alert in the Engine tab to see real-time verification logs.",
                    icon = Icons.Rounded.ReceiptLong,
                )
            }
        } else {
            val recentTx = transactions.take(3)
            items(recentTx, key = { "tx_${it.id}" }) { tx ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToActivity() },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.secondaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.ArrowDownward,
                                contentDescription = "Credit alert",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = tx.bankOrApp.ifBlank { "UPI Payment Alert" },
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "${VerificationSource.safeValueOf(tx.verificationSource).label} • ${formatTimestamp(tx.createdAt?.toDate())}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = "+${formatCompactInr(tx.amountInr)}",
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                            Spacer(Modifier.height(4.dp))
                            OrderStatusPill(tx.status)
                        }
                    }
                }
            }

            val recentOrders = orders.take(4)
            items(recentOrders, key = { "ord_${it.id}" }) { order ->
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onNavigateToQr() },
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.primaryContainer),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                Icons.Rounded.QrCode2,
                                contentDescription = "QR order",
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = order.orderRef,
                                fontFamily = JetBrainsMono,
                                style = MaterialTheme.typography.titleSmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Text(
                                text = order.customerNote.ifBlank { formatTimestamp(order.createdAt?.toDate()) },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        Column(horizontalAlignment = Alignment.End) {
                            Text(
                                text = formatCompactInr(order.amountInr),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            Spacer(Modifier.height(4.dp))
                            OrderStatusPill(order.status)
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun HeroStatChip(label: String, value: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(12.dp),
        color = Color.White.copy(alpha = 0.08f),
        border = BorderStroke(1.dp, Color.White.copy(alpha = 0.1f)),
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = Color(0xFF94A3B8),
                maxLines = 1,
            )
            Text(
                text = value,
                fontFamily = JetBrainsMono,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun HeroActionButton(
    icon: ImageVector,
    label: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(12.dp),
        color = accent.copy(alpha = 0.16f),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.35f)),
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center,
        ) {
            Icon(icon, contentDescription = label, tint = accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = Color.White,
                maxLines = 1,
                softWrap = false,
            )
        }
    }
}
