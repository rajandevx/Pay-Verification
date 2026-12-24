package com.example.engine

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow

data class LiveAlertEvent(
    val source: String, // NOTIFICATION_LISTENER | SMS_SUPPLEMENTARY
    val senderHeader: String,
    val rawMessage: String,
    val packageName: String,
)

/**
 * Real-time Android NotificationListenerService for UPI & banking apps.
 * Only forwards notifications from recognized payment apps/senders to PaymentMessageParser.
 */
class PaymentNotificationListenerService : NotificationListenerService() {

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        super.onNotificationPosted(sbn)
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName.orEmpty()
        if (pkg == packageName) return
        if (!ALLOWED_PAYMENT_PACKAGES.contains(pkg) && !isLikelyPaymentPackage(pkg)) return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString().orEmpty()
        val text = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_TEXT)?.toString().orEmpty()

        val combined = "$title $text".trim()
        if (combined.length < 10) return

        PaymentAlertBus.emit(
            LiveAlertEvent(
                source = "NOTIFICATION_LISTENER",
                senderHeader = title.ifBlank { pkg },
                rawMessage = combined,
                packageName = pkg,
            )
        )
    }

    private fun isLikelyPaymentPackage(pkg: String): Boolean {
        val lower = pkg.lowercase()
        return lower.contains("upi") ||
            lower.contains("bank") ||
            lower.contains("paytm") ||
            lower.contains("phonepe") ||
            lower.contains("paisa") ||
            lower.contains("bhim") ||
            lower.contains("hdfc") ||
            lower.contains("icici") ||
            lower.contains("sbi") ||
            lower.contains("axis") ||
            lower.contains("kotak")
    }

    companion object {
        private val ALLOWED_PAYMENT_PACKAGES = setOf(
            "com.google.android.apps.nbu.paisa.user", // Google Pay
            "com.phonepe.app",
            "net.one97.paytm",
            "in.org.npci.upiapp", // BHIM
            "in.amazon.mShop.android.shopping",
            "com.snapwork.hdfc",
            "com.csam.icici.bank.imobile",
            "com.sbi.lotusintouch",
            "com.axis.mobile",
            "com.msf.kbank.mobile",
        )

        fun isEnabled(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ).orEmpty()
            val expected = ComponentName(context, PaymentNotificationListenerService::class.java).flattenToString()
            return flat.contains(expected) || flat.contains(context.packageName)
        }
    }
}

object PaymentAlertBus {
    private val _events = MutableSharedFlow<LiveAlertEvent>(extraBufferCapacity = 32)
    val events: SharedFlow<LiveAlertEvent> = _events.asSharedFlow()

    fun emit(event: LiveAlertEvent) {
        _events.tryEmit(event)
    }
}
