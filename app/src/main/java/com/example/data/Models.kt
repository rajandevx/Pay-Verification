package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

sealed interface UiState<out T> {
    data object Loading : UiState<Nothing>
    data class Success<T>(val data: T) : UiState<T>
    data class Error(val message: String) : UiState<Nothing>
}

enum class AccountStatus(val label: String) {
    ACTIVE("Active"),
    PAUSED("Paused");

    companion object {
        fun safeValueOf(raw: String?): AccountStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class IntegrationStatus(val label: String) {
    NOT_CONNECTED("Not Connected"),
    KEYS_GENERATED("Keys Generated"),
    DEVICE_LINKED("Device Linked"),
    CONNECTED("Connected");

    companion object {
        fun safeValueOf(raw: String?): IntegrationStatus =
            entries.firstOrNull { it.name == raw } ?: NOT_CONNECTED
    }
}

enum class OrderStatus(val label: String) {
    CREATED("Created"),
    PENDING("Pending"),
    SUCCESS("Success"),
    FAILED("Failed"),
    EXPIRED("Expired"),
    UNDER_REVIEW("Under Review");

    companion object {
        fun safeValueOf(raw: String?): OrderStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

enum class VerificationSource(val label: String) {
    QR_ONLY("Dynamic QR"),
    GATEWAY_WEBHOOK("Gateway Webhook"),
    SMS_SUPPLEMENTARY("SMS (Supplementary)"),
    NOTIFICATION_LISTENER("Notification Alert"),
    MANUAL_REVIEW("Manual Review");

    companion object {
        fun safeValueOf(raw: String?): VerificationSource =
            entries.firstOrNull { it.name == raw } ?: QR_ONLY
    }
}

enum class CredentialStatus(val label: String) {
    ACTIVE("Active"),
    REVOKED("Revoked");

    companion object {
        fun safeValueOf(raw: String?): CredentialStatus =
            entries.firstOrNull { it.name == raw } ?: ACTIVE
    }
}

enum class DeliveryStatus(val label: String) {
    PENDING("Pending"),
    SENT("Delivered"),
    FAILED("Failed"),
    SIMULATED("Simulated");

    companion object {
        fun safeValueOf(raw: String?): DeliveryStatus =
            entries.firstOrNull { it.name == raw } ?: PENDING
    }
}

@Keep
@IgnoreExtraProperties
data class MerchantProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val merchantId: String = "",
    val businessName: String = "",
    val displayName: String = "",
    val websiteUrl: String = "",
    val businessEmail: String = "",
    val contactNumber: String = "",
    val upiId: String = "",
    val upiDisplayName: String = "",
    val bankName: String = "",
    val accountLastFour: String = "",
    val webhookUrl: String = "",
    val accountStatus: String = AccountStatus.ACTIVE.name,
    val integrationStatus: String = IntegrationStatus.NOT_CONNECTED.name,
    val setupCompleted: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ApiCredential(
    @DocumentId val id: String = "",
    val userId: String = "",
    val merchantId: String = "",
    val label: String = "",
    val environment: String = "LIVE",
    val publicKey: String = "",
    val secretKeyPrefix: String = "",
    val secretKeyHash: String = "",
    val webhookSecretPrefix: String = "",
    val webhookSecretHash: String = "",
    val deviceTokenPrefix: String = "",
    val deviceTokenHash: String = "",
    val status: String = CredentialStatus.ACTIVE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

/** Ephemeral in-memory secrets shown ONCE upon generation/rotation. Never saved raw to Firestore. */
data class GeneratedSecrets(
    val credentialDocId: String,
    val label: String,
    val environment: String,
    val merchantId: String,
    val publicKey: String,
    val secretKey: String,
    val webhookSecret: String,
    val deviceToken: String,
)

@Keep
@IgnoreExtraProperties
data class PaymentOrder(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderRef: String = "",
    val amountInr: Double = 0.0,
    val currency: String = "INR",
    val customerNote: String = "",
    val upiUri: String = "",
    val status: String = OrderStatus.PENDING.name,
    val verificationSource: String = VerificationSource.QR_ONLY.name,
    val utrReference: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class PaymentTransaction(
    @DocumentId val id: String = "",
    val userId: String = "",
    val orderRef: String = "",
    val amountInr: Double = 0.0,
    val currency: String = "INR",
    val txType: String = "CREDIT",
    val status: String = OrderStatus.UNDER_REVIEW.name,
    val verificationSource: String = VerificationSource.NOTIFICATION_LISTENER.name,
    val utrReference: String = "",
    val senderInfo: String = "",
    val accountLastFour: String = "",
    val messageFingerprint: String = "",
    val bankOrApp: String = "",
    val maskedSnippet: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class RegisteredDevice(
    @DocumentId val id: String = "",
    val userId: String = "",
    val deviceName: String = "",
    val manufacturer: String = "",
    val model: String = "",
    val androidVersion: String = "",
    val smsPermissionGranted: Boolean = false,
    val notificationAccessGranted: Boolean = false,
    val status: String = CredentialStatus.ACTIVE.name,
    @ServerTimestamp val lastSyncAt: Timestamp? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class WebhookEvent(
    @DocumentId val id: String = "",
    val userId: String = "",
    val eventType: String = "",
    val targetUrl: String = "",
    val orderRef: String = "",
    val signaturePreview: String = "",
    val deliveryStatus: String = DeliveryStatus.PENDING.name,
    val httpStatusCode: Long = 0L,
    val responsePreview: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class AuditLog(
    @DocumentId val id: String = "",
    val userId: String = "",
    val action: String = "",
    val resourceType: String = "",
    val resourceId: String = "",
    val details: String = "",
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)
