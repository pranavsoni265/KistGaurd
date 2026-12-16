package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.CloudResult
import com.example.data.EmiPaymentRecord
import com.example.data.EnrollmentStatus
import com.example.data.FinancedDeviceRecord
import com.example.data.PaymentMethod
import com.example.data.PolicyStatus
import com.example.data.RetailerCloudApi
import com.example.data.RetailerCloudSession
import com.example.data.RetailerCommandType
import com.example.data.RetailerDeviceCommandRecord
import com.example.data.RetailerGenerators
import com.example.data.RetailerProfile
import com.example.data.RetailerStore
import com.example.dpc.KistGuardNotificationHelper
import com.example.dpc.KistGuardPolicyEnforcer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

enum class AppMode {
    RETAILER,
    CUSTOMER_DPC
}

data class RetailerUiState(
    val profile: RetailerProfile = RetailerProfile(),
    val devices: List<FinancedDeviceRecord> = emptyList(),
    val selectedDeviceId: String? = null,
    val searchQuery: String = "",
    val statusFilter: PolicyStatus? = null,
    val bannerMessage: String? = null,
    val cloudSession: RetailerCloudSession = RetailerCloudSession(),
    val isCloudBusy: Boolean = false,
    val cloudError: String? = null
) {
    val selectedDevice: FinancedDeviceRecord?
        get() = devices.firstOrNull { it.id == selectedDeviceId } ?: devices.firstOrNull()

    val isCloudSyncActive: Boolean get() = cloudSession.isVerifiedCloudReady
    val hasUnverifiedEmail: Boolean get() = cloudSession.isSignedIn && !cloudSession.emailVerified

    val totalCount: Int get() = devices.size
    val activeCount: Int get() = devices.count { it.policyStatus == PolicyStatus.ACTIVE }
    val warningCount: Int get() = devices.count { it.policyStatus == PolicyStatus.WARNING }
    val lockedCount: Int get() = devices.count { it.policyStatus == PolicyStatus.LOCKED }
    val releasedCount: Int get() = devices.count { it.policyStatus == PolicyStatus.RELEASED }
    val totalPendingPortfolio: Double get() = devices.sumOf { it.remainingAmount }
}

class RetailerViewModel(application: Application) : AndroidViewModel(application) {
    private val enforcer = KistGuardPolicyEnforcer(application)
    private val sys = enforcer.getSystemStatus()
    private val store = RetailerStore(
        context = application,
        defaultPackageName = sys.packageName,
        defaultChecksum = sys.apkSignatureSha256UrlSafe
    )
    private val cloudApi = RetailerCloudApi()

    private val _appMode = MutableStateFlow(AppMode.RETAILER)
    val appMode: StateFlow<AppMode> = _appMode.asStateFlow()

    private val _uiState = MutableStateFlow(
        RetailerUiState(
            profile = RetailerProfile(
                dpcPackageName = sys.packageName,
                dpcChecksumSha256 = sys.apkSignatureSha256UrlSafe
            )
        )
    )
    val uiState: StateFlow<RetailerUiState> = _uiState.asStateFlow()

