package com.example.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.DevicePolicy
import com.example.data.DpcConnectionConfig
import com.example.data.KistGuardDefaults
import com.example.data.KistGuardStore
import com.example.data.KistGuardValidators
import com.example.data.PolicyFetchResult
import com.example.data.PolicyStatus
import com.example.data.SyncAuditEntry
import com.example.data.ensureFirebaseInitialized
import com.example.dpc.DpcSystemStatus
import com.example.dpc.KistGuardPolicyEnforcer
import com.example.dpc.PolicySyncCoordinator
import com.example.dpc.PolicySyncJobService
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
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

data class KistGuardUiState(
    val isInitialized: Boolean = false,
    val config: DpcConnectionConfig = DpcConnectionConfig(),
    val policy: DevicePolicy? = null,
    val systemStatus: DpcSystemStatus? = null,
    val lastSyncMillis: Long = 0L,
    val lastSyncError: String? = null,
    val lastRawJson: String = "",
    val auditEntries: List<SyncAuditEntry> = emptyList(),
    val isSyncing: Boolean = false,
    val isEnrolling: Boolean = false,
    val enrollError: String? = null,
    val feedbackBanner: String? = null
) {
    val isEnrolled: Boolean
        get() = config.isConfigured
}

class KistGuardViewModel(application: Application) : AndroidViewModel(application) {
    private val store = KistGuardStore(application)
    private val enforcer = KistGuardPolicyEnforcer(application)
    private val coordinator = PolicySyncCoordinator(application, store = store, enforcer = enforcer)

    private val _uiState = MutableStateFlow(
        KistGuardUiState(systemStatus = enforcer.getSystemStatus())
    )
    val uiState: StateFlow<KistGuardUiState> = _uiState.asStateFlow()

    private var policyObserverJob: Job? = null
    private var observedToken: String = ""

    init {
        viewModelScope.launch {
            store.stateFlow.collect { stored ->
                _uiState.update { current ->
                    current.copy(
                        isInitialized = true,
                        config = stored.config,
                        policy = stored.cachedPolicy,
                        lastSyncMillis = stored.lastSyncMillis,
                        lastSyncError = stored.lastSyncError,
                        lastRawJson = stored.lastRawJson,
                        auditEntries = stored.auditEntries,
                        systemStatus = enforcer.getSystemStatus()
                    )
                }
                ensureRealtimePolicyObserver(stored.config.policyToken)
            }
        }

        // Foreground live policy & offline due-date watchdog loop (every 15 seconds while enrolled)
        viewModelScope.launch {
            while (isActive) {
                delay(KistGuardDefaults.POLL_INTERVAL_MS)
                val current = _uiState.value
                if (current.isEnrolled && !current.isSyncing && !current.isEnrolling) {
                    coordinator.enforceOfflineDueDateIfNeeded(launchLockIfNeeded = true)
                    syncNow(launchLockIfNeeded = true, silent = true)
                }
            }
        }
    }

    private fun ensureRealtimePolicyObserver(rawToken: String) {
        val token = rawToken.trim()
        if (!KistGuardValidators.isValidPolicyToken(token)) {
            observedToken = ""
            policyObserverJob?.cancel()
            policyObserverJob = null
            return
        }
        if (token == observedToken && policyObserverJob?.isActive == true) return
        val app = getApplication<Application>()
        if (!ensureFirebaseInitialized(app)) return
        val db = runCatching {
            FirebaseFirestore.getInstance(app.getString(R.string.firestore_database_id))
        }.getOrNull() ?: return

        observedToken = token
        policyObserverJob?.cancel()
        policyObserverJob = viewModelScope.launch {
            db.collection("devicePolicies")
                .document(token)
                .snapshots()
                .catch { error ->
                    if (error is CancellationException) throw error
                }
                .collect { snapshot ->
                    if (snapshot.exists()) {
                        val current = _uiState.value
                        val remoteVersion = (snapshot.get("commandVersion") as? Number)?.toInt() ?: 0
                        val remoteStatus = PolicyStatus.fromRaw(snapshot.getString("policyStatus"))
                        val localPolicy = current.policy
                        if (localPolicy == null ||
                            remoteVersion != localPolicy.commandVersion ||
                            remoteStatus != localPolicy.policyStatus
                        ) {
                            coordinator.syncNow(launchLockIfNeeded = true)
                        }
                    }
                }
        }
    }

    override fun onCleared() {
        super.onCleared()
        policyObserverJob?.cancel()
    }

    fun refreshSystemStatus() {
        _uiState.update { it.copy(systemStatus = enforcer.getSystemStatus()) }
    }

    fun enrollDevice(
        rawTokenOrPayload: String,
        projectIdInput: String,
        databaseIdInput: String
    ) {
        val parsed = KistGuardValidators.parseProvisioningInput(rawTokenOrPayload)
        if (parsed == null) {
            _uiState.update {
                it.copy(
                    enrollError = "Enter a valid 24–64 char policyToken, Firestore policy URL, or Android Enterprise QR Provisioning JSON."
                )
            }
            return
        }

        val resolvedProjectId = (parsed.projectId ?: projectIdInput).trim()
            .ifBlank { KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID }
        val resolvedDatabaseId = (parsed.databaseId ?: databaseIdInput).trim()
            .ifBlank { KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID }

        if (!KistGuardValidators.isValidFirebaseId(resolvedProjectId) ||
            !KistGuardValidators.isValidFirebaseId(resolvedDatabaseId)
        ) {
            _uiState.update {
                it.copy(enrollError = "Invalid Firebase Project ID or Firestore Database ID.")
            }
            return
        }

        val config = DpcConnectionConfig(
            projectId = resolvedProjectId,
            databaseId = resolvedDatabaseId,
            policyToken = parsed.policyToken,
            frpAccountIds = parsed.frpAccountIds.orEmpty()
        )

        viewModelScope.launch {
            _uiState.update { it.copy(isEnrolling = true, enrollError = null) }
            when (val result = coordinator.verifyAndEnroll(config)) {
                is PolicyFetchResult.Success -> {
                    _uiState.update {
                        it.copy(
                            isEnrolling = false,
                            enrollError = null,
                            feedbackBanner = "Device linked to ${result.policy.shopName.ifBlank { "KistGuard" }} (${result.policy.activationKey}).",
                            systemStatus = enforcer.getSystemStatus()
                        )
                    }
                }

                is PolicyFetchResult.NotFound -> {
                    _uiState.update {
                        it.copy(isEnrolling = false, enrollError = result.message)
                    }
                }

                is PolicyFetchResult.Error -> {
                    _uiState.update {
                        it.copy(isEnrolling = false, enrollError = result.message)
                    }
                }
            }
        }
    }

