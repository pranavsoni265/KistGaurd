package com.example.ui

import android.util.Log
import androidx.credentials.CredentialManager
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CloudAccountState
import com.example.data.DeviceHeartbeatRecord
import com.example.data.EmiPaymentRecord
import com.example.data.EnrollmentStatus
import com.example.data.FinancedDeviceRecord
import com.example.data.PaymentMethod
import com.example.data.PolicyStatus
import com.example.data.RetailerCommandType
import com.example.data.RetailerDeviceCommandRecord
import com.example.data.RetailerFirestoreRepository
import com.example.data.RetailerGenerators
import com.example.data.RetailerProfile
import com.example.data.RetailerSecurityConfig
import com.example.data.RetailerStore
import com.example.data.SecurityPinHelper
import com.example.data.extractGoogleSubjectId
import com.example.data.signOutGoogleAndFirebase
import com.example.dpc.KistGuardNotificationHelper
import com.example.dpc.KistGuardPolicyEnforcer
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class AppMode {
    RETAILER,
    CUSTOMER_DPC
}

data class DeviceTamperAlert(
    val device: FinancedDeviceRecord,
    val reason: String,
    val isCriticalMissing: Boolean,
    val lastSeenMillis: Long
)

data class RetailerUiState(
    val profile: RetailerProfile = RetailerProfile(),
    val devices: List<FinancedDeviceRecord> = emptyList(),
    val selectedDeviceId: String? = null,
    val searchQuery: String = "",
    val statusFilter: PolicyStatus? = null,
    val bannerMessage: String? = null,
    val cloudAccount: CloudAccountState = CloudAccountState(),
    val isFirebaseConfigured: Boolean = true,
    val isCloudBusy: Boolean = false,
    val cloudError: String? = null,
    val heartbeatsByToken: Map<String, DeviceHeartbeatRecord> = emptyMap(),
    val tamperAlerts: List<DeviceTamperAlert> = emptyList(),
    val signedInGoogleFrpId: String? = null,
    val securityConfig: RetailerSecurityConfig = RetailerSecurityConfig(),
    val isConsoleUnlocked: Boolean = true
) {
    val selectedDevice: FinancedDeviceRecord?
        get() = devices.firstOrNull { it.id == selectedDeviceId } ?: devices.firstOrNull()

    val isCloudSyncActive: Boolean get() = cloudAccount.isSignedIn

    val totalCount: Int get() = devices.size
    val pendingCount: Int
        get() = devices.count {
            it.enrollmentStatus == EnrollmentStatus.PENDING && it.policyStatus != PolicyStatus.RELEASED
        }
    val activeCount: Int
        get() = devices.count {
            it.policyStatus == PolicyStatus.ACTIVE && it.enrollmentStatus == EnrollmentStatus.ENROLLED
        }
    val warningCount: Int get() = devices.count { it.policyStatus == PolicyStatus.WARNING }
    val lockedCount: Int
        get() = devices.count {
            it.policyStatus == PolicyStatus.LOCKED && it.enrollmentStatus != EnrollmentStatus.PENDING
        }
    val releasedCount: Int get() = devices.count { it.policyStatus == PolicyStatus.RELEASED }
    val totalPendingPortfolio: Double get() = devices.sumOf { it.remainingAmount }
}