    init {
        viewModelScope.launch {
            var didAutoSync = false
            store.stateFlow.collect { stored ->
                _appMode.value = if (stored.activeMode == "CUSTOMER_DPC") {
                    AppMode.CUSTOMER_DPC
                } else {
                    AppMode.RETAILER
                }
                _uiState.update { current ->
                    val resolvedSelected = current.selectedDeviceId
                        ?.takeIf { id -> stored.devices.any { it.id == id } }
                        ?: stored.devices.firstOrNull()?.id
                    current.copy(
                        profile = stored.profile,
                        devices = stored.devices,
                        selectedDeviceId = resolvedSelected,
                        cloudSession = stored.cloudSession
                    )
                }
                if (!didAutoSync && stored.cloudSession.isVerifiedCloudReady) {
                    didAutoSync = true
                    syncFromCloud(quiet = true)
                }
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

    // --- Firebase Cloud Auth & Sync ---

    fun signInCloud(apiKey: String, email: String, password: String) {
        val cleanKey = apiKey.trim().ifBlank { _uiState.value.cloudSession.webApiKey.trim() }
        val cleanEmail = email.trim()
        if (cleanKey.isBlank()) {
            _uiState.update { it.copy(cloudError = "Enter your Firebase Web API Key (from Project Settings).") }
            return
        }
        if (!cleanEmail.contains("@") || cleanEmail.length < 5) {
            _uiState.update { it.copy(cloudError = "Enter a valid retailer email address.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(cloudError = "Password must be at least 6 characters.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
            when (val res = cloudApi.signInWithEmailPassword(cleanKey, cleanEmail, password)) {
                is CloudResult.Error -> {
                    _uiState.update { it.copy(isCloudBusy = false, cloudError = res.message) }
                }

                is CloudResult.Success -> {
                    val session = res.data
                    store.saveCloudSession(session)
                    if (session.emailVerified) {
                        syncFromCloudInternal(session, quiet = false)
                    } else {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                bannerMessage = "Signed in. Verify ${session.email} from your inbox, then tap Refresh."
                            )
                        }
                    }
                }
            }
        }
    }

    fun signUpCloud(apiKey: String, email: String, password: String) {
        val cleanKey = apiKey.trim().ifBlank { _uiState.value.cloudSession.webApiKey.trim() }
        val cleanEmail = email.trim()
        if (cleanKey.isBlank()) {
            _uiState.update { it.copy(cloudError = "Enter your Firebase Web API Key (from Project Settings).") }
            return
        }
        if (!cleanEmail.contains("@") || cleanEmail.length < 5) {
            _uiState.update { it.copy(cloudError = "Enter a valid retailer email address.") }
            return
        }
        if (password.length < 6) {
            _uiState.update { it.copy(cloudError = "Password must be at least 6 characters.") }
            return
        }

        viewModelScope.launch {
            _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
            when (val res = cloudApi.signUpWithEmailPassword(cleanKey, cleanEmail, password)) {
                is CloudResult.Error -> {
                    _uiState.update { it.copy(isCloudBusy = false, cloudError = res.message) }
                }

                is CloudResult.Success -> {
                    store.saveCloudSession(res.data)
                    _uiState.update {
                        it.copy(
                            isCloudBusy = false,
                            bannerMessage = "Verification link sent to ${res.data.email}. Verify inbox, then tap Refresh."
                        )
                    }
                }
            }
        }
    }

    fun resendVerificationEmail() {
        val currentSession = _uiState.value.cloudSession
        if (!currentSession.isSignedIn) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
            when (val fresh = cloudApi.ensureFreshSession(currentSession)) {
                is CloudResult.Error -> {
                    _uiState.update { it.copy(isCloudBusy = false, cloudError = fresh.message) }
                }

                is CloudResult.Success -> {
                    store.saveCloudSession(fresh.data)
                    when (val sent = cloudApi.sendVerificationEmail(fresh.data.webApiKey, fresh.data.idToken)) {
                        is CloudResult.Error -> {
                            _uiState.update { it.copy(isCloudBusy = false, cloudError = sent.message) }
                        }

                        is CloudResult.Success -> {
                            _uiState.update {
                                it.copy(
                                    isCloudBusy = false,
                                    bannerMessage = "Verification email resent to ${fresh.data.email}."
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    fun refreshCloudSessionAndSync() {
        val currentSession = _uiState.value.cloudSession
        if (!currentSession.isSignedIn) return
        viewModelScope.launch {
            _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
            when (val fresh = cloudApi.ensureFreshSession(currentSession)) {
                is CloudResult.Error -> {
                    _uiState.update { it.copy(isCloudBusy = false, cloudError = fresh.message) }
                }

                is CloudResult.Success -> {
                    store.saveCloudSession(fresh.data)
                    if (fresh.data.emailVerified) {
                        syncFromCloudInternal(fresh.data, quiet = false)
                    } else {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = "Email still unverified. Click the Firebase link in your email and tap Refresh."
                            )
                        }
                    }
                }
            }
        }
    }

    fun syncFromCloud(quiet: Boolean = false) {
        val currentSession = _uiState.value.cloudSession
        if (!currentSession.isVerifiedCloudReady) return
        viewModelScope.launch {
            if (!quiet) {
                _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
            }
            when (val fresh = cloudApi.ensureFreshSession(currentSession)) {
                is CloudResult.Error -> {
                    _uiState.update {
                        it.copy(
                            isCloudBusy = false,
                            cloudError = fresh.message,
                            bannerMessage = if (!quiet) fresh.message else it.bannerMessage
                        )
                    }
                }

                is CloudResult.Success -> {
                    store.saveCloudSession(fresh.data)
                    if (fresh.data.emailVerified) {
                        syncFromCloudInternal(fresh.data, quiet = quiet)
                    } else {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = "Email verification required before syncing."
                            )
                        }
                    }
                }
            }
        }
    }

    private suspend fun syncFromCloudInternal(session: RetailerCloudSession, quiet: Boolean) {
        var activeSession = session
        when (val profileRes = cloudApi.fetchRetailerProfile(
            session = activeSession,
            fallbackPkg = sys.packageName,
            fallbackChecksum = sys.apkSignatureSha256UrlSafe
        )) {
            is CloudResult.Error -> {
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = profileRes.message,
                        bannerMessage = if (!quiet) profileRes.message else it.bannerMessage
                    )
                }
                return
            }

            is CloudResult.Success -> {
                val remoteProfile = profileRes.data
                if (remoteProfile == null) {
                    val localProfile = _uiState.value.profile
                    when (val createRes = cloudApi.upsertRetailerProfile(activeSession, localProfile, isCreate = true)) {
                        is CloudResult.Error -> {
                            _uiState.update {
                                it.copy(
                                    isCloudBusy = false,
                                    cloudError = createRes.message,
                                    bannerMessage = if (!quiet) createRes.message else it.bannerMessage
                                )
                            }
                            return
                        }

                        is CloudResult.Success -> {
                            activeSession = activeSession.copy(profileSyncedToCloud = true)
                            store.saveCloudSession(activeSession)
                        }
                    }
                } else {
                    val mergedProfile = remoteProfile.copy(
                        frpAccountIds = _uiState.value.profile.frpAccountIds
                    )
                    store.saveProfile(mergedProfile)
                    activeSession = activeSession.copy(profileSyncedToCloud = true)
                    store.saveCloudSession(activeSession)
                }
            }
        }

        when (val devicesRes = cloudApi.fetchDevicesByOwner(activeSession)) {
            is CloudResult.Error -> {
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = devicesRes.message,
                        bannerMessage = if (!quiet) devicesRes.message else it.bannerMessage
                    )
                }
            }

            is CloudResult.Success -> {
                store.saveDevices(devicesRes.data)
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = null,
                        bannerMessage = if (!quiet) {
                            "Cloud synced (${devicesRes.data.size} phone${if (devicesRes.data.size == 1) "" else "s"})."
                        } else {
                            it.bannerMessage
                        }
                    )
                }
            }
        }
    }

