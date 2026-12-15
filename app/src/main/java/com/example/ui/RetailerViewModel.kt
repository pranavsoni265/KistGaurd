package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.EmiPaymentRecord
import com.example.data.EnrollmentStatus
import com.example.data.FinancedDeviceRecord
import com.example.data.PaymentMethod
import com.example.data.PolicyStatus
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
    val bannerMessage: String? = null
) {
    val selectedDevice: FinancedDeviceRecord?
        get() = devices.firstOrNull { it.id == selectedDeviceId } ?: devices.firstOrNull()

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
                        selectedDeviceId = resolvedSelected
                    )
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

    fun saveShopProfile(updated: RetailerProfile) {
        viewModelScope.launch {
            store.saveProfile(updated)
            _uiState.update { it.copy(bannerMessage = "Shop settings & DPC defaults saved.") }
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
            _uiState.update { it.copy(bannerMessage = "QR APK download URL updated.") }
        }
        return null
    }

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
            nextDueDate = nextDueDate.ifBlank { RetailerGenerators.defaultNextMonthDate() },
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
            commandVersion = 2,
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
                    bannerMessage = "Demo handset ready (${demo.activationKey}). Try Lock / Reminder / Unlock in Live Demo!"
                )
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
                commands = listOf(
                    RetailerDeviceCommandRecord(
                        id = RetailerGenerators.generateId("cmd"),
                        commandType = commandType,
                        message = msg,
                        issuedAtMillis = now
                    )
                ) + current.commands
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
                commands = listOf(
                    RetailerDeviceCommandRecord(
                        id = RetailerGenerators.generateId("cmd"),
                        commandType = commandType,
                        message = msg,
                        issuedAtMillis = now
                    )
                ) + current.commands
            )
        }

        persistUpdatedDevice(updatedDevice, "Command sent: ${commandType.label} (v${updatedDevice.commandVersion})")
        KistGuardNotificationHelper(getApplication()).showPolicyNotification(
            policy = updatedDevice.toDevicePolicy(_uiState.value.profile),
            previousStatus = current.policyStatus
        )
    }

    fun markDeviceEnrolled(deviceId: String) {
        val current = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        if (current.enrollmentStatus == EnrollmentStatus.RELEASED) return
        val now = System.currentTimeMillis()
        val updated = current.copy(
            enrollmentStatus = EnrollmentStatus.ENROLLED,
            updatedAtMillis = now,
            commands = listOf(
                RetailerDeviceCommandRecord(
                    id = RetailerGenerators.generateId("cmd"),
                    commandType = RetailerCommandType.DEVICE_ENROLLED,
                    message = "Customer handset verified & Device Owner active.",
                    issuedAtMillis = now
                )
            ) + current.commands
        )
        persistUpdatedDevice(updated, "Marked ${current.activationKey} as Enrolled.")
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
        val updated = current.copy(
            disableFactoryReset = disableFactoryReset,
            disableSafeBoot = disableSafeBoot,
            disableUsbTransfer = disableUsbTransfer,
            disableUninstall = disableUninstall,
            commandVersion = current.commandVersion + 1,
            updatedAtMillis = now,
            commands = listOf(
                RetailerDeviceCommandRecord(
                    id = RetailerGenerators.generateId("cmd"),
                    commandType = RetailerCommandType.UPDATE_RESTRICTIONS,
                    message = "Updated DPC hardware restrictions (v${current.commandVersion + 1}).",
                    issuedAtMillis = now
                )
            ) + current.commands
        )
        persistUpdatedDevice(updated, "Hardware restrictions updated (v${updated.commandVersion}).")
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

        val extraCommand = if (shouldUnlock) {
            listOf(
                RetailerDeviceCommandRecord(
                    id = RetailerGenerators.generateId("cmd"),
                    commandType = RetailerCommandType.UNLOCK_DEVICE,
                    message = "Auto-unlocked after EMI #$nextInstallment payment (${method.label}).",
                    issuedAtMillis = now
                )
            )
        } else {
            emptyList()
        }

        val updated = current.copy(
            paidInstallments = nextInstallment,
            remainingAmount = newRemaining,
            nextDueDate = newNextDate,
            policyStatus = newStatus,
            commandVersion = current.commandVersion + if (shouldUnlock) 1 else 0,
            updatedAtMillis = now,
            payments = listOf(payment) + current.payments,
            commands = extraCommand + current.commands
        )
        persistUpdatedDevice(
            updated,
            "Recorded EMI #$nextInstallment (₹${amount.toInt()})${if (shouldUnlock) " · Device Unlocked!" else ""}"
        )
        if (shouldUnlock) {
            KistGuardNotificationHelper(getApplication()).showPolicyNotification(
                policy = updated.toDevicePolicy(_uiState.value.profile),
                previousStatus = current.policyStatus
            )
        }
        return null
    }

    fun deleteReleasedDevice(deviceId: String) {
        val updated = _uiState.value.devices.filterNot { it.id == deviceId }
        viewModelScope.launch {
            store.saveDevices(updated)
            _uiState.update {
                it.copy(
                    selectedDeviceId = updated.firstOrNull()?.id,
                    bannerMessage = "Removed device record."
                )
            }
        }
    }

    fun clearBanner() {
        _uiState.update { it.copy(bannerMessage = null) }
    }

    private fun persistUpdatedDevice(updatedDevice: FinancedDeviceRecord, banner: String) {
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
        }
    }
}
