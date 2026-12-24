package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Dashboard
import androidx.compose.material.icons.outlined.DeveloperMode
import androidx.compose.material.icons.outlined.QrCode2
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SettingsInputAntenna
import androidx.compose.material.icons.rounded.Dashboard
import androidx.compose.material.icons.rounded.DeveloperMode
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.ReceiptLong
import androidx.compose.material.icons.rounded.SettingsInputAntenna
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.MerchantProfile
import com.example.data.PayVerifyRepository
import com.example.data.UiState
import com.example.ui.auth.AuthScreen
import com.example.ui.auth.signOutUser
import com.example.ui.components.EmptyStateCard
import com.example.ui.components.PayVerifyLogoMark
import com.example.ui.onboarding.SetupWizardScreen
import com.example.ui.screens.ActivityScreen
import com.example.ui.screens.EngineSettingsScreen
import com.example.ui.screens.IntegrateScreen
import com.example.ui.screens.OverviewScreen
import com.example.ui.screens.QrScreen
import com.example.ui.theme.PayVerifyTheme
import com.example.ui.viewmodel.PayVerifyViewModel
import com.google.firebase.Firebase
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow

enum class PayVerifyTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val tag: String,
) {
    OVERVIEW(R.string.tab_overview, Icons.Rounded.Dashboard, Icons.Outlined.Dashboard, "nav_overview"),
    QR(R.string.tab_qr, Icons.Rounded.QrCode2, Icons.Outlined.QrCode2, "nav_qr"),
    ACTIVITY(R.string.tab_activity, Icons.Rounded.ReceiptLong, Icons.Outlined.ReceiptLong, "nav_activity"),
    INTEGRATE(R.string.tab_integrate, Icons.Rounded.DeveloperMode, Icons.Outlined.DeveloperMode, "nav_integrate"),
    ENGINE(R.string.tab_engine, Icons.Rounded.SettingsInputAntenna, Icons.Outlined.SettingsInputAntenna, "nav_engine"),
}

internal fun FirebaseAuth.authStateFlow(): Flow<FirebaseUser?> = callbackFlow {
    val listener = FirebaseAuth.AuthStateListener { auth -> trySend(auth.currentUser) }
    addAuthStateListener(listener)
    awaitClose { removeAuthStateListener(listener) }
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PayVerifyTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background,
                ) {
                    AppNavigation()
                }
            }
        }
    }
}

