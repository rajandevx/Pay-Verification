package com.example.engine

import java.util.Locale

data class ParsedPaymentSignal(
    val accepted: Boolean,
    val rejectReason: String = "",
    val txType: String = "UNKNOWN", // CREDIT | DEBIT | UNKNOWN
    val amountInr: Double = 0.0,
    val utrReference: String = "",
    val accountLastFour: String = "",
    val senderInfo: String = "",
    val bankOrApp: String = "",
    val fingerprint: String = "",
    val maskedSnippet: String = "",
)

/**
 * Strict, privacy-preserving UPI & bank credit parser.
 * Rejects OTPs, promotional messages, personal chats, and debit alerts.
 * Treats SMS/notification text strictly as a supplementary verification signal —
 * never trusts the word "SUCCESS" alone without amount & reference checks.
 */
object PaymentMessageParser {
    private val OTP_PATTERN = Regex(
        """\b(otp|one[\s-]?time[\s-]?password|verification\s+code|login\s+code|mpin|cvv|passcode|do\s+not\s+share)\b""",
        RegexOption.IGNORE_CASE
    )
    private val PROMO_PATTERN = Regex(
        """\b(cashback\s+offer|discount|coupon|win\s+up\s+to|loan\s+approved|credit\s+card\s+offer|apply\s+now|pre-approved)\b""",
        RegexOption.IGNORE_CASE
    )
    private val CREDIT_PATTERN = Regex(
        """\b(credited|received|deposited|paid\s+you|sent\s+you|payment\s+received|got\s+paid|cr\.?\s+by)\b""",
        RegexOption.IGNORE_CASE
    )
    private val DEBIT_PATTERN = Regex(
        """\b(debited|withdrawn|spent|paid\s+to|sent\s+to|purchase\s+of|dr\.?\s+by)\b""",
        RegexOption.IGNORE_CASE
    )
    private val AMOUNT_PATTERN = Regex(
        """(?:INR|Rs\.?|₹)\s*([0-9]{1,3}(?:,[0-9]{2,3})*(?:\.[0-9]{1,2})?|[0-9]+(?:\.[0-9]{1,2})?)""",
        RegexOption.IGNORE_CASE
    )
    private val UTR_PATTERN = Regex(
        """(?:UTR|RRN|UPI\s*(?:Ref|ref\s*no|Txn\s*ID)|Ref\.?\s*(?:No|ID|#)?|Txn\s*ID)[:\s#\-]*([A-Za-z0-9]{8,22})""",
        RegexOption.IGNORE_CASE
    )
    private val STANDALONE_RRN_PATTERN = Regex("""\b(\d{12})\b""")
    private val ACCOUNT_PATTERN = Regex(
        """(?:A/?c|Acct|Account|Card)\s*(?:no\.?|ending|with)?\s*[Xx*•]{0,8}(\d{4})\b""",
        RegexOption.IGNORE_CASE
    )
    private val VPA_PATTERN = Regex("""\b([a-zA-Z0-9.\-_]{2,}@[a-zA-Z]{2,})\b""")

    private val KNOWN_BANKS = listOf(
        "HDFC" to "HDFC Bank",
        "ICICI" to "ICICI Bank",
        "SBI" to "State Bank of India",
        "AXIS" to "Axis Bank",
        "KOTAK" to "Kotak Bank",
        "IDFC" to "IDFC First",
        "YES" to "Yes Bank",
        "BOB" to "Bank of Baroda",
        "PNB" to "Punjab National Bank",
        "INDUSIND" to "IndusInd Bank",
        "GPAY" to "Google Pay",
        "GOOGLE PAY" to "Google Pay",
        "PHONEPE" to "PhonePe",
        "PAYTM" to "Paytm",
        "BHIM" to "BHIM UPI",
        "AMAZON PAY" to "Amazon Pay",
    )

