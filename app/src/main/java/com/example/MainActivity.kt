package com.example

import android.Manifest
import android.app.Activity
import android.app.KeyguardManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Fingerprint
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Storefront
import androidx.compose.material.icons.outlined.AdminPanelSettings
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.PhonelinkLock
import androidx.compose.material.icons.outlined.PhoneAndroid
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.data.PaymentMethod
import com.example.data.PolicyStatus
import com.example.data.RetailerFirestoreRepository
import com.example.data.RetailerStore
import com.example.data.attemptAutoSignIn
import com.example.data.ensureFirebaseInitialized
import com.example.data.launchGoogleSignIn
import com.example.dpc.KistGuardNotificationHelper
import com.example.dpc.KistGuardPolicyEnforcer
import com.example.ui.AppMode
import com.example.ui.KistGuardViewModel
import com.example.ui.RetailerViewModel
import com.example.ui.screens.DpcToolsScreen
import com.example.ui.screens.EnrollmentScreen
import com.example.ui.screens.LiveLockSimulatorScreen
import com.example.ui.screens.ProtectionDashboardScreen
import com.example.ui.screens.RetailerDevicesScreen
import com.example.ui.screens.RetailerShopSettingsScreen
import com.example.ui.screens.SyncAuditScreen
import com.example.ui.theme.KistGuardTheme
import com.google.firebase.Firebase
import com.google.firebase.auth.auth
import com.google.firebase.firestore.FirebaseFirestore
import kotlinx.coroutines.launch

enum class KistGuardTab(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    STATUS(
        route = "protection_dashboard",
        labelRes = R.string.tab_status,
        selectedIcon = Icons.Filled.Shield,
        unselectedIcon = Icons.Outlined.Shield,
        testTag = "nav_tab_status"
    ),
    DPC_TOOLS(
        route = "dpc_tools",
        labelRes = R.string.tab_dpc,
        selectedIcon = Icons.Filled.AdminPanelSettings,
        unselectedIcon = Icons.Outlined.AdminPanelSettings,
        testTag = "nav_tab_dpc"
    ),
    AUDIT(
        route = "sync_audit",
        labelRes = R.string.tab_audit,
        selectedIcon = Icons.Filled.History,
        unselectedIcon = Icons.Outlined.History,
        testTag = "nav_tab_audit"
    )
}

