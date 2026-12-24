package com.example.engine

import android.util.Base64
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

object CryptoEngine {
    private val secureRandom = SecureRandom()

    fun generateMerchantId(): String {
        val number = 100000 + secureRandom.nextInt(900000)
        return "PV-MER-$number"
    }

    fun generateOrderRef(): String {
        val bytes = ByteArray(4)
        secureRandom.nextBytes(bytes)
        val hex = bytes.joinToString("") { "%02X".format(it) }
        return "PV$hex"
    }

    fun generatePublicKey(environment: String): String {
        val prefix = if (environment == "TEST") "pv_test_" else "pv_live_"
        return prefix + randomToken(20)
    }

    fun generateSecretKey(environment: String): String {
        val prefix = if (environment == "TEST") "pv_tsec_" else "pv_sec_"
        return prefix + randomToken(28)
    }

    fun generateWebhookSecret(): String = "whsec_" + randomToken(28)

    fun generateDeviceToken(): String = "pvt_" + randomToken(22)

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val bytes = digest.digest(input.toByteArray(Charsets.UTF_8))
        return bytes.joinToString("") { "%02x".format(it) }
    }

    fun maskKey(raw: String): String {
        if (raw.length <= 14) return raw.take(4) + "••••"
        return "${raw.take(10)}••••${raw.takeLast(4)}"
    }

    /** Produces Stripe-style replay-protected HMAC-SHA256 webhook signature header. */
    fun signWebhookPayload(payload: String, secret: String, timestampEpochSec: Long): String {
        val signedContent = "$timestampEpochSec.$payload"
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256"))
        val digest = mac.doFinal(signedContent.toByteArray(Charsets.UTF_8))
        val hex = digest.joinToString("") { "%02x".format(it) }
        return "t=$timestampEpochSec,v1=$hex"
    }

    private fun randomToken(numBytes: Int): String {
        val bytes = ByteArray(numBytes)
        secureRandom.nextBytes(bytes)
        return Base64.encodeToString(
            bytes,
            Base64.URL_SAFE or Base64.NO_WRAP or Base64.NO_PADDING
        )
    }
}