@Composable
fun AppNavigation(auth: FirebaseAuth = Firebase.auth) {
    val currentUser by auth.authStateFlow().collectAsStateWithLifecycle(initialValue = auth.currentUser)
    val user = currentUser

    if (user == null) {
        AuthScreen(onAuthSuccess = {})
    } else {
        key(user.uid) {
            PayVerifyAuthenticatedShell(
                currentUserId = user.uid,
                userEmail = user.email,
                userDisplayName = user.displayName,
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PayVerifyAuthenticatedShell(
    currentUserId: String,
    userEmail: String?,
    userDisplayName: String?,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val vm: PayVerifyViewModel = viewModel(
        key = currentUserId,
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val db = FirebaseFirestore.getInstance(databaseId)
                PayVerifyViewModel(
                    repository = PayVerifyRepository(db),
                    currentUserId = currentUserId,
                    userEmail = userEmail,
                    userDisplayName = userDisplayName,
                )
            }
        }
    )

    val profileState by vm.profileState.collectAsStateWithLifecycle()
    val credentialsState by vm.credentialsState.collectAsStateWithLifecycle()
    val ordersState by vm.ordersState.collectAsStateWithLifecycle()
    val transactionsState by vm.transactionsState.collectAsStateWithLifecycle()
    val devicesState by vm.devicesState.collectAsStateWithLifecycle()
    val webhooksState by vm.webhooksState.collectAsStateWithLifecycle()
    val auditLogsState by vm.auditLogsState.collectAsStateWithLifecycle()
    val revealedSecrets by vm.revealedSecrets.collectAsStateWithLifecycle()
    val statusMessage by vm.statusMessage.collectAsStateWithLifecycle()
    val isBusy by vm.isBusy.collectAsStateWithLifecycle()
    val parserPreview by vm.parserPreview.collectAsStateWithLifecycle()
    val showWizardExplicit by vm.showSetupWizard.collectAsStateWithLifecycle()

    val snackbarHostState = remember { SnackbarHostState() }
    LaunchedEffect(statusMessage) {
        val msg = statusMessage
        if (!msg.isNullOrBlank()) {
            snackbarHostState.showSnackbar(msg)
            vm.dismissStatusMessage()
        }
    }

    var currentTab by rememberSaveable { mutableStateOf(PayVerifyTab.OVERVIEW) }
    if (currentTab != PayVerifyTab.OVERVIEW && !showWizardExplicit) {
        BackHandler { currentTab = PayVerifyTab.OVERVIEW }
    }

    when (val pState = profileState) {
        is UiState.Loading -> {
            Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    PayVerifyLogoMark(size = 52.dp)
                    CircularProgressIndicator(modifier = Modifier.size(28.dp), strokeWidth = 3.dp)
                    Text("Loading merchant console…", style = MaterialTheme.typography.bodyMedium)
                }
            }
        }

        is UiState.Error -> {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                EmptyStateCard(
                    title = "Connection issue",
                    message = pState.message,
                )
            }
        }

        is UiState.Success -> {
            val profile = pState.data ?: MerchantProfile(userId = currentUserId)
            val shouldShowWizard = showWizardExplicit || (pState.data != null && !profile.setupCompleted)

            if (shouldShowWizard) {
                if (showWizardExplicit) {
                    BackHandler { vm.openSetupWizard(false) }
                }
                SetupWizardScreen(
                    profile = profile,
                    isBusy = isBusy,
                    canDismiss = profile.setupCompleted,
                    onDismiss = { vm.openSetupWizard(false) },
                    onComplete = { bName, dName, web, email, phone, upi, upiName, bank, last4, wh, sms, notif, genKeys ->
                        vm.completeMerchantSetup(
                            businessName = bName,
                            displayName = dName,
                            websiteUrl = web,
                            businessEmail = email,
                            contactNumber = phone,
                            upiId = upi,
                            upiDisplayName = upiName,
                            bankName = bank,
                            accountLastFour = last4,
                            webhookUrl = wh,
                            smsGranted = sms,
                            notificationGranted = notif,
                            autoGenerateKeys = genKeys,
                        )
                    },
                )
                return
            }

            val credentials = (credentialsState as? UiState.Success)?.data.orEmpty()
            val orders = (ordersState as? UiState.Success)?.data.orEmpty()
            val transactions = (transactionsState as? UiState.Success)?.data.orEmpty()
            val devices = (devicesState as? UiState.Success)?.data.orEmpty()
            val webhooks = (webhooksState as? UiState.Success)?.data.orEmpty()
            val auditLogs = (auditLogsState as? UiState.Success)?.data.orEmpty()

            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val useNavRail = maxWidth >= 600.dp

                val mainContent: @Composable (Modifier) -> Unit = { contentModifier ->
                    Box(
                        modifier = contentModifier.fillMaxSize(),
                        contentAlignment = Alignment.TopCenter,
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .widthIn(max = 840.dp)
                        ) {
                            when (currentTab) {
                                PayVerifyTab.OVERVIEW -> OverviewScreen(
                                    profile = profile,
                                    orders = orders,
                                    transactions = transactions,
                                    credentials = credentials,
                                    devices = devices,
                                    onNavigateToQr = { currentTab = PayVerifyTab.QR },
                                    onNavigateToIntegrate = { currentTab = PayVerifyTab.INTEGRATE },
                                    onNavigateToActivity = { currentTab = PayVerifyTab.ACTIVITY },
                                    onNavigateToEngine = { currentTab = PayVerifyTab.ENGINE },
                                    onOpenWizard = { vm.openSetupWizard(true) },
                                    onCopyFeedback = { vm.showToast(it) },
                                )

                                PayVerifyTab.QR -> QrScreen(
                                    profile = profile,
                                    orders = orders,
                                    isBusy = isBusy,
                                    onCreateOrder = { amount, note, onCreated ->
                                        vm.createDynamicQrOrder(amount, note, onCreated)
                                    },
                                    onUpdateOrderStatus = { order, status, source ->
                                        vm.updateOrderStatus(order, status, source)
                                    },
                                    onMessage = { vm.showToast(it) },
                                )

                                PayVerifyTab.ACTIVITY -> ActivityScreen(
                                    transactions = transactions,
                                    auditLogs = auditLogs,
                                    onConfirmTransaction = { tx -> vm.confirmTransaction(tx) },
                                )

                                PayVerifyTab.INTEGRATE -> IntegrateScreen(
                                    profile = profile,
                                    credentials = credentials,
                                    webhooks = webhooks,
                                    revealedSecrets = revealedSecrets,
                                    isBusy = isBusy,
                                    onGenerateKeys = { label, env ->
                                        vm.generateApiKeyPair(profile.merchantId, label, env)
                                    },
                                    onRevokeKey = { credId -> vm.revokeCredential(credId) },
                                    onDismissSecrets = { vm.dismissRevealedSecrets() },
                                    onSaveWebhookUrl = { vm.saveWebhookUrl(it) },
                                    onTestWebhook = { vm.testWebhook(it) },
                                    onMessage = { vm.showToast(it) },
                                )

                                PayVerifyTab.ENGINE -> EngineSettingsScreen(
                                    profile = profile,
                                    devices = devices,
                                    parserPreview = parserPreview,
                                    isBusy = isBusy,
                                    onRunParserTest = { body, sender, record ->
                                        vm.testAndIngestMessage(body, sender, record)
                                    },
                                    onRegisterDevice = { name, sms, notif ->
                                        vm.registerDevice(name, sms, notif)
                                    },
                                    onSyncDevice = { id, sms, notif ->
                                        vm.syncDevice(id, sms, notif)
                                    },
                                    onRevokeDevice = { id -> vm.revokeDevice(id) },
                                    onSaveSettings = { b, d, w, e, c, u, un, bank, last4, wh ->
                                        vm.updateSettingsProfile(b, d, w, e, c, u, un, bank, last4, wh)
                                    },
                                    onSignOut = {
                                        signOutUser(credentialManager, scope)
                                    },
                                )
                            }
                        }
                    }
                }

                Scaffold(
                    snackbarHost = { SnackbarHost(snackbarHostState) },
                    contentWindowInsets = WindowInsets(0, 0, 0, 0),
                    topBar = {
                        TopAppBar(
                            windowInsets = WindowInsets.statusBars,
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = MaterialTheme.colorScheme.background,
                            ),
                            title = {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    PayVerifyLogoMark(size = 32.dp)
                                    Column {
                                        Text(
                                            text = "PayVerify",
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Bold,
                                        )
                                        Text(
                                            text = stringResource(currentTab.labelRes),
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                }
                            },
                        )
                    },
                    bottomBar = {
                        if (!useNavRail) {
                            NavigationBar(
                                windowInsets = WindowInsets.navigationBars,
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                PayVerifyTab.entries.forEach { tab ->
                                    val selected = tab == currentTab
                                    NavigationBarItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes),
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes), maxLines = 1, softWrap = false) },
                                        modifier = Modifier.testTag(tab.tag),
                                    )
                                }
                            }
                        }
                    },
                ) { innerPadding ->
                    if (useNavRail) {
                        Row(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(innerPadding)
                                .windowInsetsPadding(WindowInsets.navigationBars),
                        ) {
                            NavigationRail(
                                modifier = Modifier.fillMaxHeight(),
                                containerColor = MaterialTheme.colorScheme.surface,
                            ) {
                                Spacer(Modifier.height(12.dp))
                                PayVerifyTab.entries.forEach { tab ->
                                    val selected = tab == currentTab
                                    NavigationRailItem(
                                        selected = selected,
                                        onClick = { currentTab = tab },
                                        icon = {
                                            Icon(
                                                imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                                contentDescription = stringResource(tab.labelRes),
                                            )
                                        },
                                        label = { Text(stringResource(tab.labelRes)) },
                                        modifier = Modifier.testTag(tab.tag),
                                    )
                                }
                            }
                            mainContent(Modifier.weight(1f))
                        }
                    } else {
                        mainContent(Modifier.padding(innerPadding))
                    }
                }
            }
        }
    }
}