enum class RetailerTab(
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String
) {
    DEVICES(
        labelRes = R.string.retailer_tab_devices,
        selectedIcon = Icons.Filled.PhoneAndroid,
        unselectedIcon = Icons.Outlined.PhoneAndroid,
        testTag = "retailer_tab_devices"
    ),
    SIMULATOR(
        labelRes = R.string.retailer_tab_simulator,
        selectedIcon = Icons.Filled.PhonelinkLock,
        unselectedIcon = Icons.Outlined.PhonelinkLock,
        testTag = "retailer_tab_simulator"
    ),
    SETTINGS(
        labelRes = R.string.retailer_tab_settings,
        selectedIcon = Icons.Filled.Storefront,
        unselectedIcon = Icons.Outlined.Storefront,
        testTag = "retailer_tab_settings"
    )
}

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            KistGuardTheme {
                KistGuardApp()
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun KistGuardApp(
    dpcViewModel: KistGuardViewModel = viewModel(),
    retailerViewModel: RetailerViewModel = viewModel(
        factory = viewModelFactory {
            initializer {
                val app = checkNotNull(this[APPLICATION_KEY]) {
                    "APPLICATION_KEY missing from CreationExtras"
                }
                val databaseId = app.getString(R.string.firestore_database_id)
                val firebaseReady = ensureFirebaseInitialized(app)
                val db = if (firebaseReady) {
                    runCatching { FirebaseFirestore.getInstance(databaseId) }.getOrNull()
                } else {
                    null
                }
                val auth = if (firebaseReady) {
                    runCatching { Firebase.auth }.getOrNull()
                } else {
                    null
                }
                val enforcer = KistGuardPolicyEnforcer(app)
                val sys = enforcer.getSystemStatus()
                val store = RetailerStore(
                    context = app,
                    defaultPackageName = sys.packageName,
                    defaultChecksum = sys.apkSignatureSha256UrlSafe
                )
                val repository = RetailerFirestoreRepository(db = db, auth = auth)
                val notificationHelper = KistGuardNotificationHelper(app)
                RetailerViewModel(
                    repository = repository,
                    store = store,
                    enforcer = enforcer,
                    notificationHelper = notificationHelper,
                    auth = auth,
                    isFirebaseConfigured = db != null && auth != null
                )
            }
        }
    )
) {
    val dpcState by dpcViewModel.uiState.collectAsStateWithLifecycle()
    val retailerState by retailerViewModel.uiState.collectAsStateWithLifecycle()
    val storedMode by retailerViewModel.appMode.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    var activeDpcTab by rememberSaveable { mutableStateOf(KistGuardTab.STATUS) }
    var activeRetailerTab by rememberSaveable { mutableStateOf(RetailerTab.DEVICES) }

    val enforcer = remember(context) { KistGuardPolicyEnforcer(context) }
    val isDeviceOwner = dpcState.systemStatus?.isDeviceOwner == true
    val effectiveMode = if (isDeviceOwner || dpcState.isEnrolled) {
        if (isDeviceOwner) AppMode.CUSTOMER_DPC else storedMode
    } else {
        storedMode
    }

    val triggerGoogleSignIn: () -> Unit = {
        retailerViewModel.setCloudBusy(true)
        launchGoogleSignIn(
            context = context,
            credentialManager = credentialManager,
            scope = scope,
            onAuthSuccess = { user -> retailerViewModel.onGoogleSignInSuccess(user) },
            onAuthError = { msg -> retailerViewModel.onGoogleSignInError(msg) },
            onAuthCancelled = { retailerViewModel.onGoogleSignInCancelled() }
        )
    }

    LaunchedEffect(effectiveMode, retailerState.isFirebaseConfigured) {
        if (effectiveMode == AppMode.RETAILER &&
            retailerState.isFirebaseConfigured &&
            !retailerState.isCloudSyncActive
        ) {
            attemptAutoSignIn(
                context = context,
                credentialManager = credentialManager,
                scope = scope,
                onAuthSuccess = { user -> retailerViewModel.onGoogleSignInSuccess(user) }
            )
        }
    }

    val activateAdminLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        dpcViewModel.refreshSystemStatus()
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { }

    LaunchedEffect(Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }

    LaunchedEffect(dpcState.feedbackBanner) {
        val message = dpcState.feedbackBanner
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            dpcViewModel.clearFeedback()
        }
    }

    LaunchedEffect(retailerState.bannerMessage) {
        val message = retailerState.bannerMessage
        if (!message.isNullOrBlank()) {
            snackbarHostState.showSnackbar(message)
            retailerViewModel.clearBanner()
        }
    }

    BackHandler(enabled = effectiveMode == AppMode.CUSTOMER_DPC && dpcState.isEnrolled && activeDpcTab != KistGuardTab.STATUS) {
        activeDpcTab = KistGuardTab.STATUS
    }
    BackHandler(enabled = effectiveMode == AppMode.RETAILER && activeRetailerTab != RetailerTab.DEVICES) {
        activeRetailerTab = RetailerTab.DEVICES
    }

    val lifecycleOwner = LocalLifecycleOwner.current
    LaunchedEffect(effectiveMode, dpcState.isEnrolled, dpcState.policy?.policyStatus) {
        if (effectiveMode == AppMode.CUSTOMER_DPC &&
            dpcState.isEnrolled &&
            dpcState.policy?.policyStatus == PolicyStatus.LOCKED
        ) {
            enforcer.launchLockScreen(isPreview = false)
        }
    }
    DisposableEffect(lifecycleOwner, effectiveMode, dpcState.isEnrolled, dpcState.policy?.policyStatus) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME &&
                effectiveMode == AppMode.CUSTOMER_DPC &&
                dpcState.isEnrolled &&
                dpcState.policy?.policyStatus == PolicyStatus.LOCKED
            ) {
                enforcer.launchLockScreen(isPreview = false)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val isRetailerLocked = effectiveMode == AppMode.RETAILER &&
        retailerState.securityConfig.hasPin &&
        !retailerState.isConsoleUnlocked

    val deviceCredentialLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            retailerViewModel.unlockConsoleWithDeviceCredential()
        }
    }

    val showMessage: (String) -> Unit = { msg ->
        scope.launch { snackbarHostState.showSnackbar(msg) }
    }

    val showBottomBar = when (effectiveMode) {
        AppMode.RETAILER -> !isRetailerLocked
        AppMode.CUSTOMER_DPC -> dpcState.isEnrolled
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 600.dp

        Scaffold(
            contentWindowInsets = WindowInsets.safeDrawing,
            containerColor = MaterialTheme.colorScheme.background,
            snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
            topBar = {
                TopAppBar(
                    title = {
                        Text(
                            text = when (effectiveMode) {
                                AppMode.RETAILER -> when (activeRetailerTab) {
                                    RetailerTab.DEVICES -> "KistGuard Retailer"
                                    RetailerTab.SIMULATOR -> "Live Lock Simulator"
                                    RetailerTab.SETTINGS -> "Shop & QR Setup"
                                }

                                AppMode.CUSTOMER_DPC -> if (!dpcState.isEnrolled) {
                                    stringResource(R.string.app_name)
                                } else {
                                    when (activeDpcTab) {
                                        KistGuardTab.STATUS -> "KistGuard Protection"
                                        KistGuardTab.DPC_TOOLS -> "DPC Tools & Provisioning"
                                        KistGuardTab.AUDIT -> "Policy Sync Audit"
                                    }
                                }
                            },
                            style = MaterialTheme.typography.titleLarge
                        )
                    },
                    actions = {
                        if (effectiveMode == AppMode.RETAILER &&
                            retailerState.securityConfig.hasPin &&
                            retailerState.isConsoleUnlocked
                        ) {
                            IconButton(
                                onClick = retailerViewModel::lockConsoleNow,
                                modifier = Modifier.testTag("topbar_lock_console_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "Lock Retailer Console"
                                )
                            }
                        }
                        if (!isDeviceOwner && !isRetailerLocked) {
                            ModeTogglePill(
                                activeMode = effectiveMode,
                                onSelectMode = { mode -> retailerViewModel.switchMode(mode) }
                            )
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.background,
                        titleContentColor = MaterialTheme.colorScheme.onBackground
                    )
                )
            },
            bottomBar = {
                if (showBottomBar && !useNavigationRail) {
                    NavigationBar {
                        if (effectiveMode == AppMode.RETAILER) {
                            RetailerTab.entries.forEach { tab ->
                                val selected = activeRetailerTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeRetailerTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        } else {
                            KistGuardTab.entries.forEach { tab ->
                                val selected = activeDpcTab == tab
                                NavigationBarItem(
                                    selected = selected,
                                    onClick = { activeDpcTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Row(modifier = Modifier.fillMaxSize()) {
                if (showBottomBar && useNavigationRail) {
                    NavigationRail(
                        modifier = Modifier.padding(top = innerPadding.calculateTopPadding())
                    ) {
                        if (effectiveMode == AppMode.RETAILER) {
                            RetailerTab.entries.forEach { tab ->
                                val selected = activeRetailerTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { activeRetailerTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        } else {
                            KistGuardTab.entries.forEach { tab ->
                                val selected = activeDpcTab == tab
                                NavigationRailItem(
                                    selected = selected,
                                    onClick = { activeDpcTab = tab },
                                    icon = {
                                        Icon(
                                            imageVector = if (selected) tab.selectedIcon else tab.unselectedIcon,
                                            contentDescription = stringResource(tab.labelRes)
                                        )
                                    },
                                    label = { Text(stringResource(tab.labelRes)) },
                                    modifier = Modifier.testTag(tab.testTag)
                                )
                            }
                        }
                    }
                }

                val screenPadding = if (showBottomBar && useNavigationRail) {
                    PaddingValues(
                        top = innerPadding.calculateTopPadding(),
                        bottom = innerPadding.calculateBottomPadding()
                    )
                } else {
                    innerPadding
                }

                if (isRetailerLocked) {
                    val keyguard = remember(context) {
                        context.getSystemService(Context.KEYGUARD_SERVICE) as? KeyguardManager
                    }
                    val canUseDeviceLock = keyguard?.isDeviceSecure == true
                    RetailerSecurityLockGate(
                        shopName = retailerState.profile.shopName,
                        contentPadding = screenPadding,
                        canUseDeviceCredential = canUseDeviceLock,
                        onVerifyPin = retailerViewModel::unlockConsoleWithPin,
                        onLaunchDeviceCredential = {
                            @Suppress("DEPRECATION")
                            val intent = keyguard?.createConfirmDeviceCredentialIntent(
                                "Unlock KistGuard Retailer",
                                "Verify your phone screen lock or fingerprint"
                            )
                            if (intent != null) {
                                deviceCredentialLauncher.launch(intent)
                            }
                        }
                    )
                } else if (effectiveMode == AppMode.RETAILER) {
                    when (activeRetailerTab) {
                        RetailerTab.DEVICES -> RetailerDevicesScreen(
                            uiState = retailerState,
                            contentPadding = screenPadding,
                            onSearchChange = retailerViewModel::updateSearch,
                            onStatusFilterChange = retailerViewModel::updateStatusFilter,
                            onSelectDevice = retailerViewModel::selectDevice,
                            onOpenSimulator = { id ->
                                retailerViewModel.selectDevice(id)
                                activeRetailerTab = RetailerTab.SIMULATOR
                            },
                            onCreateDemoDevice = retailerViewModel::createQuickDemoDevice,
                            onRegisterDevice = retailerViewModel::registerDevice,
                            onUpdateApkDownloadUrl = retailerViewModel::updateApkDownloadUrl,
                            onUpdateQrConfig = retailerViewModel::updateQrProvisioningConfig,
                            onIssueCommand = retailerViewModel::issuePolicyCommand,
                            onMarkEnrolled = retailerViewModel::markDeviceEnrolled,
                            onUpdateRestrictions = retailerViewModel::updateRestrictions,
                            onRecordPayment = retailerViewModel::recordPayment,
                            onDeleteReleased = retailerViewModel::deleteReleasedDevice,
                            onDeleteDevice = retailerViewModel::deleteDevice,
                            onRefreshTelemetry = retailerViewModel::refreshTelemetryNow,
                            onVerifyPin = retailerViewModel::verifySensitiveActionPin,
                            onCopyMessage = showMessage,
                            onSyncCloudNow = { retailerViewModel.syncFromCloud(quiet = false) },
                            onGoogleSignIn = triggerGoogleSignIn,
                            onOpenCloudSettings = { activeRetailerTab = RetailerTab.SETTINGS }
                        )

                        RetailerTab.SIMULATOR -> LiveLockSimulatorScreen(
                            uiState = retailerState,
                            contentPadding = screenPadding,
                            onSelectDevice = retailerViewModel::selectDevice,
                            onCreateDemoDevice = retailerViewModel::createQuickDemoDevice,
                            onIssueCommand = retailerViewModel::issuePolicyCommand,
                            onQuickPayInstallment = { device ->
                                retailerViewModel.recordPayment(
                                    deviceId = device.id,
                                    amount = device.monthlyEmi,
                                    method = PaymentMethod.UPI,
                                    referenceNo = "UPI-DEMO-${System.currentTimeMillis() % 10000}",
                                    notes = "Live simulator instant payment",
                                    autoUnlockIfLocked = true
                                )
                            },
                            onLaunchFullScreenLock = { previewPolicy ->
                                enforcer.launchLockScreen(isPreview = true, previewPolicy = previewPolicy)
                            }
                        )

                        RetailerTab.SETTINGS -> RetailerShopSettingsScreen(
                            uiState = retailerState,
                            contentPadding = screenPadding,
                            onSaveProfile = retailerViewModel::saveShopProfile,
                            onSwitchToCustomerDpc = {
                                retailerViewModel.switchMode(AppMode.CUSTOMER_DPC)
                            },
                            onCopyMessage = showMessage,
                            onGoogleSignIn = triggerGoogleSignIn,
                            onSyncCloudNow = { retailerViewModel.syncFromCloud(quiet = false) },
                            onSignOutCloud = { retailerViewModel.signOutCloud(credentialManager) },
                            onSaveSecurityPin = retailerViewModel::saveSecurityPin,
                            onUpdateSecurityToggles = retailerViewModel::updateSecurityToggles,
                            onClearSecurityPin = retailerViewModel::clearSecurityPin,
                            onLockConsoleNow = retailerViewModel::lockConsoleNow
                        )
                    }
                } else {
                    if (!dpcState.isEnrolled) {
                        EnrollmentScreen(
                            uiState = dpcState,
                            contentPadding = screenPadding,
                            onEnroll = { raw, proj, db ->
                                dpcViewModel.enrollDevice(raw, proj, db)
                            },
                            onClearError = dpcViewModel::clearEnrollError,
                            onActivateDeviceAdmin = {
                                activateAdminLauncher.launch(enforcer.buildActivateAdminIntent())
                            },
                            onCopyMessage = showMessage
                        )
                    } else {
                        when (activeDpcTab) {
                            KistGuardTab.STATUS -> ProtectionDashboardScreen(
                                uiState = dpcState,
                                contentPadding = screenPadding,
                                onSyncNow = { dpcViewModel.syncNow(launchLockIfNeeded = true) },
                                onOpenLockScreen = { dpcViewModel.launchLockScreen(preview = false) },
                                onReleaseNoc = dpcViewModel::releaseNocAndUnlink,
                                onCopyMessage = showMessage,
                                onOfflineUnlockWithPin = dpcViewModel::unlockOfflineWithPin,
                                onOfflineLockWithPin = dpcViewModel::lockOfflineWithPin,
                                onRunOfflineCheck = dpcViewModel::runOfflineDueDateCheck
                            )

                            KistGuardTab.DPC_TOOLS -> DpcToolsScreen(
                                uiState = dpcState,
                                contentPadding = screenPadding,
                                onActivateDeviceAdmin = {
                                    activateAdminLauncher.launch(enforcer.buildActivateAdminIntent())
                                },
                                onPreviewLockScreen = { dpcViewModel.launchLockScreen(preview = true) },
                                onRefreshStatus = dpcViewModel::refreshSystemStatus,
                                onApplyFrpSettings = dpcViewModel::applyFrpSettings,
                                onCopyMessage = showMessage
                            )

                            KistGuardTab.AUDIT -> SyncAuditScreen(
                                uiState = dpcState,
                                contentPadding = screenPadding,
                                onReleaseOrUnlink = dpcViewModel::releaseNocAndUnlink,
                                onCopyMessage = showMessage
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun ModeTogglePill(
    activeMode: AppMode,
    onSelectMode: (AppMode) -> Unit
) {
    Surface(
        color = MaterialTheme.colorScheme.surfaceVariant,
        shape = RoundedCornerShape(999.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.padding(end = 10.dp)
    ) {
        Row(
            modifier = Modifier.padding(3.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            ModePillButton(
                label = "Retailer",
                selected = activeMode == AppMode.RETAILER,
                testTag = "mode_pill_retailer",
                onClick = { onSelectMode(AppMode.RETAILER) }
            )
            ModePillButton(
                label = "DPC",
                selected = activeMode == AppMode.CUSTOMER_DPC,
                testTag = "mode_pill_dpc",
                onClick = { onSelectMode(AppMode.CUSTOMER_DPC) }
            )
        }
    }
}

@Composable
private fun RetailerSecurityLockGate(
    shopName: String,
    contentPadding: PaddingValues,
    canUseDeviceCredential: Boolean,
    onVerifyPin: (String) -> Boolean,
    onLaunchDeviceCredential: () -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
            .padding(horizontal = 24.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = MaterialTheme.colorScheme.surface,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier
                .widthIn(max = 420.dp)
                .fillMaxWidth()
                .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(24.dp))
                .testTag("retailer_pin_gate")
        ) {
            Column(
                modifier = Modifier.padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(64.dp)
                        .clip(CircleShape)
                        .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Filled.Lock,
                        contentDescription = "Retailer console locked",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(30.dp)
                    )
                }

                Text(
                    text = shopName.ifBlank { "KistGuard Retailer" },
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center
                )
                Text(
                    text = "Enter your 4–6 digit Retailer Security PIN or unlock with your phone screen lock / fingerprint.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                OutlinedTextField(
                    value = pinInput,
                    onValueChange = {
                        pinInput = it.filter(Char::isDigit).take(6)
                        errorMsg = null
                    },
                    label = { Text("Retailer Security PIN") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                    singleLine = true,
                    isError = errorMsg != null,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("retailer_gate_pin_input")
                )

                errorMsg?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }

                Button(
                    onClick = {
                        if (!onVerifyPin(pinInput)) {
                            errorMsg = "Incorrect Security PIN. Try again."
                        }
                    },
                    enabled = pinInput.length >= 4,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("retailer_gate_unlock_button")
                ) {
                    Text("Unlock Retailer Console")
                }

                if (canUseDeviceCredential) {
                    OutlinedButton(
                        onClick = onLaunchDeviceCredential,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("retailer_gate_biometric_button")
                    ) {
                        Icon(Icons.Filled.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Unlock with Phone Screen Lock")
                    }
                }
            }
        }
    }
}

@Composable
private fun ModePillButton(
    label: String,
    selected: Boolean,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        color = if (selected) MaterialTheme.colorScheme.primary else Color.Transparent,
        shape = RoundedCornerShape(999.dp),
        modifier = Modifier.testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimary
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
        )
    }
}
