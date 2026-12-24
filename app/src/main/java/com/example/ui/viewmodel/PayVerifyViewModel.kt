package com.example.ui.viewmodel

import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.ApiCredential
import com.example.data.AuditLog
import com.example.data.CredentialStatus
import com.example.data.GeneratedSecrets
import com.example.data.IntegrationStatus
import com.example.data.MerchantProfile
import com.example.data.OrderStatus
import com.example.data.PayVerifyRepository
import com.example.data.PaymentOrder
import com.example.data.PaymentTransaction
import com.example.data.RegisteredDevice
import com.example.data.UiState
import com.example.data.VerificationSource
import com.example.data.WebhookEvent
import com.example.engine.CryptoEngine
import com.example.engine.ParsedPaymentSignal
import com.example.engine.PaymentAlertBus
import com.example.engine.PaymentMessageParser
import com.example.engine.QrCodeEngine
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.coroutines.cancellation.CancellationException

data class ParserPreviewState(
    val inputText: String = "",
    val senderHeader: String = "",
    val result: ParsedPaymentSignal? = null,
    val duplicateDetected: Boolean = false,
    val matchedOrderRef: String? = null,
    val recordedMessage: String? = null,
)

class PayVerifyViewModel(
    private val repository: PayVerifyRepository,
    val currentUserId: String,
    private val userEmail: String?,
    private val userDisplayName: String?,
) : ViewModel() {

    val profileState: StateFlow<UiState<MerchantProfile?>> =
        repository.observeProfile(currentUserId).toUiState("profile")

    val credentialsState: StateFlow<UiState<List<ApiCredential>>> =
        repository.observeCredentials(currentUserId).toUiState("credentials")

    val ordersState: StateFlow<UiState<List<PaymentOrder>>> =
        repository.observeOrders(currentUserId).toUiState("orders")

    val transactionsState: StateFlow<UiState<List<PaymentTransaction>>> =
        repository.observeTransactions(currentUserId).toUiState("transactions")

    val devicesState: StateFlow<UiState<List<RegisteredDevice>>> =
        repository.observeDevices(currentUserId).toUiState("devices")

    val webhooksState: StateFlow<UiState<List<WebhookEvent>>> =
        repository.observeWebhooks(currentUserId).toUiState("webhooks")

    val auditLogsState: StateFlow<UiState<List<AuditLog>>> =
        repository.observeAuditLogs(currentUserId).toUiState("audit logs")

    /** One-time revealed secrets held strictly in memory until user dismisses dialog. */
    private val _revealedSecrets = MutableStateFlow<GeneratedSecrets?>(null)
    val revealedSecrets: StateFlow<GeneratedSecrets?> = _revealedSecrets.asStateFlow()

    private val _statusMessage = MutableStateFlow<String?>(null)
    val statusMessage: StateFlow<String?> = _statusMessage.asStateFlow()

    private val _isBusy = MutableStateFlow(false)
    val isBusy: StateFlow<Boolean> = _isBusy.asStateFlow()

    private val _parserPreview = MutableStateFlow(ParserPreviewState())
    val parserPreview: StateFlow<ParserPreviewState> = _parserPreview.asStateFlow()

    private val _showSetupWizard = MutableStateFlow(false)
    val showSetupWizard: StateFlow<Boolean> = _showSetupWizard.asStateFlow()

    init {
        viewModelScope.launch {
            repository.ensureMerchantProfile(currentUserId, userEmail, userDisplayName)
                .onFailure { _statusMessage.value = "Could not initialize merchant account: ${it.localizedMessage}" }
        }
        // Listen to live Android NotificationListenerService / SMS alerts while signed in
        viewModelScope.launch {
            PaymentAlertBus.events.collect { event ->
                val profile = (profileState.value as? UiState.Success)?.data ?: return@collect
                val parsed = PaymentMessageParser.parse(
                    rawMessage = event.rawMessage,
                    senderHeader = event.senderHeader,
                    configuredLastFour = profile.accountLastFour,
                )
                if (parsed.accepted) {
                    val source = if (event.source == "SMS_SUPPLEMENTARY") {
                        VerificationSource.SMS_SUPPLEMENTARY
                    } else {
                        VerificationSource.NOTIFICATION_LISTENER
                    }
                    ingestSignal(parsed, source)
                }
            }
        }
    }

    fun openSetupWizard(open: Boolean) {
        _showSetupWizard.value = open
    }

    fun dismissStatusMessage() {
        _statusMessage.value = null
    }

    fun showToast(message: String) {
        _statusMessage.value = message
    }

    fun dismissRevealedSecrets() {
        _revealedSecrets.value = null
    }

    fun completeMerchantSetup(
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
    ) {
        val currentProfile = (profileState.value as? UiState.Success)?.data
        val merchantId = currentProfile?.merchantId ?: CryptoEngine.generateMerchantId()
        viewModelScope.launch {
            _isBusy.value = true
            val result = repository.saveMerchantSetup(
                uid = currentUserId,
                businessName = businessName,
                displayName = displayName,
                websiteUrl = websiteUrl,
                businessEmail = businessEmail,
                contactNumber = contactNumber,
                upiId = upiId,
                upiDisplayName = upiDisplayName,
                bankName = bankName,
                accountLastFour = accountLastFour,
                webhookUrl = webhookUrl,
                markCompleted = true,
                integrationStatus = if (smsGranted || notificationGranted) {
                    IntegrationStatus.DEVICE_LINKED
                } else {
                    IntegrationStatus.NOT_CONNECTED
                },
            )
            if (result.isSuccess) {
                repository.registerCurrentDevice(
                    uid = currentUserId,
                    deviceName = "${businessName.ifBlank { "Merchant" }} Android",
                    smsGranted = smsGranted,
                    notificationGranted = notificationGranted,
                )
                val existingCreds = (credentialsState.value as? UiState.Success)?.data.orEmpty()
                if (autoGenerateKeys && existingCreds.none { it.status == CredentialStatus.ACTIVE.name }) {
                    generateApiKeyPair(merchantId, "Primary Live Key", "LIVE")
                }
                _showSetupWizard.value = false
                _statusMessage.value = "Merchant setup complete! Your workspace is ready."
            } else {
                _statusMessage.value = result.exceptionOrNull()?.localizedMessage ?: "Failed to save setup"
            }
            _isBusy.value = false
        }
    }

    fun updateSettingsProfile(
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
    ) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.saveMerchantSetup(
                uid = currentUserId,
                businessName = businessName,
                displayName = displayName,
                websiteUrl = websiteUrl,
                businessEmail = businessEmail,
                contactNumber = contactNumber,
                upiId = upiId,
                upiDisplayName = upiDisplayName,
                bankName = bankName,
                accountLastFour = accountLastFour,
                webhookUrl = webhookUrl,
                markCompleted = true,
            ).onSuccess {
                _statusMessage.value = "Merchant settings updated"
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Failed to update settings"
            }
            _isBusy.value = false
        }
    }

    fun saveWebhookUrl(url: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.updateWebhookUrl(currentUserId, url)
                .onSuccess { _statusMessage.value = "Webhook URL saved" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Invalid webhook URL" }
            _isBusy.value = false
        }
    }

    fun generateApiKeyPair(merchantId: String, label: String, environment: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.generateApiCredentials(currentUserId, merchantId, label, environment)
                .onSuccess { secrets ->
                    _revealedSecrets.value = secrets
                    _statusMessage.value = "Generated new $environment credential pair"
                }
                .onFailure {
                    _statusMessage.value = it.localizedMessage ?: "Failed to generate API keys"
                }
            _isBusy.value = false
        }
    }

    fun revokeCredential(credId: String) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.revokeCredential(currentUserId, credId)
                .onSuccess { _statusMessage.value = "Credential revoked" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Failed to revoke credential" }
            _isBusy.value = false
        }
    }

    fun createDynamicQrOrder(
        amountInr: Double,
        customerNote: String,
        onCreated: (orderRef: String, upiUri: String) -> Unit,
    ) {
        val profile = (profileState.value as? UiState.Success)?.data
        val vpa = profile?.upiId.orEmpty().trim()
        val display = profile?.upiDisplayName?.ifBlank { profile.businessName }.orEmpty().ifBlank { "Merchant" }
        if (!QrCodeEngine.isValidUpiId(vpa)) {
            _statusMessage.value = "Configure a valid UPI ID (e.g., merchant@okaxis) first."
            return
        }
        val orderRef = CryptoEngine.generateOrderRef()
        val upiUri = QrCodeEngine.buildUpiUri(vpa, display, amountInr, orderRef, customerNote)
        viewModelScope.launch {
            _isBusy.value = true
            repository.createOrder(currentUserId, orderRef, amountInr, customerNote, upiUri)
                .onSuccess {
                    onCreated(orderRef, upiUri)
                    _statusMessage.value = "Dynamic QR created for $orderRef"
                }
                .onFailure {
                    _statusMessage.value = it.localizedMessage ?: "Failed to create QR order"
                }
            _isBusy.value = false
        }
    }

    fun updateOrderStatus(order: PaymentOrder, newStatus: OrderStatus, source: VerificationSource, utr: String = "") {
        viewModelScope.launch {
            repository.updateOrderStatus(
                uid = currentUserId,
                orderDocId = order.id,
                orderRef = order.orderRef,
                status = newStatus,
                source = source,
                utrReference = utr.ifBlank { if (newStatus == OrderStatus.SUCCESS) "GW${System.currentTimeMillis().toString().takeLast(10)}" else "" },
            ).onSuccess {
                _statusMessage.value = "${order.orderRef} marked ${newStatus.label}"
            }.onFailure {
                _statusMessage.value = it.localizedMessage ?: "Could not update order"
            }
        }
    }

    fun confirmTransaction(tx: PaymentTransaction) {
        val orders = (ordersState.value as? UiState.Success)?.data.orEmpty()
        val match = orders.firstOrNull { tx.orderRef.isNotBlank() && it.orderRef == tx.orderRef }
            ?: orders.firstOrNull { it.status == OrderStatus.UNDER_REVIEW.name && kotlin.math.abs(it.amountInr - tx.amountInr) < 0.01 }
        viewModelScope.launch {
            repository.confirmTransactionAndOrder(currentUserId, tx, match)
                .onSuccess { _statusMessage.value = "Transaction verified & order marked PAID" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Verification update failed" }
        }
    }

    fun testWebhook(targetUrl: String) {
        val profile = (profileState.value as? UiState.Success)?.data
        val merchantId = profile?.merchantId.orEmpty().ifBlank { "PV-MER-UNKNOWN" }
        viewModelScope.launch {
            _isBusy.value = true
            repository.sendTestWebhook(currentUserId, merchantId, targetUrl)
                .onSuccess { ev ->
                    _statusMessage.value = "Webhook ${ev.deliveryStatus}: HTTP ${ev.httpStatusCode}"
                }
                .onFailure {
                    _statusMessage.value = it.localizedMessage ?: "Webhook test failed"
                }
            _isBusy.value = false
        }
    }

    fun registerDevice(name: String, smsGranted: Boolean, notificationGranted: Boolean) {
        viewModelScope.launch {
            _isBusy.value = true
            repository.registerCurrentDevice(currentUserId, name, smsGranted, notificationGranted)
                .onSuccess { _statusMessage.value = "Android device linked to PayVerify" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Device registration failed" }
            _isBusy.value = false
        }
    }

    fun syncDevice(deviceId: String, smsGranted: Boolean, notificationGranted: Boolean) {
        viewModelScope.launch {
            repository.syncDevicePermissions(currentUserId, deviceId, smsGranted, notificationGranted)
                .onSuccess { _statusMessage.value = "Device permission status synced" }
        }
    }

    fun revokeDevice(deviceId: String) {
        viewModelScope.launch {
            repository.revokeDevice(currentUserId, deviceId)
                .onSuccess { _statusMessage.value = "Device access revoked" }
                .onFailure { _statusMessage.value = it.localizedMessage ?: "Could not revoke device" }
        }
    }

    fun testAndIngestMessage(
        rawMessage: String,
        senderHeader: String,
        recordIfAccepted: Boolean,
    ) {
        val profile = (profileState.value as? UiState.Success)?.data
        val parsed = PaymentMessageParser.parse(
            rawMessage = rawMessage,
            senderHeader = senderHeader,
            configuredLastFour = profile?.accountLastFour.orEmpty(),
        )
        val txs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
        val orders = (ordersState.value as? UiState.Success)?.data.orEmpty()
        val isDuplicate = parsed.accepted && txs.any { it.messageFingerprint == parsed.fingerprint }
        val match = if (parsed.accepted) {
            orders.firstOrNull {
                it.status == OrderStatus.PENDING.name &&
                    kotlin.math.abs(it.amountInr - parsed.amountInr) < 0.01
            }
        } else null

        _parserPreview.value = ParserPreviewState(
            inputText = rawMessage,
            senderHeader = senderHeader,
            result = parsed,
            duplicateDetected = isDuplicate,
            matchedOrderRef = match?.orderRef,
            recordedMessage = null,
        )

        if (recordIfAccepted && parsed.accepted && !isDuplicate) {
            viewModelScope.launch {
                repository.recordObservedSignal(
                    uid = currentUserId,
                    signal = parsed,
                    source = VerificationSource.SMS_SUPPLEMENTARY,
                    matchedOrder = match,
                ).onSuccess {
                    _parserPreview.value = _parserPreview.value.copy(
                        recordedMessage = if (match != null) {
                            "Recorded as Under Review & linked to order ${match.orderRef}"
                        } else {
                            "Recorded as supplementary alert (no matching pending order)"
                        }
                    )
                    _statusMessage.value = "Payment alert logged for review"
                }.onFailure {
                    _statusMessage.value = it.localizedMessage ?: "Could not log alert"
                }
            }
        }
    }

    private fun ingestSignal(parsed: ParsedPaymentSignal, source: VerificationSource) {
        val txs = (transactionsState.value as? UiState.Success)?.data.orEmpty()
        if (txs.any { it.messageFingerprint == parsed.fingerprint }) return
        val orders = (ordersState.value as? UiState.Success)?.data.orEmpty()
        val match = orders.firstOrNull {
            it.status == OrderStatus.PENDING.name &&
                kotlin.math.abs(it.amountInr - parsed.amountInr) < 0.01
        }
        viewModelScope.launch {
            repository.recordObservedSignal(currentUserId, parsed, source, match)
        }
    }

    private fun <T> Flow<T>.toUiState(label: String): StateFlow<UiState<T>> =
        map<T, UiState<T>> { UiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                Log.w(TAG, "Error observing $label", rootError)
                emit(UiState.Error(rootError.message ?: "Failed to load $label"))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = UiState.Loading,
            )

    private companion object {
        const val TAG = "PayVerifyVM"
    }
}