    fun signOutCloud() {
        viewModelScope.launch {
            store.clearCloudSession(keepApiKey = true)
            _uiState.update {
                it.copy(
                    isCloudBusy = false,
                    cloudError = null,
                    bannerMessage = "Signed out of Cloud Sync. Local mode active."
                )
            }
        }
    }

    // --- Profile & Settings ---

    fun saveShopProfile(updated: RetailerProfile) {
        viewModelScope.launch {
            store.saveProfile(updated)
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                syncProfileToCloud(session, updated, successMsg = "Shop settings saved & synced to Cloud.")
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
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                syncProfileToCloud(session, updated, successMsg = "QR APK download URL updated & synced.")
            } else {
                _uiState.update { it.copy(bannerMessage = "QR APK download URL updated.") }
            }
        }
        return null
    }

    private suspend fun syncProfileToCloud(
        session: RetailerCloudSession,
        profile: RetailerProfile,
        successMsg: String
    ) {
        _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
        when (val fresh = cloudApi.ensureFreshSession(session)) {
            is CloudResult.Error -> {
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = fresh.message,
                        bannerMessage = "Saved locally; cloud error: ${fresh.message}"
                    )
                }
            }

            is CloudResult.Success -> {
                var active = fresh.data
                val existingRemote = if (!active.profileSyncedToCloud) {
                    when (val fetched = cloudApi.fetchRetailerProfile(active, sys.packageName, sys.apkSignatureSha256UrlSafe)) {
                        is CloudResult.Success -> fetched.data
                        is CloudResult.Error -> {
                            _uiState.update {
                                it.copy(
                                    isCloudBusy = false,
                                    cloudError = fetched.message,
                                    bannerMessage = "Saved locally; cloud error: ${fetched.message}"
                                )
                            }
                            return
                        }
                    }
                } else {
                    profile
                }
                val isCreate = existingRemote == null
                when (val res = cloudApi.upsertRetailerProfile(active, profile, isCreate = isCreate)) {
                    is CloudResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = res.message,
                                bannerMessage = "Saved locally; cloud error: ${res.message}"
                            )
                        }
                    }

                    is CloudResult.Success -> {
                        active = active.copy(profileSyncedToCloud = true)
                        store.saveCloudSession(active)
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = null,
                                bannerMessage = successMsg
                            )
                        }
                    }
                }
            }
        }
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
            policyStatus = PolicyStatus.ACTIVE,
            enrollmentStatus = EnrollmentStatus.PENDING,
            lockTitle = profile.defaultLockTitle,
            lockMessage = profile.defaultLockMessage,
            commandVersion = 1,
            createdAtMillis = now,
            updatedAtMillis = now,
            commands = listOf(
                RetailerDeviceCommandRecord(
                    id = RetailerGenerators.generateId("cmd"),
                    commandType = RetailerCommandType.ENROLL_KEY_CREATED,
                    message = "Generated Activation Key $key & Provisioning QR.",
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

            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                runCloudMutation(
                    session = session,
                    successBanner = "Registered & synced to Cloud (${newDevice.activationKey})."
                ) { fresh ->
                    ensureProfileExistsInCloud(fresh, profile)
                    cloudApi.createDeviceAtomic(fresh, profile, newDevice)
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
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                runCloudMutation(
                    session = session,
                    successBanner = "Demo device synced to Cloud (${demo.activationKey})."
                ) { fresh ->
                    ensureProfileExistsInCloud(fresh, profile)
                    cloudApi.createDeviceAtomic(fresh, profile, demo)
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
        val msg = customMessage?.trim()?.takeIf { it.isNotEmpty() } ?: when (newStatus) {
            PolicyStatus.LOCKED -> _uiState.value.profile.defaultLockMessage
            PolicyStatus.WARNING -> "Your EMI of ₹${current.monthlyEmi.toInt()} is due on ${current.nextDueDate}. Please pay on time to avoid device lock."
            PolicyStatus.ACTIVE -> "Payment confirmed. Full device access restored."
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
                enrollmentStatus = if (current.enrollmentStatus == EnrollmentStatus.PENDING) {
                    EnrollmentStatus.ENROLLED
                } else {
                    current.enrollmentStatus
                },
                lockTitle = title,
                lockMessage = msg,
                commandVersion = current.commandVersion + 1,
                updatedAtMillis = now,
                commands = listOf(cmdRecord) + current.commands
            )
        }

        val profile = _uiState.value.profile
        persistUpdatedDevice(updatedDevice, "Command sent: ${commandType.label} (v${updatedDevice.commandVersion})") {
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                runCloudMutation(
                    session = session,
                    successBanner = "Cloud synced: ${commandType.label} (v${updatedDevice.commandVersion})"
                ) { fresh ->
                    if (newStatus == PolicyStatus.RELEASED) {
                        cloudApi.releaseNocAtomic(fresh, profile, updatedDevice, cmdRecord)
                    } else {
                        cloudApi.updateDeviceStatusAtomic(fresh, profile, updatedDevice, cmdRecord)
                    }
                }
            }
        }
        KistGuardNotificationHelper(getApplication()).showPolicyNotification(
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
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                runCloudMutation(
                    session = session,
                    successBanner = "Enrolled status synced to Cloud (${current.activationKey})."
                ) { fresh ->
                    cloudApi.updateDeviceStatusAtomic(fresh, profile, updated, cmdRecord)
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
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                runCloudMutation(
                    session = session,
                    successBanner = "Restrictions synced to Cloud (v${updated.commandVersion})."
                ) { fresh ->
                    cloudApi.updateRestrictionsAtomic(fresh, profile, updated, cmdRecord)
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
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady) {
                runCloudMutation(
                    session = session,
                    successBanner = "Cloud synced: $msg"
                ) { fresh ->
                    cloudApi.recordPaymentAtomic(fresh, profile, updated, payment, unlockCmd)
                }
            }
        }
        if (shouldUnlock) {
            KistGuardNotificationHelper(getApplication()).showPolicyNotification(
                policy = updated.toDevicePolicy(profile),
                previousStatus = current.policyStatus
            )
        }
        return null
    }

    fun deleteReleasedDevice(deviceId: String) {
        val target = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        val updated = _uiState.value.devices.filterNot { it.id == deviceId }
        viewModelScope.launch {
            store.saveDevices(updated)
            _uiState.update {
                it.copy(
                    selectedDeviceId = updated.firstOrNull()?.id,
                    bannerMessage = "Removed device record."
                )
            }
            val session = _uiState.value.cloudSession
            if (session.isVerifiedCloudReady && target.policyStatus == PolicyStatus.RELEASED) {
                runCloudMutation(
                    session = session,
                    successBanner = "Removed NOC record from Cloud."
                ) { fresh ->
                    cloudApi.deleteReleasedDeviceAtomic(fresh, target)
                }
            }
        }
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
        session: RetailerCloudSession,
        profile: RetailerProfile
    ) {
        if (session.profileSyncedToCloud) return
        val remote = cloudApi.fetchRetailerProfile(session, sys.packageName, sys.apkSignatureSha256UrlSafe)
        if (remote is CloudResult.Success && remote.data == null) {
            val res = cloudApi.upsertRetailerProfile(session, profile, isCreate = true)
            if (res is CloudResult.Success) {
                store.saveCloudSession(session.copy(profileSyncedToCloud = true))
            }
        } else if (remote is CloudResult.Success && remote.data != null) {
            store.saveCloudSession(session.copy(profileSyncedToCloud = true))
        }
    }

    private suspend fun runCloudMutation(
        session: RetailerCloudSession,
        successBanner: String,
        block: suspend (RetailerCloudSession) -> CloudResult<Unit>
    ) {
        _uiState.update { it.copy(isCloudBusy = true, cloudError = null) }
        when (val fresh = cloudApi.ensureFreshSession(session)) {
            is CloudResult.Error -> {
                _uiState.update {
                    it.copy(
                        isCloudBusy = false,
                        cloudError = fresh.message,
                        bannerMessage = "Updated locally; Cloud error: ${fresh.message}"
                    )
                }
            }

            is CloudResult.Success -> {
                store.saveCloudSession(fresh.data)
                if (!fresh.data.emailVerified) {
                    _uiState.update {
                        it.copy(
                            isCloudBusy = false,
                            cloudError = "Email verification required for cloud sync."
                        )
                    }
                    return
                }
                when (val res = block(fresh.data)) {
                    is CloudResult.Error -> {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = res.message,
                                bannerMessage = "Updated locally; Cloud sync failed: ${res.message}"
                            )
                        }
                    }

                    is CloudResult.Success -> {
                        _uiState.update {
                            it.copy(
                                isCloudBusy = false,
                                cloudError = null,
                                bannerMessage = successBanner
                            )
                        }
                    }
                }
            }
        }
    }
}
