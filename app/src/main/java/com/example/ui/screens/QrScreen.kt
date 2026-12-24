package com.example.ui.screens

import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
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
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Share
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.MerchantProfile
import com.example.data.OrderStatus
import com.example.data.PaymentOrder
import com.example.data.VerificationSource
import com.example.engine.QrCodeEngine
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.MonospaceCopyBox
import com.example.ui.components.OrderStatusPill
import com.example.ui.components.SectionHeader
import com.example.ui.components.formatInr
import com.example.ui.components.formatTimestamp
import com.example.ui.theme.JetBrainsMono

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun QrScreen(
    profile: MerchantProfile,
    orders: List<PaymentOrder>,
    isBusy: Boolean,
    onCreateOrder: (amount: Double, note: String, onCreated: (orderRef: String, upiUri: String) -> Unit) -> Unit,
    onUpdateOrderStatus: (PaymentOrder, OrderStatus, VerificationSource) -> Unit,
    onMessage: (String) -> Unit,
) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    var amountInput by remember { mutableStateOf("499") }
    var noteInput by remember { mutableStateOf("") }
    var activeOrderRef by remember { mutableStateOf<String?>(null) }
    var activeUpiUri by remember { mutableStateOf<String?>(null) }
    var activeAmount by remember { mutableStateOf(0.0) }

    val qrBitmap: Bitmap? = remember(activeUpiUri) {
        activeUpiUri?.let { runCatching { QrCodeEngine.generateBitmap(it, 640) }.getOrNull() }
    }

    val svgSaver = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("image/svg+xml")
    ) { uri ->
        val upi = activeUpiUri
        if (uri != null && upi != null) {
            runCatching {
                val svg = QrCodeEngine.generateSvg(upi)
                context.contentResolver.openOutputStream(uri)?.use { it.write(svg.toByteArray(Charsets.UTF_8)) }
            }.onSuccess {
                onMessage("Exported SVG QR code")
            }.onFailure {
                onMessage("Failed to save SVG: ${it.localizedMessage}")
            }
        }
    }

    val presets = listOf("20", "99", "499", "999", "2499")

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Surface(
                shape = MaterialTheme.shapes.large,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier.fillMaxWidth(),
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SectionHeader(
                        title = "Dynamic UPI QR Generator",
                        subtitle = if (profile.upiId.isNotBlank()) {
                            "Receiving to ${profile.upiId}"
                        } else {
                            "Set your UPI ID in Engine → Settings first"
                        },
                    )

                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        presets.forEach { preset ->
                            FilterChip(
                                selected = amountInput == preset,
                                onClick = { amountInput = preset },
                                label = { Text("₹$preset") },
                            )
                        }
                    }

                    OutlinedTextField(
                        value = amountInput,
                        onValueChange = { input ->
                            val cleaned = input.filter { it.isDigit() || it == '.' }
                            if (cleaned.count { it == '.' } <= 1) amountInput = cleaned
                        },
                        label = { Text("Amount (INR)") },
                        prefix = { Text("₹ ") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qr_amount_input"),
                    )

                    OutlinedTextField(
                        value = noteInput,
                        onValueChange = { noteInput = it.take(80) },
                        label = { Text("Order Note (Optional)") },
                        placeholder = { Text("Invoice #1042 or Plan Name") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("qr_note_input"),
                    )

                    Button(
                        onClick = {
                            val amount = amountInput.toDoubleOrNull()
                            if (amount == null || amount <= 0.0) {
                                onMessage("Enter a valid positive INR amount")
                            } else {
                                onCreateOrder(amount, noteInput) { orderRef, upiUri ->
                                    activeOrderRef = orderRef
                                    activeUpiUri = upiUri
                                    activeAmount = amount
                                    noteInput = ""
                                }
                            }
                        },
                        enabled = !isBusy,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("generate_qr_button"),
                    ) {
                        Icon(Icons.Rounded.QrCode2, contentDescription = null, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(8.dp))
                        Text("Generate Dynamic QR Order")
                    }
                }
            }
        }

        // Active QR Preview Card
        if (qrBitmap != null && activeUpiUri != null && activeOrderRef != null) {
            item {
                Surface(
                    shape = MaterialTheme.shapes.large,
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column {
                                Text(
                                    text = activeOrderRef.orEmpty(),
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = MaterialTheme.colorScheme.primary,
                                )
                                Text(
                                    text = profile.upiDisplayName.ifBlank { profile.businessName },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = formatInr(activeAmount),
                                style = MaterialTheme.typography.headlineSmall,
                                fontWeight = FontWeight.Bold,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }

                        Box(
                            modifier = Modifier
                                .size(240.dp)
                                .clip(RoundedCornerShape(18.dp))
                                .background(Color.White)
                                .padding(10.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Image(
                                bitmap = qrBitmap.asImageBitmap(),
                                contentDescription = "UPI QR code for $activeOrderRef",
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit,
                            )
                        }

                        MonospaceCopyBox(
                            label = "UPI Payment URI",
                            value = activeUpiUri.orEmpty(),
                            onCopy = {
                                clipboard.setText(AnnotatedString(activeUpiUri.orEmpty()))
                                onMessage("Copied UPI URI")
                            },
                            copyTestTag = "qr_copy_uri_button",
                        )

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            OutlinedButton(
                                onClick = {
                                    QrCodeEngine.savePngToGallery(
                                        context, qrBitmap, "payverify_${activeOrderRef}"
                                    ).onSuccess {
                                        onMessage("Saved PNG to Pictures/PayVerify")
                                    }.onFailure {
                                        onMessage("Save failed: ${it.localizedMessage}")
                                    }
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("qr_download_png_button"),
                            ) {
                                Icon(Icons.Rounded.Download, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("PNG", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = { svgSaver.launch("payverify_${activeOrderRef}.svg") },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("qr_download_svg_button"),
                            ) {
                                Icon(Icons.Rounded.Code, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("SVG", maxLines = 1)
                            }
                            OutlinedButton(
                                onClick = {
                                    QrCodeEngine.sharePng(
                                        context, qrBitmap, "payverify_${activeOrderRef}", activeUpiUri.orEmpty()
                                    )
                                },
                                shape = RoundedCornerShape(10.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .testTag("qr_share_button"),
                            ) {
                                Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Share", maxLines = 1)
                            }
                        }

                        Text(
                            text = "Always pair dynamic QR orders with an authorized gateway webhook for authoritative settlement proof.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }
        }

        // Dynamic QR Order History
        item {
            SectionHeader(
                title = "Dynamic QR History",
                subtitle = "${orders.size} order${if (orders.size == 1) "" else "s"} generated",
            )
        }

        if (orders.isEmpty()) {
            item {
                EmptyStateCard(
                    title = "No QR orders yet",
                    message = "Enter an amount above and tap Generate Dynamic QR Order to issue a unique payment URI.",
                    icon = Icons.Rounded.QrCode2,
                )
            }
        } else {
            items(orders, key = { it.id }) { order ->
                val isTerminal = order.status == OrderStatus.SUCCESS.name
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
                                    text = order.orderRef,
                                    fontFamily = JetBrainsMono,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = MaterialTheme.colorScheme.onSurface,
                                )
                                Text(
                                    text = "${order.customerNote.ifBlank { "Payment Order" }} • ${formatTimestamp(order.createdAt?.toDate())}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    text = formatInr(order.amountInr),
                                    style = MaterialTheme.typography.titleSmall,
                                    fontWeight = FontWeight.Bold,
                                )
                                Spacer(Modifier.height(4.dp))
                                OrderStatusPill(order.status)
                            }
                        }

                        if (order.utrReference.isNotBlank()) {
                            Text(
                                text = "UTR: ${order.utrReference} (${VerificationSource.safeValueOf(order.verificationSource).label})",
                                fontFamily = JetBrainsMono,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    activeOrderRef = order.orderRef
                                    activeUpiUri = order.upiUri
                                    activeAmount = order.amountInr
                                },
                            ) {
                                Text("Show QR")
                            }
                            if (!isTerminal) {
                                TextButton(
                                    onClick = {
                                        onUpdateOrderStatus(
                                            order,
                                            OrderStatus.SUCCESS,
                                            VerificationSource.GATEWAY_WEBHOOK
                                        )
                                    },
                                ) {
                                    Icon(Icons.Rounded.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text("Verify Paid")
                                }
                                TextButton(
                                    onClick = {
                                        onUpdateOrderStatus(
                                            order,
                                            OrderStatus.EXPIRED,
                                            VerificationSource.MANUAL_REVIEW
                                        )
                                    },
                                ) {
                                    Text("Expire", color = MaterialTheme.colorScheme.error)
                                }
                            }
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}