    fun parse(
        rawMessage: String,
        senderHeader: String = "",
        configuredLastFour: String = "",
    ): ParsedPaymentSignal {
        val text = rawMessage.trim()
        if (text.length < 10) {
            return ParsedPaymentSignal(false, "Message too short to evaluate")
        }
        // Strictly ignore OTPs & sensitive credentials
        if (OTP_PATTERN.containsMatchIn(text)) {
            return ParsedPaymentSignal(false, "Ignored: contains OTP or sensitive verification keywords")
        }
        // Ignore promotional noise
        if (PROMO_PATTERN.containsMatchIn(text) && !CREDIT_PATTERN.containsMatchIn(text)) {
            return ParsedPaymentSignal(false, "Ignored: promotional notification")
        }

        val hasCredit = CREDIT_PATTERN.containsMatchIn(text)
        val hasDebit = DEBIT_PATTERN.containsMatchIn(text)

        if (hasDebit && !hasCredit) {
            val debitAmount = extractAmount(text) ?: 0.0
            return ParsedPaymentSignal(
                accepted = false,
                rejectReason = "Ignored: outgoing debit alert (not an incoming payment)",
                txType = "DEBIT",
                amountInr = debitAmount,
                bankOrApp = detectBankOrApp(senderHeader, text),
            )
        }
        if (!hasCredit) {
            return ParsedPaymentSignal(false, "Ignored: no verified credit indicator found")
        }

        val amount = extractAmount(text)
        if (amount == null || amount <= 0.0) {
            return ParsedPaymentSignal(false, "Ignored: unable to extract valid INR amount")
        }

        val utr = extractUtr(text)
        val accountLastFour = ACCOUNT_PATTERN.find(text)?.groupValues?.get(1).orEmpty()
        if (configuredLastFour.length == 4 && accountLastFour.isNotEmpty() && accountLastFour != configuredLastFour) {
            return ParsedPaymentSignal(
                accepted = false,
                rejectReason = "Account suffix mismatch (message ••$accountLastFour vs configured ••$configuredLastFour)",
                txType = "CREDIT",
                amountInr = amount,
                utrReference = utr,
                accountLastFour = accountLastFour,
            )
        }

        val vpa = VPA_PATTERN.find(text)?.groupValues?.get(1).orEmpty()
        val bankOrApp = detectBankOrApp(senderHeader, text)
        val normalizedKey = listOf(
            "CREDIT",
            String.format(Locale.US, "%.2f", amount),
            utr.ifBlank { text.take(48).lowercase(Locale.US) },
            accountLastFour,
            bankOrApp
        ).joinToString("|")
        val fingerprint = CryptoEngine.sha256Hex(normalizedKey)

        // Mask long digit runs to protect PII/account numbers in audit logs
        val maskedSnippet = text
            .replace(Regex("""\d{6,}""")) { match ->
                val v = match.value
                if (v == utr) v else "••••" + v.takeLast(4)
            }
            .take(220)

        return ParsedPaymentSignal(
            accepted = true,
            txType = "CREDIT",
            amountInr = amount,
            utrReference = utr,
            accountLastFour = accountLastFour,
            senderInfo = vpa.ifBlank { senderHeader.take(64) },
            bankOrApp = bankOrApp,
            fingerprint = fingerprint,
            maskedSnippet = maskedSnippet,
        )
    }

    private fun extractAmount(text: String): Double? {
        val raw = AMOUNT_PATTERN.find(text)?.groupValues?.get(1) ?: return null
        return raw.replace(",", "").toDoubleOrNull()
    }

    private fun extractUtr(text: String): String {
        UTR_PATTERN.find(text)?.groupValues?.get(1)?.let { return it }
        return STANDALONE_RRN_PATTERN.find(text)?.groupValues?.get(1).orEmpty()
    }

    private fun detectBankOrApp(sender: String, body: String): String {
        val combined = "$sender $body".uppercase(Locale.US)
        return KNOWN_BANKS.firstOrNull { (key, _) -> combined.contains(key) }?.second ?: "UPI / Bank"
    }
}
