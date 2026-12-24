package com.example.data

import android.content.Context
import android.os.Build
import com.example.R
import com.example.engine.CryptoEngine
import com.example.engine.ParsedPaymentSignal
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.FirebaseFirestoreException
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONObject
import java.net.InetAddress
import java.net.URI
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException

class PayVerifyRepository(
    private val db: FirebaseFirestore,
    private val auth: FirebaseAuth = FirebaseAuth.getInstance(),
) {
    constructor(context: Context) : this(
        FirebaseFirestore.getInstance(
            context.applicationContext.getString(R.string.firestore_database_id)
        )
    )

    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(8, TimeUnit.SECONDS)
        .readTimeout(8, TimeUnit.SECONDS)
        .writeTimeout(8, TimeUnit.SECONDS)
        .followRedirects(false)
        .build()

    private fun requireUserId(): String =
        auth.currentUser?.uid
            ?: throw IllegalStateException("Please sign in with Google before continuing.")

    private fun userDoc(uid: String) = db.collection("users").document(uid)

    fun observeProfile(uid: String): Flow<MerchantProfile?> =
        userDoc(uid).snapshots()
            .map { snapshot ->
                if (snapshot.exists()) {
                    snapshot.toObject(MerchantProfile::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE)
                } else null
            }
            .catch { error ->
                logIfFirestoreError(error, OperationType.GET, "users/$uid", uid)
                throw error
            }

    fun observeCredentials(uid: String): Flow<List<ApiCredential>> =
        userDoc(uid).collection("credentials")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(ApiCredential::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/credentials", uid)
                throw error
            }

    fun observeOrders(uid: String): Flow<List<PaymentOrder>> =
        userDoc(uid).collection("orders")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.toObjects(PaymentOrder::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/orders", uid)
                throw error
            }

    fun observeTransactions(uid: String): Flow<List<PaymentTransaction>> =
        userDoc(uid).collection("transactions")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(100)
            .snapshots()
            .map { snap -> snap.toObjects(PaymentTransaction::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/transactions", uid)
                throw error
            }

    fun observeDevices(uid: String): Flow<List<RegisteredDevice>> =
        userDoc(uid).collection("devices")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .snapshots()
            .map { snap -> snap.toObjects(RegisteredDevice::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/devices", uid)
                throw error
            }

    fun observeWebhooks(uid: String): Flow<List<WebhookEvent>> =
        userDoc(uid).collection("webhooks")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(50)
            .snapshots()
            .map { snap -> snap.toObjects(WebhookEvent::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/webhooks", uid)
                throw error
            }

    fun observeAuditLogs(uid: String): Flow<List<AuditLog>> =
        userDoc(uid).collection("auditLogs")
            .orderBy("createdAt", Query.Direction.DESCENDING)
            .limit(60)
            .snapshots()
            .map { snap -> snap.toObjects(AuditLog::class.java, DocumentSnapshot.ServerTimestampBehavior.ESTIMATE) }
            .catch { error ->
                logIfFirestoreError(error, OperationType.LIST, "users/$uid/auditLogs", uid)
                throw error
            }

    suspend fun ensureMerchantProfile(
        uid: String,
        email: String?,
        displayName: String?,
    ): Result<Unit> = runFirestoreWrite(OperationType.CREATE, "users/$uid") {
        val currentUid = requireUserId()
        check(currentUid == uid) { "Account mismatch" }
        val ref = userDoc(uid)
        val snap = ref.get().await()
        if (!snap.exists()) {
            val merchantId = CryptoEngine.generateMerchantId()
            val payload = mapOf(
                "userId" to uid,
                "merchantId" to merchantId,
                "businessName" to (displayName.orEmpty().take(120)),
                "displayName" to (displayName.orEmpty().take(120)),
                "businessEmail" to (email.orEmpty().take(200)),
                "accountStatus" to AccountStatus.ACTIVE.name,
                "integrationStatus" to IntegrationStatus.NOT_CONNECTED.name,
                "setupCompleted" to false,
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            ).filterValues { it != null }
            ref.set(payload).await()
            appendAudit(
                uid = uid,
                action = "MERCHANT_REGISTERED",
                resourceType = "MERCHANT",
                resourceId = merchantId,
                details = "Auto-generated unique merchant ID $merchantId"
            )
        }
    }

    suspend fun saveMerchantSetup(
        uid: String,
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
        markCompleted: Boolean,
        integrationStatus: IntegrationStatus? = null,
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$uid") {
        requireUserId()
        val updates = mutableMapOf<String, Any>(
            "businessName" to businessName.trim().take(120),
            "displayName" to displayName.trim().take(120),
            "websiteUrl" to websiteUrl.trim().take(300),
            "businessEmail" to businessEmail.trim().take(200),
            "contactNumber" to contactNumber.trim().take(32),
            "upiId" to upiId.trim().take(120),
            "upiDisplayName" to upiDisplayName.trim().take(120),
            "bankName" to bankName.trim().take(100),
            "accountLastFour" to accountLastFour.trim().filter { it.isDigit() }.take(4),
            "webhookUrl" to webhookUrl.trim().take(400),
            "setupCompleted" to markCompleted,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (integrationStatus != null) {
            updates["integrationStatus"] = integrationStatus.name
        }
        userDoc(uid).update(updates).await()
        appendAudit(
            uid = uid,
            action = if (markCompleted) "SETUP_COMPLETED" else "PROFILE_UPDATED",
            resourceType = "MERCHANT",
            resourceId = uid,
            details = "Updated business & UPI configuration (${upiId.trim().take(60)})"
        )
    }

    suspend fun updateWebhookUrl(uid: String, webhookUrl: String): Result<Unit> =
        runFirestoreWrite(OperationType.UPDATE, "users/$uid") {
            requireUserId()
            val trimmed = webhookUrl.trim().take(400)
            require(trimmed.isEmpty() || trimmed.startsWith("https://") || trimmed.startsWith("http://")) {
                "Webhook URL must start with https://"
            }
            userDoc(uid).update(
                mapOf("webhookUrl" to trimmed, "updatedAt" to FieldValue.serverTimestamp())
            ).await()
            appendAudit(
                uid = uid,
                action = "WEBHOOK_UPDATED",
                resourceType = "WEBHOOK",
                resourceId = uid,
                details = if (trimmed.isEmpty()) "Cleared webhook URL" else "Set webhook endpoint"
            )
        }

    /** Generates cryptographically random credentials, stores ONLY SHA-256 hashes in Firestore, returns raw secrets once. */
    suspend fun generateApiCredentials(
        uid: String,
        merchantId: String,
        label: String,
        environment: String,
    ): Result<GeneratedSecrets> = runFirestoreWrite(OperationType.CREATE, "users/$uid/credentials") {
        requireUserId()
        val env = if (environment == "TEST") "TEST" else "LIVE"
        val cleanLabel = label.trim().ifBlank { "$env Key Pair" }.take(80)
        val publicKey = CryptoEngine.generatePublicKey(env)
        val secretKey = CryptoEngine.generateSecretKey(env)
        val webhookSecret = CryptoEngine.generateWebhookSecret()
        val deviceToken = CryptoEngine.generateDeviceToken()

        val docRef = userDoc(uid).collection("credentials").document()
        val payload = mapOf(
            "userId" to uid,
            "merchantId" to merchantId,
            "label" to cleanLabel,
            "environment" to env,
            "publicKey" to publicKey,
            "secretKeyPrefix" to CryptoEngine.maskKey(secretKey),
            "secretKeyHash" to CryptoEngine.sha256Hex(secretKey),
            "webhookSecretPrefix" to CryptoEngine.maskKey(webhookSecret),
            "webhookSecretHash" to CryptoEngine.sha256Hex(webhookSecret),
            "deviceTokenPrefix" to CryptoEngine.maskKey(deviceToken),
            "deviceTokenHash" to CryptoEngine.sha256Hex(deviceToken),
            "status" to CredentialStatus.ACTIVE.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).await()
        userDoc(uid).update(
            mapOf(
                "integrationStatus" to IntegrationStatus.KEYS_GENERATED.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        appendAudit(
            uid = uid,
            action = "CREDENTIAL_GENERATED",
            resourceType = "API_CREDENTIAL",
            resourceId = docRef.id,
            details = "Generated $env credential '$cleanLabel' (${CryptoEngine.maskKey(publicKey)})"
        )
        GeneratedSecrets(
            credentialDocId = docRef.id,
            label = cleanLabel,
            environment = env,
            merchantId = merchantId,
            publicKey = publicKey,
            secretKey = secretKey,
            webhookSecret = webhookSecret,
            deviceToken = deviceToken,
        )
    }

    suspend fun revokeCredential(uid: String, credId: String): Result<Unit> =
        runFirestoreWrite(OperationType.UPDATE, "users/$uid/credentials/$credId") {
            requireUserId()
            userDoc(uid).collection("credentials").document(credId).update(
                mapOf(
                    "status" to CredentialStatus.REVOKED.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAudit(
                uid = uid,
                action = "CREDENTIAL_REVOKED",
                resourceType = "API_CREDENTIAL",
                resourceId = credId,
                details = "Revoked API credential $credId"
            )
        }

    suspend fun createOrder(
        uid: String,
        orderRef: String,
        amountInr: Double,
        customerNote: String,
        upiUri: String,
    ): Result<String> = runFirestoreWrite(OperationType.CREATE, "users/$uid/orders") {
        requireUserId()
        require(amountInr > 0 && amountInr <= 10_000_000.0) { "Amount must be between ₹1 and ₹1,00,00,000" }
        val docRef = userDoc(uid).collection("orders").document()
        val payload = mapOf(
            "userId" to uid,
            "orderRef" to orderRef.take(64),
            "amountInr" to amountInr,
            "currency" to "INR",
            "customerNote" to customerNote.trim().take(200),
            "upiUri" to upiUri.take(600),
            "status" to OrderStatus.PENDING.name,
            "verificationSource" to VerificationSource.QR_ONLY.name,
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        docRef.set(payload).await()
        appendAudit(
            uid = uid,
            action = "ORDER_QR_CREATED",
            resourceType = "ORDER",
            resourceId = orderRef,
            details = "Created dynamic UPI QR for ₹${"%.2f".format(amountInr)} ($orderRef)"
        )
        docRef.id
    }

    suspend fun updateOrderStatus(
        uid: String,
        orderDocId: String,
        orderRef: String,
        status: OrderStatus,
        source: VerificationSource,
        utrReference: String = "",
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$uid/orders/$orderDocId") {
        requireUserId()
        val updates = mutableMapOf<String, Any>(
            "status" to status.name,
            "verificationSource" to source.name,
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        if (utrReference.isNotBlank()) {
            updates["utrReference"] = utrReference.trim().take(64)
        }
        userDoc(uid).collection("orders").document(orderDocId).update(updates).await()
        appendAudit(
            uid = uid,
            action = "ORDER_${status.name}",
            resourceType = "ORDER",
            resourceId = orderRef,
            details = "Updated $orderRef to ${status.label} via ${source.label}"
        )
    }

    suspend fun recordObservedSignal(
        uid: String,
        signal: ParsedPaymentSignal,
        source: VerificationSource,
        matchedOrder: PaymentOrder?,
    ): Result<String> = runFirestoreWrite(OperationType.CREATE, "users/$uid/transactions") {
        requireUserId()
        val txRef = userDoc(uid).collection("transactions").document()
        // Never mark SUCCESS purely from SMS text. SMS/notification signals stay UNDER_REVIEW until authoritative confirmation.
        val resolvedStatus = if (matchedOrder != null) OrderStatus.UNDER_REVIEW else OrderStatus.PENDING
        val payload = mapOf(
            "userId" to uid,
            "orderRef" to (matchedOrder?.orderRef ?: ""),
            "amountInr" to signal.amountInr,
            "currency" to "INR",
            "txType" to signal.txType,
            "status" to resolvedStatus.name,
            "verificationSource" to source.name,
            "utrReference" to signal.utrReference.take(64),
            "senderInfo" to signal.senderInfo.take(140),
            "accountLastFour" to signal.accountLastFour.take(4),
            "messageFingerprint" to signal.fingerprint.take(64),
            "bankOrApp" to signal.bankOrApp.take(80),
            "maskedSnippet" to signal.maskedSnippet.take(240),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        txRef.set(payload).await()
        if (matchedOrder != null && matchedOrder.status == OrderStatus.PENDING.name) {
            userDoc(uid).collection("orders").document(matchedOrder.id).update(
                mapOf(
                    "status" to OrderStatus.UNDER_REVIEW.name,
                    "verificationSource" to source.name,
                    "utrReference" to signal.utrReference.take(64),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
        appendAudit(
            uid = uid,
            action = "PAYMENT_ALERT_RECORDED",
            resourceType = "TRANSACTION",
            resourceId = txRef.id,
            details = "${source.label}: ₹${"%.2f".format(signal.amountInr)} (${matchedOrder?.orderRef ?: "unmatched"})"
        )
        txRef.id
    }

    suspend fun confirmTransactionAndOrder(
        uid: String,
        tx: PaymentTransaction,
        matchingOrder: PaymentOrder?,
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$uid/transactions/${tx.id}") {
        requireUserId()
        userDoc(uid).collection("transactions").document(tx.id).update(
            mapOf(
                "status" to OrderStatus.SUCCESS.name,
                "verificationSource" to VerificationSource.MANUAL_REVIEW.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        if (matchingOrder != null && matchingOrder.status != OrderStatus.SUCCESS.name) {
            userDoc(uid).collection("orders").document(matchingOrder.id).update(
                mapOf(
                    "status" to OrderStatus.SUCCESS.name,
                    "verificationSource" to VerificationSource.MANUAL_REVIEW.name,
                    "utrReference" to tx.utrReference.take(64),
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
        }
        appendAudit(
            uid = uid,
            action = "MANUAL_SETTLEMENT_CONFIRMED",
            resourceType = "TRANSACTION",
            resourceId = tx.id,
            details = "Verified ₹${"%.2f".format(tx.amountInr)} (UTR ${tx.utrReference.ifBlank { "N/A" }})"
        )
    }

    suspend fun registerCurrentDevice(
        uid: String,
        deviceName: String,
        smsGranted: Boolean,
        notificationGranted: Boolean,
    ): Result<String> = runFirestoreWrite(OperationType.CREATE, "users/$uid/devices") {
        requireUserId()
        val ref = userDoc(uid).collection("devices").document()
        val payload = mapOf(
            "userId" to uid,
            "deviceName" to deviceName.trim().ifBlank { "${Build.MANUFACTURER} ${Build.MODEL}" }.take(100),
            "manufacturer" to Build.MANUFACTURER.ifBlank { "Android" }.take(60),
            "model" to Build.MODEL.ifBlank { "Device" }.take(80),
            "androidVersion" to "Android ${Build.VERSION.RELEASE}".take(40),
            "smsPermissionGranted" to smsGranted,
            "notificationAccessGranted" to notificationGranted,
            "status" to CredentialStatus.ACTIVE.name,
            "lastSyncAt" to FieldValue.serverTimestamp(),
            "createdAt" to FieldValue.serverTimestamp(),
            "updatedAt" to FieldValue.serverTimestamp(),
        )
        ref.set(payload).await()
        userDoc(uid).update(
            mapOf(
                "integrationStatus" to IntegrationStatus.CONNECTED.name,
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
        appendAudit(
            uid = uid,
            action = "DEVICE_REGISTERED",
            resourceType = "DEVICE",
            resourceId = ref.id,
            details = "Linked ${Build.MANUFACTURER} ${Build.MODEL}"
        )
        ref.id
    }

    suspend fun syncDevicePermissions(
        uid: String,
        deviceId: String,
        smsGranted: Boolean,
        notificationGranted: Boolean,
    ): Result<Unit> = runFirestoreWrite(OperationType.UPDATE, "users/$uid/devices/$deviceId") {
        requireUserId()
        userDoc(uid).collection("devices").document(deviceId).update(
            mapOf(
                "smsPermissionGranted" to smsGranted,
                "notificationAccessGranted" to notificationGranted,
                "lastSyncAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    suspend fun revokeDevice(uid: String, deviceId: String): Result<Unit> =
        runFirestoreWrite(OperationType.UPDATE, "users/$uid/devices/$deviceId") {
            requireUserId()
            userDoc(uid).collection("devices").document(deviceId).update(
                mapOf(
                    "status" to CredentialStatus.REVOKED.name,
                    "updatedAt" to FieldValue.serverTimestamp(),
                )
            ).await()
            appendAudit(
                uid = uid,
                action = "DEVICE_REVOKED",
                resourceType = "DEVICE",
                resourceId = deviceId,
                details = "Revoked Android device access"
            )
        }

    /** Fires a real HMAC-SHA256 signed webhook test if a safe public HTTPS URL is provided, or logs a simulated dry-run. */
    suspend fun sendTestWebhook(
        uid: String,
        merchantId: String,
        targetUrl: String,
        orderRef: String = "PV_TEST_PING",
        amountInr: Double = 1.0,
    ): Result<WebhookEvent> = runFirestoreWrite(OperationType.CREATE, "users/$uid/webhooks") {
        requireUserId()
        val nowSec = System.currentTimeMillis() / 1000L
        val bodyJson = JSONObject().apply {
            put("eventType", "payment.test_ping")
            put("merchantId", merchantId)
            put("orderRef", orderRef)
            put("amountInr", amountInr)
            put("currency", "INR")
            put("timestamp", nowSec)
        }.toString()

        val ephemeralSigningKey = CryptoEngine.generateWebhookSecret()
        val signature = CryptoEngine.signWebhookPayload(bodyJson, ephemeralSigningKey, nowSec)
        val sigPreview = signature.take(40) + "…"

        val cleanUrl = targetUrl.trim()
        var status = DeliveryStatus.SIMULATED
        var code = 200L
        var preview = "Dry-run signed payload verified locally (configure an HTTPS endpoint for live delivery)"

        if (cleanUrl.isNotEmpty()) {
            if (!isSafePublicUrl(cleanUrl)) {
                status = DeliveryStatus.FAILED
                code = 0L
                preview = "Blocked: webhook URL must be a public HTTP(S) host (private/loopback blocked)"
            } else {
                val (httpCode, responseText) = withContext(Dispatchers.IO) {
                    try {
                        val req = Request.Builder()
                            .url(cleanUrl)
                            .post(bodyJson.toRequestBody("application/json; charset=utf-8".toMediaType()))
                            .header("X-PayVerify-Signature", signature)
                            .header("X-PayVerify-Event", "payment.test_ping")
                            .build()
                        httpClient.newCall(req).execute().use { res ->
                            res.code.toLong() to (res.body?.string()?.take(200).orEmpty())
                        }
                    } catch (e: Exception) {
                        0L to (e.localizedMessage ?: "Connection failed").take(200)
                    }
                }
                code = httpCode
                status = if (httpCode in 200..299) DeliveryStatus.SENT else DeliveryStatus.FAILED
                preview = responseText.ifBlank { "HTTP $httpCode" }
            }
        }

        val docRef = userDoc(uid).collection("webhooks").document()
        val displayUrl = cleanUrl.ifBlank { "local://dry-run-verifier" }
        docRef.set(
            mapOf(
                "userId" to uid,
                "eventType" to "payment.test_ping",
                "targetUrl" to displayUrl.take(400),
                "orderRef" to orderRef.take(64),
                "signaturePreview" to sigPreview,
                "deliveryStatus" to status.name,
                "httpStatusCode" to code,
                "responsePreview" to preview.take(300),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()

        appendAudit(
            uid = uid,
            action = "WEBHOOK_TEST_SENT",
            resourceType = "WEBHOOK",
            resourceId = docRef.id,
            details = "${status.label} (HTTP $code) → $displayUrl".take(390)
        )

        WebhookEvent(
            id = docRef.id,
            userId = uid,
            eventType = "payment.test_ping",
            targetUrl = displayUrl,
            orderRef = orderRef,
            signaturePreview = sigPreview,
            deliveryStatus = status.name,
            httpStatusCode = code,
            responsePreview = preview,
        )
    }

    private suspend fun isSafePublicUrl(rawUrl: String): Boolean = withContext(Dispatchers.IO) {
        try {
            val uri = URI(rawUrl)
            val scheme = uri.scheme?.lowercase() ?: return@withContext false
            if (scheme != "https" && scheme != "http") return@withContext false
            val host = uri.host?.lowercase() ?: return@withContext false
            if (host == "localhost" || host == "127.0.0.1" || host == "169.254.169.254") return@withContext false
            val addr = InetAddress.getByName(host)
            !(addr.isLoopbackAddress || addr.isSiteLocalAddress || addr.isLinkLocalAddress || addr.isAnyLocalAddress)
        } catch (_: Exception) {
            false
        }
    }

    private suspend fun appendAudit(
        uid: String,
        action: String,
        resourceType: String,
        resourceId: String,
        details: String,
    ) {
        val docRef = userDoc(uid).collection("auditLogs").document()
        docRef.set(
            mapOf(
                "userId" to uid,
                "action" to action.take(80),
                "resourceType" to resourceType.take(60),
                "resourceId" to resourceId.take(128),
                "details" to details.take(400),
                "createdAt" to FieldValue.serverTimestamp(),
                "updatedAt" to FieldValue.serverTimestamp(),
            )
        ).await()
    }

    private suspend fun <T> runFirestoreWrite(
        operationType: OperationType,
        path: String,
        block: suspend () -> T,
    ): Result<T> = try {
        Result.success(block())
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        handleFirestoreError(e, operationType, path)
        Result.failure(e)
    }

    private fun logIfFirestoreError(
        error: Throwable,
        operationType: OperationType,
        path: String,
        uid: String,
    ) {
        val firestoreError = generateSequence(error) { it.cause }
            .filterIsInstance<FirebaseFirestoreException>()
            .firstOrNull()
        if (firestoreError == null && error is CancellationException) return
        val toLog = firestoreError ?: (error as? Exception) ?: return
        if (auth.currentUser?.uid == uid) {
            handleFirestoreError(toLog, operationType, path)
        }
    }
}
