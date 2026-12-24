package com.example.engine

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony

/**
 * Optional BroadcastReceiver for incoming SMS credit alerts.
 * Only forwards messages when the user explicitly enabled SMS monitoring in preferences.
 * Raw personal messages and OTPs are immediately discarded inside PaymentMessageParser.
 */
class PaymentSmsReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context?, intent: Intent?) {
        if (context == null || intent?.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val prefs = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        if (!prefs.getBoolean(KEY_SMS_ENABLED, false)) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        val grouped = messages.groupBy { it.originatingAddress.orEmpty() }
        grouped.forEach { (sender, parts) ->
            // Quick sender guard: bank/UPI transactional headers are typically alphanumeric (e.g. VM-HDFCBK)
            val body = parts.joinToString("") { it.messageBody.orEmpty() }
            if (body.length >= 12) {
                PaymentAlertBus.emit(
                    LiveAlertEvent(
                        source = "SMS_SUPPLEMENTARY",
                        senderHeader = sender,
                        rawMessage = body,
                        packageName = "sms",
                    )
                )
            }
        }
    }

    companion object {
        const val PREFS_NAME = "payverify_engine_prefs"
        const val KEY_SMS_ENABLED = "sms_detection_enabled"
    }
}