class RetailerViewModel(
    private val repository: RetailerFirestoreRepository,
    private val store: RetailerStore,
    private val enforcer: KistGuardPolicyEnforcer,
    private val notificationHelper: KistGuardNotificationHelper,
    private val auth: FirebaseAuth?,
    isFirebaseConfigured: Boolean = auth != null
) : ViewModel() {

    private val sys = enforcer.getSystemStatus()

    private val _appMode = MutableStateFlow(AppMode.RETAILER)
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    private val _uiState = MutableStateFlow(
        RetailerUiState(
            profile = RetailerProfile(
                dpcPackageName = sys.packageName,
                dpcChecksumSha256 = sys.apkSignatureSha256UrlSafe
            ),
            cloudAccount = auth?.currentUser.toAccountState(),
            isFirebaseConfigured = isFirebaseConfigured
        )
    )
    val uiState: StateFlow<RetailerUiState> = _uiState.asStateFlow()

    private var activeUserId: String? = null
    private var devicesObserverJob: Job? = null
    private var profileSyncedForUid: String? = null
    private var sessionPinUnlocked = false
    private val notifiedTamperDeviceIds = mutableSetOf<String>()

    private val authStateListener = FirebaseAuth.AuthStateListener { firebaseAuth ->
        handleAuthStateChanged(firebaseAuth.currentUser)
    }

    init {
        viewModelScope.launch {
            store.stateFlow.collect { stored ->
                _appMode.value = if (stored.activeMode == "CUSTOMER_DPC") {
                    AppMode.CUSTOMER_DPC
                } else {
                    AppMode.RETAILER
                }
                val sec = stored.securityConfig
                val consoleUnlocked = !sec.hasPin || !sec.lockOnAppOpen || sessionPinUnlocked
                _uiState.update { current ->
                    val resolvedSelected = current.selectedDeviceId
                        ?.takeIf { id -> stored.devices.any { it.id == id } }
                        ?: stored.devices.firstOrNull()?.id
                    current.copy(
                        profile = stored.profile,
                        devices = stored.devices,
                        selectedDeviceId = resolvedSelected,
                        securityConfig = sec,
                        isConsoleUnlocked = consoleUnlocked,
                        tamperAlerts = evaluateTamperAlerts(stored.devices, current.heartbeatsByToken)
                    )
                }
            }
        }
        viewModelScope.launch {
            while (isActive) {
                delay(25_000L)
                val current = _uiState.value
                if (auth?.currentUser != null && current.devices.isNotEmpty()) {
                    refreshHeartbeatsForDevices(current.devices)
                }
            }
        }
        auth?.addAuthStateListener(authStateListener)
    }

    override fun onCleared() {
        super.onCleared()
        auth?.removeAuthStateListener(authStateListener)
        devicesObserverJob?.cancel()
    }

    private fun handleAuthStateChanged(user: FirebaseUser?) {
        if (user == null || user.uid.isBlank()) {
            devicesObserverJob?.cancel()
            devicesObserverJob = null
            activeUserId = null
            profileSyncedForUid = null
            _uiState.update {
                it.copy(
                    cloudAccount = CloudAccountState(),
                    isCloudBusy = false
                )
            }
            return
        }

        val account = user.toAccountState(synced = profileSyncedForUid == user.uid)
        val autoFrpId = extractGoogleSubjectId(user)
        _uiState.update {
            it.copy(
                cloudAccount = account,
                cloudError = null,
                signedInGoogleFrpId = autoFrpId
            )
        }
        if (!autoFrpId.isNullOrBlank() && _uiState.value.profile.frpAccountIds.isBlank()) {
            viewModelScope.launch {
                val currentProfile = store.getCurrentState().profile
                if (currentProfile.frpAccountIds.isBlank()) {
                    store.saveProfile(currentProfile.copy(frpAccountIds = autoFrpId))
                }
            }
        }

        if (activeUserId != user.uid || devicesObserverJob == null) {
            activeUserId = user.uid
            startObservingDevices(user.uid)
            viewModelScope.launch {
                syncFromCloudInternal(user.uid, quiet = true)
            }
        }
    }

    private fun startObservingDevices(uid: String) {
        devicesObserverJob?.cancel()
        devicesObserverJob = viewModelScope.launch {
            repository.observeDevices(uid)
                .catch { error ->
                    val firestoreError = generateSequence(error) { it.cause }
                        .filterIsInstance<FirebaseFirestoreException>()
                        .firstOrNull()
                    if (firestoreError == null && error is CancellationException) throw error
                    val rootError = firestoreError ?: error
                    Log.w(TAG, "Error observing devices", rootError)
                    if (auth?.currentUser?.uid == uid) {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = rootError.localizedMessage ?: "Failed to sync cloud devices"
                            )
                        }
                    }
                }
                .collect { remoteDevices ->
                    val existingById = _uiState.value.devices.associateBy { it.id }
                    val merged = remoteDevices.map { remote ->
                        val local = existingById[remote.id]
                        if (local != null) {
                            remote.copy(
                                payments = if (remote.payments.isNotEmpty()) remote.payments else local.payments,
                                commands = if (remote.commands.isNotEmpty()) remote.commands else local.commands
                            )
                        } else {
                            remote
                        }
                    }
                    if (merged.isNotEmpty() || _uiState.value.cloudAccount.profileSyncedToCloud) {
                        store.saveDevices(merged)
                    }
                    refreshHeartbeatsForDevices(merged)
                }
        }
    }

    private fun refreshHeartbeatsForDevices(devices: List<FinancedDeviceRecord>) {
        if (devices.isEmpty() || auth?.currentUser == null) return
        viewModelScope.launch {
            val heartbeats = repository.fetchHeartbeatsForTokens(devices.map { it.policyToken })
            val alerts = evaluateTamperAlerts(devices, heartbeats)
            _uiState.update {
                it.copy(
                    heartbeatsByToken = heartbeats,
                    tamperAlerts = alerts
                )
            }
            alerts.filter { it.isCriticalMissing }.forEach { alert ->
                if (notifiedTamperDeviceIds.add(alert.device.id)) {
                    notificationHelper.showTamperAlertNotification(alert.device, alert.reason)
                }
            }
            devices.forEach { dev ->
                val hb = heartbeats[dev.policyToken]
                if (hb != null &&
                    (hb.isDeviceOwner || hb.isDeviceAdmin) &&
                    dev.enrollmentStatus == EnrollmentStatus.PENDING
                ) {
                    markDeviceEnrolled(dev.id)
                }
            }
        }
    }

    private fun evaluateTamperAlerts(
        devices: List<FinancedDeviceRecord>,
        heartbeats: Map<String, DeviceHeartbeatRecord>,
        nowMillis: Long = System.currentTimeMillis()
    ): List<DeviceTamperAlert> {
        return devices.mapNotNull { dev ->
            if (dev.enrollmentStatus != EnrollmentStatus.ENROLLED || dev.policyStatus == PolicyStatus.RELEASED) {
                return@mapNotNull null
            }
            val isDemo = dev.commands.any { it.message.contains("(Demo)", ignoreCase = true) }
            val hb = heartbeats[dev.policyToken]
            when {
                hb != null && !hb.isDeviceOwner && !hb.isDeviceAdmin -> DeviceTamperAlert(
                    device = dev,
                    reason = "DPC lost Device Owner/Admin privileges — possible tamper or reinstall.",
                    isCriticalMissing = true,
                    lastSeenMillis = hb.lastSeenAtMillis
                )
                hb != null && (nowMillis - hb.lastSeenAtMillis) > 12L * 3_600_000L -> {
                    val hoursAgo = ((nowMillis - hb.lastSeenAtMillis) / 3_600_000L).coerceAtLeast(12L)
                    DeviceTamperAlert(
                        device = dev,
                        reason = "No DPC check-in for ${hoursAgo}h — phone offline or hard-reset via Recovery buttons.",
                        isCriticalMissing = true,
                        lastSeenMillis = hb.lastSeenAtMillis
                    )
                }
                hb == null && !isDemo && auth?.currentUser != null &&
                    (nowMillis - dev.updatedAtMillis) > 30L * 60_000L -> DeviceTamperAlert(
                    device = dev,
                    reason = "Key is Enrolled but no live DPC heartbeat found — check handset or hard reset.",
                    isCriticalMissing = true,
                    lastSeenMillis = 0L
                )
                else -> null
            }
        }
    }

    fun refreshTelemetryNow() {
        val current = _uiState.value.devices
        if (current.isNotEmpty()) {
            refreshHeartbeatsForDevices(current)
        }
    }

    // --- Retailer Console Security PIN Management ---

    fun unlockConsoleWithPin(pin: String): Boolean {
        val sec = _uiState.value.securityConfig
        if (!sec.hasPin) {
            sessionPinUnlocked = true
            _uiState.update { it.copy(isConsoleUnlocked = true) }
            return true
        }
        val ok = SecurityPinHelper.verifyPin(pin, sec.pinSalt, sec.pinHash)
        if (ok) {
            sessionPinUnlocked = true
            _uiState.update { it.copy(isConsoleUnlocked = true) }
        }
        return ok
    }

    fun unlockConsoleWithDeviceCredential() {
        sessionPinUnlocked = true
        _uiState.update { it.copy(isConsoleUnlocked = true) }
    }

    fun lockConsoleNow() {
        if (!_uiState.value.securityConfig.hasPin) return
        sessionPinUnlocked = false
        _uiState.update { it.copy(isConsoleUnlocked = false) }
    }

    fun verifySensitiveActionPin(pin: String): Boolean {
        val sec = _uiState.value.securityConfig
        if (!sec.hasPin || !sec.requirePinForSensitiveActions) return true
        return SecurityPinHelper.verifyPin(pin, sec.pinSalt, sec.pinHash)
    }

    fun saveSecurityPin(
        newPin: String,
        lockOnAppOpen: Boolean,
        requirePinForActions: Boolean
    ): String? {
        if (!SecurityPinHelper.isValidPin(newPin)) {
            return "Security PIN must be 4 to 6 digits."
        }
        val (salt, hash) = SecurityPinHelper.createPinCredentials(newPin)
        val updated = RetailerSecurityConfig(
            pinHash = hash,
            pinSalt = salt,
            lockOnAppOpen = lockOnAppOpen,
            requirePinForSensitiveActions = requirePinForActions
        )
        sessionPinUnlocked = true
        viewModelScope.launch {
            store.saveSecurityConfig(updated)
            _uiState.update {
                it.copy(
                    securityConfig = updated,
                    isConsoleUnlocked = true,
                    bannerMessage = "Retailer Security PIN enabled."
                )
            }
        }
        return null
    }

    fun updateSecurityToggles(lockOnAppOpen: Boolean, requirePinForActions: Boolean) {
        val current = _uiState.value.securityConfig
        if (!current.hasPin) return
        val updated = current.copy(
            lockOnAppOpen = lockOnAppOpen,
            requirePinForSensitiveActions = requirePinForActions
        )
        viewModelScope.launch {
            store.saveSecurityConfig(updated)
            _uiState.update {
                it.copy(
                    securityConfig = updated,
                    bannerMessage = "Retailer security preferences updated."
                )
            }
        }
    }

    fun clearSecurityPin() {
        sessionPinUnlocked = true
        viewModelScope.launch {
            store.saveSecurityConfig(RetailerSecurityConfig())
            _uiState.update {
                it.copy(
                    securityConfig = RetailerSecurityConfig(),
                    isConsoleUnlocked = true,
                    bannerMessage = "Retailer Security PIN removed."
                )
            }
        }
    }

    fun switchMode(mode: AppMode) {
        _appMode.value = mode
        viewModelScope.launch {
            store.setActiveMode(if (mode == AppMode.CUSTOMER_DPC) "CUSTOMER_DPC" else "RETAILER")
        }
    }

    fun selectDevice(deviceId: String) {
        _uiState.update { it.copy(selectedDeviceId = deviceId) }
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            repository.fetchDeviceSubcollections(uid, deviceId)
                .onSuccess { (payments, commands) ->
                    val updated = _uiState.value.devices.map { dev ->
                        if (dev.id == deviceId) {
                            dev.copy(payments = payments, commands = commands)
                        } else {
                            dev
                        }
                    }
                    store.saveDevices(updated)
                }
        }
    }

    fun updateSearch(query: String) {
        _uiState.update { it.copy(searchQuery = query) }
    }

    fun updateStatusFilter(status: PolicyStatus?) {
        _uiState.update { it.copy(statusFilter = status) }
    }

    fun clearCloudError() {
        _uiState.update { it.copy(cloudError = null) }
    }

    fun setCloudBusy(busy: Boolean) {
        _uiState.update { it.copy(isCloudBusy = busy, cloudError = if (busy) null else it.cloudError) }
    }

    fun onGoogleSignInSuccess(user: FirebaseUser) {
        handleAuthStateChanged(user)
        _uiState.update {
            it.copy(
                isCloudBusy = false,
                cloudError = null,
                bannerMessage = "Signed in as ${user.email ?: "Retailer"} · Cloud Sync active."
            )
        }
    }

    fun onGoogleSignInError(message: String) {
        _uiState.update {
            it.copy(
                isCloudBusy = false,
                cloudError = message
            )
        }
    }

    fun onGoogleSignInCancelled() {
        _uiState.update { it.copy(isCloudBusy = false) }
    }

    fun syncFromCloud(quiet: Boolean = false) {
        val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() } ?: return
        viewModelScope.launch {
            syncFromCloudInternal(uid, quiet = quiet)
        }
    }

    private suspend fun syncFromCloudInternal(uid: String, quiet: Boolean) {
        if (!quiet) {
            _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
        }
        repository.fetchRetailerProfile(
            fallbackPkg = sys.packageName,
            fallbackChecksum = sys.apkSignatureSha256UrlSafe
        ).fold(
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = error.localizedMessage ?: "Failed to load retailer profile.",
                        bannerMessage = if (!quiet) error.localizedMessage else it.bannerMessage
                    )
                }
                return
            },
            onSuccess = { remoteProfile ->
                if (remoteProfile == null) {
                    val localProfile = _uiState.value.profile
                    repository.upsertRetailerProfile(localProfile, isCreate = true)
                        .onFailure { error ->
                            _uiState.update {
                                it.copy(
                                    isCloudBusy = false,
                                    cloudError = error.localizedMessage ?: "Failed to create retailer profile.",
                                    bannerMessage = if (!quiet) error.localizedMessage else it.bannerMessage
                                )
                            }
                            return
                        }
                } else {
                    val localProfile = _uiState.value.profile
                    val resolvedFrp = localProfile.frpAccountIds.ifBlank {
                        _uiState.value.signedInGoogleFrpId.orEmpty()
                    }
                    val mergedProfile = remoteProfile.copy(
                        frpAccountIds = resolvedFrp,
                        wifiSsid = localProfile.wifiSsid,
                        wifiPassword = localProfile.wifiPassword,
                        wifiSecurityType = localProfile.wifiSecurityType,
                        useMobileData = localProfile.useMobileData
                    )
                    store.saveProfile(mergedProfile)
                }
                profileSyncedForUid = uid
                _uiState.update {
                    it.copy(cloudAccount = it.cloudAccount.copy(profileSyncedToCloud = true))
                }
            }
        )

        repository.fetchDevicesWithHistory(uid).fold(
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = error.localizedMessage ?: "Failed to sync devices.",
                        bannerMessage = if (!quiet) error.localizedMessage else it.bannerMessage
                    )
                }
            },
            onSuccess = { remoteDevices ->
                if (remoteDevices.isNotEmpty()) {
                    store.saveDevices(remoteDevices)
                }
                refreshHeartbeatsForDevices(remoteDevices)
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = null,
                        bannerMessage = if (!quiet) {
                            "Cloud synced (${remoteDevices.size} phone${if (remoteDevices.size == 1) "" else "s"})."
                        } else {
                            it.bannerMessage
                        }
                    )
                }
            }
        )
    }

    fun signOutCloud(credentialManager: CredentialManager) {
        devicesObserverJob?.cancel()
        devicesObserverJob = null
        activeUserId = null
        profileSyncedForUid = null
        signOutGoogleAndFirebase(credentialManager, viewModelScope, auth = auth) {
            _uiState.update {
                it.copy(
                    cloudAccount = CloudAccountState(),
                    isCloudBusy = false,
                    cloudError = null,
                    bannerMessage = "Signed out of Google Cloud Sync. Local mode active."
                )
            }
        }
    }

    // --- Profile & Settings ---

    fun saveShopProfile(updated: RetailerProfile) {
        viewModelScope.launch {
            store.saveProfile(updated)
            val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            if (uid != null) {
                syncProfileToCloud(uid, updated, successMsg = "Shop settings saved & synced to Cloud.")
            } else {
                _uiState.update { it.copy(bannerMessage = "Shop settings & DPC defaults saved.") }
            }
        }
    }

    fun updateApkDownloadUrl(url: String): String? {
        val trimmed = url.trim()
        if (!trimmed.startsWith("https://")) {
            return "APK download link must start with https://"
        }
        val updated = _uiState.value.profile.copy(dpcApkUrl = trimmed)
        viewModelScope.launch {
            store.saveProfile(updated)
            val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            if (uid != null) {
                syncProfileToCloud(uid, updated, successMsg = "QR APK download URL updated & synced.")
            } else {
                _uiState.update { it.copy(bannerMessage = "QR APK download URL updated.") }
            }
        }
        return null
    }

    fun updateQrProvisioningConfig(
        apkUrl: String,
        checksumSha256: String? = null,
        wifiSsid: String? = null,
        wifiPassword: String? = null,
        useMobileData: Boolean? = null,
        silent: Boolean = false
    ): String? {
        val trimmedUrl = apkUrl.trim()
        if (!trimmedUrl.startsWith("https://")) {
            return "APK download link must start with https://"
        }
        val current = _uiState.value.profile
        val nextChecksum = checksumSha256?.trim()?.trimEnd('=')?.ifBlank { current.dpcChecksumSha256 }
            ?: current.dpcChecksumSha256
        val nextSsid = wifiSsid?.trim() ?: current.wifiSsid
        val nextPass = wifiPassword ?: current.wifiPassword
        val nextMobileData = useMobileData ?: current.useMobileData

        val updated = current.copy(
            dpcApkUrl = trimmedUrl,
            dpcChecksumSha256 = nextChecksum,
            wifiSsid = nextSsid,
            wifiPassword = nextPass,
            useMobileData = nextMobileData
        )
        viewModelScope.launch {
            store.saveProfile(updated)
            val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            if (uid != null) {
                syncProfileToCloud(
                    uid,
                    updated,
                    successMsg = if (silent) "" else "QR Wi-Fi, URL & checksum updated."
                )
            } else if (!silent) {
                _uiState.update { it.copy(bannerMessage = "QR Wi-Fi, URL & checksum updated.") }
            }
        }
        return null
    }

    private suspend fun syncProfileToCloud(
        uid: String,
        profile: RetailerProfile,
        successMsg: String
    ) {
        _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
        val isCreate = if (profileSyncedForUid != uid) {
            repository.fetchRetailerProfile(sys.packageName, sys.apkSignatureSha256UrlSafe)
                .fold(
                    onSuccess = { it == null },
                    onFailure = { err ->
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = err.localizedMessage,
                                bannerMessage = "Saved locally; cloud error: ${err.localizedMessage}"
                            )
                        }
                        return
                    }
                )
        } else {
            false
        }

        repository.upsertRetailerProfile(profile, isCreate = isCreate).fold(
            onFailure = { err ->
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = err.localizedMessage,
                        bannerMessage = "Saved locally; cloud error: ${err.localizedMessage}"
                    )
                }
            },
            onSuccess = {
                profileSyncedForUid = uid
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = null,
                        cloudAccount = it.cloudAccount.copy(profileSyncedToCloud = true),
                        bannerMessage = successMsg
                    )
                }
            }
        )
    }

    // --- Device Registration & Remote DPC Commands ---

    fun registerDevice(
        customerName: String,
        customerPhone: String,
        deviceBrand: String,
        deviceModel: String,
        imei1: String,
        imei2: String,
        totalPrice: Double,
        downPayment: Double,
        tenureMonths: Int,
        nextDueDate: String,
        onCreated: (String) -> Unit = {}
    ): String? {
        if (customerName.trim().length < 2) return "Customer name must be at least 2 characters."
        if (customerPhone.trim().length < 7) return "Enter a valid customer phone number."
        if (deviceBrand.trim().length < 2 || deviceModel.trim().length < 2) {
            return "Enter device brand and model."
        }
        if (!RetailerGenerators.isValidImei15(imei1)) {
            return "IMEI 1 must be exactly 15 digits."
        }
        if (imei2.isNotBlank() && !RetailerGenerators.isValidImei15(imei2)) {
            return "IMEI 2 must be empty or 15 digits."
        }
        if (totalPrice <= 0.0 || downPayment < 0.0 || downPayment >= totalPrice) {
            return "Down payment must be less than total phone price."
        }
        if (tenureMonths !in 1..60) return "Tenure must be between 1 and 60 months."

        val cleanDate = nextDueDate.trim().ifBlank { RetailerGenerators.defaultNextMonthDate() }
        if (!Regex("^\\d{4}-\\d{2}-\\d{2}$").matches(cleanDate)) {
            return "First EMI Date must be in YYYY-MM-DD format."
        }

        val loanAmount = ((totalPrice - downPayment) * 100.0).roundToInt() / 100.0
        val monthlyEmi = ((loanAmount / tenureMonths) * 100.0).roundToInt() / 100.0
        val now = System.currentTimeMillis()
        val key = RetailerGenerators.generateActivationKey()
        val token = RetailerGenerators.generatePolicyToken()
        val deviceId = RetailerGenerators.generateId("dev")
        val profile = _uiState.value.profile

        val newDevice = FinancedDeviceRecord(
            id = deviceId,
            activationKey = key,
            policyToken = token,
            customerName = customerName.trim(),
            customerPhone = customerPhone.trim(),
            deviceBrand = deviceBrand.trim(),
            deviceModel = deviceModel.trim(),
            imei1 = imei1.trim(),
            imei2 = imei2.trim(),
            totalPrice = totalPrice,
            downPayment = downPayment,
            loanAmount = loanAmount,
            tenureMonths = tenureMonths,
            monthlyEmi = monthlyEmi,
            paidInstallments = 0,
            remainingAmount = loanAmount,
            nextDueDate = cleanDate,
            policyStatus = PolicyStatus.LOCKED,
            enrollmentStatus = EnrollmentStatus.PENDING,
            lockTitle = "KistGuard Verification Lock",
            lockMessage = "DPC installed & secured! Ask ${profile.shopName} to tap Unlock & Activate on the Retailer app to verify and turn your key ACTIVE.",
            commandVersion = 1,
            createdAtMillis = now,
            updatedAtMillis = now,
            commands = listOf(
                RetailerDeviceCommandRecord(
                    id = RetailerGenerators.generateId("cmd"),
                    commandType = RetailerCommandType.ENROLL_KEY_CREATED,
                    message = "Generated Activation Key $key & QR (auto-locks on install until unlocked).",
                    issuedAtMillis = now
                )
            )
        )

        val updatedList = listOf(newDevice) + _uiState.value.devices
        viewModelScope.launch {
            store.saveDevices(updatedList)
            _uiState.update {
                it.copy(
                    selectedDeviceId = newDevice.id,
                    bannerMessage = "Registered ${newDevice.deviceBrand} ${newDevice.deviceModel} (${newDevice.activationKey})."
                )
            }
            onCreated(newDevice.id)

            val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            if (uid != null) {
                runCloudMutation(
                    successBanner = "Registered & synced to Cloud (${newDevice.activationKey})."
                ) {
                    ensureProfileExistsInCloud(uid, profile)
                    repository.createDeviceAtomic(profile, newDevice)
                }
            }
        }
        return null
    }

    fun createQuickDemoDevice() {
        val now = System.currentTimeMillis()
        val key = RetailerGenerators.generateActivationKey()
        val token = RetailerGenerators.generatePolicyToken()
        val profile = _uiState.value.profile
        val demo = FinancedDeviceRecord(
            id = RetailerGenerators.generateId("dev"),
            activationKey = key,
            policyToken = token,
            customerName = "Ramesh Patel",
            customerPhone = "+91 98250 11223",
            deviceBrand = "Samsung",
            deviceModel = "Galaxy A55 5G",
            imei1 = "356938035643809",
            imei2 = "",
            totalPrice = 32000.0,
            downPayment = 8000.0,
            loanAmount = 24000.0,
            tenureMonths = 8,
            monthlyEmi = 3000.0,
            paidInstallments = 2,
            remainingAmount = 18000.0,
            nextDueDate = RetailerGenerators.defaultNextMonthDate(),
            policyStatus = PolicyStatus.ACTIVE,
            enrollmentStatus = EnrollmentStatus.ENROLLED,
            lockTitle = profile.defaultLockTitle,
            lockMessage = profile.defaultLockMessage,
            commandVersion = 1,
            createdAtMillis = now,
            updatedAtMillis = now,
            commands = listOf(
                RetailerDeviceCommandRecord(
                    id = RetailerGenerators.generateId("cmd"),
                    commandType = RetailerCommandType.DEVICE_ENROLLED,
                    message = "Handset enrolled in Device Owner mode (Demo).",
                    issuedAtMillis = now
                )
            )
        )
        val updatedList = listOf(demo) + _uiState.value.devices
        viewModelScope.launch {
            store.saveDevices(updatedList)
            _uiState.update {
                it.copy(
                    selectedDeviceId = demo.id,
                    bannerMessage = "Demo handset ready (${demo.activationKey}). Try Lock / Reminder / Unlock!"
                )
            }
            val uid = auth?.currentUser?.uid?.takeIf { it.isNotBlank() }
            if (uid != null) {
                runCloudMutation(
                    successBanner = "Demo device synced to Cloud (${demo.activationKey})."
                ) {
                    ensureProfileExistsInCloud(uid, profile)
                    repository.createDeviceAtomic(profile, demo)
                }
            }
        }
    }

    fun issuePolicyCommand(
        deviceId: String,
        newStatus: PolicyStatus,
        customTitle: String? = null,
        customMessage: String? = null
    ) {
        val current = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        if (current.policyStatus == PolicyStatus.RELEASED) {
            _uiState.update { it.copy(bannerMessage = "Device already released with NOC.") }
            return
        }

        val now = System.currentTimeMillis()
        val commandType = when (newStatus) {
            PolicyStatus.LOCKED -> RetailerCommandType.LOCK_DEVICE
            PolicyStatus.WARNING -> RetailerCommandType.SEND_REMINDER
            PolicyStatus.ACTIVE -> RetailerCommandType.UNLOCK_DEVICE
            PolicyStatus.RELEASED -> RetailerCommandType.RELEASE_NOC
        }
        val title = customTitle?.trim()?.takeIf { it.isNotEmpty() } ?: when (newStatus) {
            PolicyStatus.LOCKED -> _uiState.value.profile.defaultLockTitle
            PolicyStatus.WARNING -> "EMI Payment Reminder"
            PolicyStatus.ACTIVE -> "Device Active"
            PolicyStatus.RELEASED -> "NOC Released"
        }
        val activatedFromPending = newStatus == PolicyStatus.ACTIVE &&
            current.enrollmentStatus == EnrollmentStatus.PENDING
        val resolvedEnrollment = when {
            newStatus == PolicyStatus.RELEASED -> EnrollmentStatus.RELEASED
            activatedFromPending -> EnrollmentStatus.ENROLLED
            else -> current.enrollmentStatus
        }
        val msg = customMessage?.trim()?.takeIf { it.isNotEmpty() } ?: when (newStatus) {
            PolicyStatus.LOCKED -> _uiState.value.profile.defaultLockMessage
            PolicyStatus.WARNING -> "Your EMI of ₹${current.monthlyEmi.toInt()} is due on ${current.nextDueDate}. Please pay on time to avoid device lock."
            PolicyStatus.ACTIVE -> if (activatedFromPending) {
                "Device unlocked & verified — Activation Key is now ACTIVE."
            } else {
                "Payment confirmed. Full device access restored."
            }
            PolicyStatus.RELEASED -> "Loan completed! NOC issued and all DPC restrictions cleared."
        }
        val cmdRecord = RetailerDeviceCommandRecord(
            id = RetailerGenerators.generateId("cmd"),
            commandType = commandType,
            message = msg,
            issuedAtMillis = now
        )

        val updatedDevice = if (newStatus == PolicyStatus.RELEASED) {
            current.copy(
                policyStatus = PolicyStatus.RELEASED,
                enrollmentStatus = EnrollmentStatus.RELEASED,
                remainingAmount = 0.0,
                paidInstallments = current.tenureMonths,
                disableFactoryReset = false,
                disableSafeBoot = false,
                disableUsbTransfer = false,
                disableUninstall = false,
                lockTitle = title,
                lockMessage = msg,
                commandVersion = current.commandVersion + 1,
                updatedAtMillis = now,
                commands = listOf(cmdRecord) + current.commands
            )
        } else {
            current.copy(
                policyStatus = newStatus,
                enrollmentStatus = resolvedEnrollment,
                lockTitle = title,
                lockMessage = msg,
                commandVersion = current.commandVersion + 1,
                updatedAtMillis = now,
                commands = listOf(cmdRecord) + current.commands
            )
        }

        val profile = _uiState.value.profile
        persistUpdatedDevice(updatedDevice, "Command sent: ${commandType.label} (v${updatedDevice.commandVersion})") {
            if (auth?.currentUser?.uid?.isNotBlank() == true) {
                runCloudMutation(
                    successBanner = "Cloud synced: ${commandType.label} (v${updatedDevice.commandVersion})"
                ) {
                    if (newStatus == PolicyStatus.RELEASED) {
                        repository.releaseNocAtomic(profile, updatedDevice, cmdRecord)
                    } else {
                        repository.updateDeviceStatusAtomic(profile, updatedDevice, cmdRecord)
                    }
                }
            }
        }
        notificationHelper.showPolicyNotification(
            policy = updatedDevice.toDevicePolicy(profile),
            previousStatus = current.policyStatus
        )
    }

    fun markDeviceEnrolled(deviceId: String) {
        val current = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        if (current.enrollmentStatus == EnrollmentStatus.RELEASED) return
        val now = System.currentTimeMillis()
        val cmdRecord = RetailerDeviceCommandRecord(
            id = RetailerGenerators.generateId("cmd"),
            commandType = RetailerCommandType.DEVICE_ENROLLED,
            message = "Customer handset verified & Device Owner active.",
            issuedAtMillis = now
        )
        val updated = current.copy(
            enrollmentStatus = EnrollmentStatus.ENROLLED,
            commandVersion = current.commandVersion + 1,
            updatedAtMillis = now,
            commands = listOf(cmdRecord) + current.commands
        )
        val profile = _uiState.value.profile
        persistUpdatedDevice(updated, "Marked ${current.activationKey} as Enrolled.") {
            if (auth?.currentUser?.uid?.isNotBlank() == true) {
                runCloudMutation(
                    successBanner = "Enrolled status synced to Cloud (${current.activationKey})."
                ) {
                    repository.updateDeviceStatusAtomic(profile, updated, cmdRecord)
                }
            }
        }
    }

    fun updateRestrictions(
        deviceId: String,
        disableFactoryReset: Boolean,
        disableSafeBoot: Boolean,
        disableUsbTransfer: Boolean,
        disableUninstall: Boolean
    ) {
        val current = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        if (current.policyStatus == PolicyStatus.RELEASED) return
        val now = System.currentTimeMillis()
        val nextVersion = current.commandVersion + 1
        val cmdRecord = RetailerDeviceCommandRecord(
            id = RetailerGenerators.generateId("cmd"),
            commandType = RetailerCommandType.UPDATE_RESTRICTIONS,
            message = "Updated DPC hardware restrictions (v$nextVersion).",
            issuedAtMillis = now
        )
        val updated = current.copy(
            disableFactoryReset = disableFactoryReset,
            disableSafeBoot = disableSafeBoot,
            disableUsbTransfer = disableUsbTransfer,
            disableUninstall = disableUninstall,
            commandVersion = nextVersion,
            updatedAtMillis = now,
            commands = listOf(cmdRecord) + current.commands
        )
        val profile = _uiState.value.profile
        persistUpdatedDevice(updated, "Hardware restrictions updated (v${updated.commandVersion}).") {
            if (auth?.currentUser?.uid?.isNotBlank() == true) {
                runCloudMutation(
                    successBanner = "Restrictions synced to Cloud (v${updated.commandVersion})."
                ) {
                    repository.updateRestrictionsAtomic(profile, updated, cmdRecord)
                }
            }
        }
    }

    fun recordPayment(
        deviceId: String,
        amount: Double,
        method: PaymentMethod,
        referenceNo: String,
        notes: String,
        autoUnlockIfLocked: Boolean
    ): String? {
        val current = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return "Device not found."
        if (current.policyStatus == PolicyStatus.RELEASED) return "Loan already closed."
        if (amount <= 0.0) return "Enter a valid payment amount."

        val now = System.currentTimeMillis()
        val nextInstallment = (current.paidInstallments + 1).coerceAtMost(current.tenureMonths)
        val newRemaining = ((current.remainingAmount - amount).coerceAtLeast(0.0) * 100.0).roundToInt() / 100.0
        val newNextDate = RetailerGenerators.formatDatePlusMonths(current.nextDueDate, 1)
        val shouldUnlock = autoUnlockIfLocked &&
            (current.policyStatus == PolicyStatus.LOCKED || current.policyStatus == PolicyStatus.WARNING)

        val newStatus = if (shouldUnlock) PolicyStatus.ACTIVE else current.policyStatus

        val payment = EmiPaymentRecord(
            id = RetailerGenerators.generateId("pay"),
            installmentNumber = nextInstallment,
            amount = amount,
            paymentMethod = method,
            referenceNo = referenceNo.trim(),
            notes = notes.trim(),
            paidAtMillis = now
        )

        val unlockCmd = if (shouldUnlock) {
            RetailerDeviceCommandRecord(
                id = RetailerGenerators.generateId("cmd"),
                commandType = RetailerCommandType.UNLOCK_DEVICE,
                message = "Auto-unlocked after EMI #$nextInstallment payment (${method.label}).",
                issuedAtMillis = now
            )
        } else {
            null
        }

        val updated = current.copy(
            paidInstallments = nextInstallment,
            remainingAmount = newRemaining,
            nextDueDate = newNextDate,
            policyStatus = newStatus,
            commandVersion = current.commandVersion + if (shouldUnlock) 1 else 0,
            updatedAtMillis = now,
            payments = listOf(payment) + current.payments,
            commands = (unlockCmd?.let { listOf(it) } ?: emptyList()) + current.commands
        )
        val profile = _uiState.value.profile
        val msg = "Recorded EMI #$nextInstallment (₹${amount.toInt()})${if (shouldUnlock) " · Device Unlocked!" else ""}"
        persistUpdatedDevice(updated, msg) {
            if (auth?.currentUser?.uid?.isNotBlank() == true) {
                runCloudMutation(
                    successBanner = "Cloud synced: $msg"
                ) {
                    repository.recordPaymentAtomic(profile, updated, payment, unlockCmd)
                }
            }
        }
        if (shouldUnlock) {
            notificationHelper.showPolicyNotification(
                policy = updated.toDevicePolicy(profile),
                previousStatus = current.policyStatus
            )
        }
        return null
    }

    fun deleteDevice(deviceId: String) {
        val target = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        val updated = _uiState.value.devices.filterNot { it.id == deviceId }
        notifiedTamperDeviceIds.remove(deviceId)
        viewModelScope.launch {
            store.saveDevices(updated)
            _uiState.update { state ->
                val remainingHeartbeats = state.heartbeatsByToken - target.policyToken
                state.copy(
                    selectedDeviceId = updated.firstOrNull()?.id,
                    heartbeatsByToken = remainingHeartbeats,
                    tamperAlerts = evaluateTamperAlerts(updated, remainingHeartbeats),
                    bannerMessage = "Deleted ${target.customerName} (${target.activationKey})."
                )
            }
            if (auth?.currentUser?.uid?.isNotBlank() == true) {
                runCloudMutation(
                    successBanner = "Deleted ${target.customerName} from Cloud."
                ) {
                    repository.deleteDeviceAtomic(target)
                }
            }
        }
    }

    fun deleteReleasedDevice(deviceId: String) {
        deleteDevice(deviceId)
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    private fun persistUpdatedDevice(
        updatedDevice: FinancedDeviceRecord,
        banner: String,
        afterLocalSave: suspend () -> Unit = {}
    ) {
        val newList = _uiState.value.devices.map {
            if (it.id == updatedDevice.id) updatedDevice else it
        }
        viewModelScope.launch {
            store.saveDevices(newList)
            _uiState.update {
                it.copy(
                    selectedDeviceId = updatedDevice.id,
                    bannerMessage = banner
                )
            }
            afterLocalSave()
        }
    }

    private suspend fun ensureProfileExistsInCloud(
        uid: String,
        profile: RetailerProfile
    ) {
        if (profileSyncedForUid == uid) return
        val remote = repository.fetchRetailerProfile(sys.packageName, sys.apkSignatureSha256UrlSafe).getOrNull()
        if (remote == null) {
            repository.upsertRetailerProfile(profile, isCreate = true)
                .onSuccess {
                    profileSyncedForUid = uid
                    _uiState.update {
                        it.copy(cloudAccount = it.cloudAccount.copy(profileSyncedToCloud = true))
                    }
                }
        } else {
            profileSyncedForUid = uid
            _uiState.update {
                it.copy(cloudAccount = it.cloudAccount.copy(profileSyncedToCloud = true))
            }
        }
    }

    private suspend fun runCloudMutation(
        successBanner: String,
        block: suspend () -> Result<Unit>
    ) {
        _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
        block().fold(
            onFailure = { error ->
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = error.localizedMessage ?: "Cloud sync failed.",
                        bannerMessage = "Updated locally; Cloud sync failed: ${error.localizedMessage ?: "Permission or network error"}"
                    )
                }
            },
            onSuccess = {
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = null,
                        bannerMessage = successBanner
                    )
                }
            }
        )
    }

    private fun FirebaseUser?.toAccountState(synced: Boolean = false): CloudAccountState {
        if (this == null) return CloudAccountState()
        return CloudAccountState(
            uid = uid,
            email = email.orEmpty(),
            displayName = displayName.orEmpty(),
            profileSyncedToCloud = synced
        )
    }

    companion object {
        private const val TAG = "RetailerVM"
    }
}