    fun syncNow(launchLockIfNeeded: Boolean = true, silent: Boolean = false) {
        viewModelScope.launch {
            _uiState.update { it.copy(isSyncing = true) }
            val result = coordinator.syncNow(launchLockIfNeeded = launchLockIfNeeded)
            _uiState.update { current ->
                val banner = if (silent) {
                    current.feedbackBanner
                } else {
                    when (result) {
                        is PolicyFetchResult.Success ->
                            "Policy synced (v${result.policy.commandVersion} · ${result.policy.policyStatus.rawValue.uppercase()})"
                        is PolicyFetchResult.NotFound -> result.message
                        is PolicyFetchResult.Error -> result.message
                    }
                }
                current.copy(
                    isSyncing = false,
                    feedbackBanner = banner,
                    systemStatus = enforcer.getSystemStatus()
                )
            }
        }
    }

    fun unlockOfflineWithPin(pin: String, onResult: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val res = coordinator.unlockWithOfflineCode(pin)
            res.onSuccess { unlocked ->
                _uiState.update {
                    it.copy(
                        feedbackBanner = "Unlocked offline! Next EMI due ${unlocked.nextDueDate}.",
                        systemStatus = enforcer.getSystemStatus()
                    )
                }
                onResult(null)
            }.onFailure { err ->
                onResult(err.localizedMessage ?: "Invalid Offline Unlock PIN.")
            }
        }
    }

    fun lockOfflineWithPin(pin: String, onResult: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val res = coordinator.lockWithOfflineCode(pin)
            res.onSuccess {
                _uiState.update {
                    it.copy(
                        feedbackBanner = "Device locked offline via Retailer PIN.",
                        systemStatus = enforcer.getSystemStatus()
                    )
                }
                onResult(null)
            }.onFailure { err ->
                onResult(err.localizedMessage ?: "Invalid Offline Lock PIN.")
            }
        }
    }

    fun runOfflineDueDateCheck() {
        viewModelScope.launch {
            val triggered = coordinator.enforceOfflineDueDateIfNeeded(launchLockIfNeeded = true)
            _uiState.update {
                it.copy(
                    feedbackBanner = if (triggered) {
                        "EMI due date passed — Offline Auto-Lock triggered."
                    } else {
                        "Offline watchdog checked: EMI not past due date."
                    },
                    systemStatus = enforcer.getSystemStatus()
                )
            }
        }
    }

    fun applyFrpSettings(frpAccountIdsRaw: String, onError: (String?) -> Unit = {}) {
        viewModelScope.launch {
            val res = coordinator.updateAndApplyFrp(frpAccountIdsRaw)
            res.onSuccess { count ->
                val isOwner = enforcer.isDeviceOwner()
                val msg = when {
                    count == 0 -> "Enterprise FRP cleared."
                    isOwner -> "Enterprise FRP enabled on this phone ($count Google ID)."
                    else -> "FRP IDs saved (activates when Device Owner is enabled)."
                }
                _uiState.update {
                    it.copy(
                        feedbackBanner = msg,
                        systemStatus = enforcer.getSystemStatus()
                    )
                }
                onError(null)
            }.onFailure { err ->
                onError(err.localizedMessage ?: "Invalid FRP Google User ID.")
            }
        }
    }

    fun releaseNocAndUnlink() {
        viewModelScope.launch {
            val policy = _uiState.value.policy
            val isOwner = enforcer.isDeviceOwner()
            if (isOwner && policy != null && policy.policyStatus != PolicyStatus.RELEASED) {
                _uiState.update {
                    it.copy(
                        feedbackBanner = "Cannot release Device Owner until retailer issues NOC Release in KistGuard Console."
                    )
                }
                return@launch
            }

            val releaseResult = enforcer.releaseDeviceOwnerNoc()
            PolicySyncJobService.cancelSync(getApplication())
            com.example.dpc.OfflineLockCheckJobService.cancelOfflineWatchdog(getApplication())
            store.appendAuditEntry(
                eventType = "NOC_UNLINKED",
                summary = releaseResult.getOrElse { it.localizedMessage ?: "Unlinked device." },
                commandVersion = policy?.commandVersion ?: 0,
                policyStatus = PolicyStatus.RELEASED.rawValue
            )
            store.clearEnrollment()
            _uiState.update {
                it.copy(
                    feedbackBanner = releaseResult.getOrElse { "Device unlinked from KistGuard." },
                    systemStatus = enforcer.getSystemStatus()
                )
            }
        }
    }

    fun launchLockScreen(preview: Boolean) {
        enforcer.launchLockScreen(isPreview = preview)
    }

    fun clearFeedback() {
        _uiState.update { it.copy(feedbackBanner = null) }
    }

    fun clearEnrollError() {
        _uiState.update { it.copy(enrollError = null) }
    }
}
