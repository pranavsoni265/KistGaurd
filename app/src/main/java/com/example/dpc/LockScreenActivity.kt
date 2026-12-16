package com.example.dpc

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.DevicePolicy
import com.example.data.KistGuardStore
import com.example.data.KistGuardValidators
import com.example.data.PolicyFetchResult
import com.example.data.PolicyStatus
import com.example.data.ensureFirebaseInitialized
import com.example.ui.theme.Crimson400
import com.example.ui.theme.Crimson600
import com.example.ui.theme.Emerald400
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.KistGuardTheme
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.theme.Slate300
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.snapshots
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.text.NumberFormat
import java.util.Locale

class LockScreenActivity : ComponentActivity() {

    private lateinit var enforcer: KistGuardPolicyEnforcer
    private lateinit var store: KistGuardStore
    private lateinit var coordinator: PolicySyncCoordinator
    private var isPreviewMode: Boolean = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        enforcer = KistGuardPolicyEnforcer(this)
        store = KistGuardStore(this)
        coordinator = PolicySyncCoordinator(this, store = store, enforcer = enforcer)
        isPreviewMode = intent.getBooleanExtra(EXTRA_PREVIEW_MODE, false)
        val previewPolicyJson = intent.getStringExtra(EXTRA_PREVIEW_POLICY_JSON)
        val initialPreviewPolicy = previewPolicyJson?.let { DevicePolicy.fromJsonString(it) }

        if (!isPreviewMode && enforcer.isDeviceOwner()) {
            enforcer.startKioskLockIfOwner(this)
        }

        setContent {
            KistGuardTheme(darkTheme = true) {
                LockScreenContent(
                    store = store,
                    coordinator = coordinator,
                    enforcer = enforcer,
                    isPreviewMode = isPreviewMode,
                    initialPreviewPolicy = initialPreviewPolicy,
                    onUnlockedOrExit = {
                        enforcer.stopKioskLockIfPossible(this)
                        finish()
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        if (!isPreviewMode && enforcer.isDeviceOwner()) {
            enforcer.startKioskLockIfOwner(this)
        }
    }

    companion object {
        const val EXTRA_PREVIEW_MODE = "extra_preview_mode"
        const val EXTRA_PREVIEW_POLICY_JSON = "extra_preview_policy_json"
    }
}

@Composable
private fun LockScreenContent(
    store: KistGuardStore,
    coordinator: PolicySyncCoordinator,
    enforcer: KistGuardPolicyEnforcer,
    isPreviewMode: Boolean,
    initialPreviewPolicy: DevicePolicy? = null,
    onUnlockedOrExit: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val isDeviceOwner = remember { enforcer.isDeviceOwner() }

    var policy by remember { mutableStateOf<DevicePolicy?>(initialPreviewPolicy) }
    var isChecking by remember { mutableStateOf(false) }
    var showOfflinePinBox by remember { mutableStateOf(false) }
    var offlinePinInput by remember { mutableStateOf("") }
    var statusNotice by remember { mutableStateOf<String?>(null) }

    // Block back button whenever locked (in preview mode, user can tap Exit Preview Lock)
    BackHandler(enabled = true) {
        statusNotice = if (isDeviceOwner && !isPreviewMode) {
            "Device is locked under EMI policy. Pay overdue EMI and tap Check Payment & Unlock."
        } else {
            "Back navigation is blocked while lock screen is active."
        }
    }

    LaunchedEffect(Unit) {
        store.stateFlow.collect { state ->
            if (initialPreviewPolicy == null) {
                policy = state.cachedPolicy
            }
            if (!isPreviewMode && state.cachedPolicy != null &&
                state.cachedPolicy.policyStatus != PolicyStatus.LOCKED
            ) {
                onUnlockedOrExit()
            }
        }
    }

    // Real-time Firestore listener for instant unlock (<1s) when connected
    LaunchedEffect(isPreviewMode) {
        if (!isPreviewMode && ensureFirebaseInitialized(context)) {
            val token = store.getCurrentState().config.policyToken.trim()
            if (KistGuardValidators.isValidPolicyToken(token)) {
                val db = runCatching {
                    FirebaseFirestore.getInstance(context.getString(R.string.firestore_database_id))
                }.getOrNull()
                if (db != null) {
                    db.collection("devicePolicies")
                        .document(token)
                        .snapshots()
                        .catch { err ->
                            if (err is CancellationException) throw err
                        }
                        .collect { snapshot ->
                            val remoteStatus = PolicyStatus.fromRaw(snapshot.getString("policyStatus"))
                            if (snapshot.exists() && remoteStatus != PolicyStatus.LOCKED) {
                                val res = coordinator.syncNow(launchLockIfNeeded = false)
                                if (res is PolicyFetchResult.Success &&
                                    res.policy.policyStatus != PolicyStatus.LOCKED
                                ) {
                                    onUnlockedOrExit()
                                }
                            }
                        }
                }
            }
        }
    }

    // Automatic REST unlock fallback check every 3 seconds while locked
    LaunchedEffect(isPreviewMode) {
        if (!isPreviewMode) {
            while (true) {
                delay(3_000L)
                val res = coordinator.syncNow(launchLockIfNeeded = false)
                if (res is PolicyFetchResult.Success &&
                    res.policy.policyStatus != PolicyStatus.LOCKED
                ) {
                    onUnlockedOrExit()
                    break
                }
            }
        }
    }

    val activePolicy = policy ?: DevicePolicy(
        lockTitle = "Device Locked — EMI Payment Overdue",
        lockMessage = "Your monthly handset EMI is overdue. Please complete payment via UPI or contact your retailer to restore access immediately.",
        shopName = "KistGuard Partner Store",
        supportPhone = "+91 98765 43210",
        upiId = "retailer@upi",
        overdueAmount = 2499.0,
        nextDueDate = "Overdue",
        activationKey = "KG-PREVIEW"
    )

    val formattedAmount = remember(activePolicy.overdueAmount) {
        if (activePolicy.overdueAmount > 0.0) {
            NumberFormat.getCurrencyInstance(Locale("en", "IN"))
                .format(activePolicy.overdueAmount)
        } else {
            "Check with Retailer"
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Navy950)
    ) {
        // Atmospheric radial crimson lock glow
        Canvas(modifier = Modifier.fillMaxSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        Crimson600.copy(alpha = 0.28f),
                        Color.Transparent
                    ),
                    center = Offset(size.width * 0.5f, size.height * 0.14f),
                    radius = size.width * 0.85f
                ),
                center = Offset(size.width * 0.5f, size.height * 0.14f),
                radius = size.width * 0.85f
            )
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.safeDrawing)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 20.dp)
                .widthIn(max = 520.dp)
                .align(Alignment.TopCenter),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (isPreviewMode || !isDeviceOwner) {
                Surface(
                    color = Navy800,
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.border(
                        1.dp,
                        Crimson400.copy(alpha = 0.4f),
                        RoundedCornerShape(999.dp)
                    )
                ) {
                    Text(
                        text = if (isPreviewMode) "PREVIEW LOCK MODE" else "STANDARD MODE (NOT DEVICE OWNER)",
                        style = MaterialTheme.typography.labelSmall,
                        color = Crimson400,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 6.dp)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }

            Box(
                modifier = Modifier
                    .size(84.dp)
                    .clip(CircleShape)
                    .background(Crimson600.copy(alpha = 0.18f))
                    .border(2.dp, Crimson400.copy(alpha = 0.7f), CircleShape),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = Icons.Filled.Lock,
                    contentDescription = "Device Locked",
                    tint = Crimson400,
                    modifier = Modifier.size(40.dp)
                )
            }

            Spacer(modifier = Modifier.height(20.dp))

            Text(
                text = activePolicy.lockTitle.ifBlank { "Device Locked — EMI Overdue" },
                style = MaterialTheme.typography.headlineMedium,
                color = Color.White,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(10.dp))

            Text(
                text = activePolicy.lockMessage.ifBlank {
                    "Please clear your pending EMI installment to automatically unlock this device."
                },
                style = MaterialTheme.typography.bodyLarge,
                color = Slate300,
                textAlign = TextAlign.Center
            )

            Spacer(modifier = Modifier.height(24.dp))

            // Payment & Retailer Details Card
            Surface(
                color = Navy900.copy(alpha = 0.92f),
                shape = RoundedCornerShape(22.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, Navy800, RoundedCornerShape(22.dp))
            ) {
                Column(modifier = Modifier.padding(20.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text(
                                text = "AMOUNT DUE",
                                style = MaterialTheme.typography.labelSmall,
                                color = Slate300
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = formattedAmount,
                                style = MaterialTheme.typography.displaySmall,
                                color = Color.White
                            )
                        }
                        Surface(
                            color = Crimson600.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(
                                text = "Due ${activePolicy.nextDueDate.ifBlank { "Now" }}",
                                style = MaterialTheme.typography.labelSmall,
                                color = Crimson400,
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                            )
                        }
                    }

                    HorizontalDivider(
                        color = Navy800,
                        modifier = Modifier.padding(vertical = 16.dp)
                    )

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Storefront,
                            contentDescription = "Retailer Shop",
                            tint = Slate300,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = activePolicy.shopName.ifBlank { "KistGuard Retailer" },
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White
                            )
                            if (activePolicy.activationKey.isNotBlank()) {
                                Text(
                                    text = "Key: ${activePolicy.activationKey}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Slate300
                                )
                            }
                        }
                    }

                    if (activePolicy.upiId.isNotBlank()) {
                        Spacer(modifier = Modifier.height(14.dp))
                        Surface(
                            color = Navy800.copy(alpha = 0.7f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 14.dp, vertical = 10.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = "RETAILER UPI ID",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = Slate300
                                    )
                                    Text(
                                        text = activePolicy.upiId,
                                        fontFamily = JetBrainsMonoFamily,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = Emerald400
                                    )
                                }
                                IconButton(
                                    onClick = {
                                        copyToClipboard(context, "UPI ID", activePolicy.upiId)
                                        statusNotice = "UPI ID copied: ${activePolicy.upiId}"
                                    },
                                    modifier = Modifier.testTag("lock_copy_upi_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.ContentCopy,
                                        contentDescription = "Copy UPI ID",
                                        tint = Color.White
                                    )
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(20.dp))

            // Primary Action: Pay via UPI
            if (activePolicy.upiId.isNotBlank()) {
                Button(
                    onClick = {
                        val opened = KistGuardPolicyEnforcer.openUpiPayment(context, activePolicy)
                        if (!opened) {
                            copyToClipboard(context, "UPI ID", activePolicy.upiId)
                            statusNotice = "No UPI app detected on this device. UPI ID copied: ${activePolicy.upiId}"
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Crimson600,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp)
                        .testTag("lock_pay_upi_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.AccountBalanceWallet,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Pay EMI via UPI",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Secondary Action: Call Retailer
            if (activePolicy.supportPhone.isNotBlank()) {
                OutlinedButton(
                    onClick = {
                        KistGuardPolicyEnforcer.dialSupport(context, activePolicy.supportPhone)
                    },
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("lock_call_retailer_button")
                ) {
                    Icon(
                        imageVector = Icons.Filled.Call,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Text(
                        text = "Call Support (${activePolicy.supportPhone})",
                        style = MaterialTheme.typography.labelLarge
                    )
                }
                Spacer(modifier = Modifier.height(12.dp))
            }

            // Sync & Unlock check button
            Button(
                onClick = {
                    if (isPreviewMode) {
                        statusNotice = "Preview mode: tap Exit Preview Lock below to return."
                        return@Button
                    }
                    scope.launch {
                        isChecking = true
                        statusNotice = null
                        when (val res = coordinator.syncNow(launchLockIfNeeded = false)) {
                            is PolicyFetchResult.Success -> {
                                if (res.policy.policyStatus != PolicyStatus.LOCKED) {
                                    onUnlockedOrExit()
                                } else {
                                    statusNotice = "Still locked (v${res.policy.commandVersion}). Ask your retailer to confirm payment."
                                }
                            }

                            is PolicyFetchResult.NotFound -> statusNotice = res.message
                            is PolicyFetchResult.Error -> statusNotice = res.message
                        }
                        isChecking = false
                    }
                },
                enabled = !isChecking,
                colors = ButtonDefaults.buttonColors(
                    containerColor = Navy800,
                    contentColor = Color.White
                ),
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
                    .testTag("lock_check_unlock_button")
            ) {
                if (isChecking) {
                    CircularProgressIndicator(
                        color = Color.White,
                        strokeWidth = 2.dp,
                        modifier = Modifier.size(18.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Filled.Refresh,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                }
                Spacer(modifier = Modifier.width(10.dp))
                Text(
                    text = if (isChecking) "Checking Payment Status..." else "Check Payment & Unlock",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            OutlinedButton(
                onClick = { showOfflinePinBox = !showOfflinePinBox },
                shape = RoundedCornerShape(16.dp),
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Slate300),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
                    .testTag("lock_offline_unlock_toggle")
            ) {
                Icon(
                    imageVector = Icons.Filled.Key,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = if (showOfflinePinBox) "Hide Offline Unlock PIN" else "Unlock Offline with PIN",
                    style = MaterialTheme.typography.labelLarge
                )
            }

            AnimatedVisibility(visible = showOfflinePinBox) {
                Surface(
                    color = Navy900,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp)
                        .border(1.dp, Navy800, RoundedCornerShape(16.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Offline Unlock PIN (No Internet Needed)",
                            style = MaterialTheme.typography.labelLarge,
                            color = Color.White
                        )
                        Text(
                            text = "Ask your retailer for today's 8-digit Offline Unlock PIN for Key ${activePolicy.activationKey.ifBlank { "—" }}.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300
                        )
                        OutlinedTextField(
                            value = offlinePinInput,
                            onValueChange = { raw ->
                                val digits = raw.filter(Char::isDigit).take(8)
                                offlinePinInput = digits
                            },
                            label = { Text("8-Digit Offline PIN") },
                            placeholder = { Text("12345678") },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            singleLine = true,
                            textStyle = MaterialTheme.typography.titleMedium.copy(
                                fontFamily = JetBrainsMonoFamily,
                                color = Color.White
                            ),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = Emerald400,
                                unfocusedBorderColor = Navy800,
                                focusedLabelColor = Emerald400,
                                unfocusedLabelColor = Slate300,
                                cursorColor = Emerald400
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("lock_offline_pin_input")
                        )
                        Button(
                            onClick = {
                                if (isPreviewMode) {
                                    statusNotice = "Preview mode: tap Exit Preview Lock below to return."
                                    return@Button
                                }
                                scope.launch {
                                    val res = coordinator.unlockWithOfflineCode(offlinePinInput)
                                    res.onSuccess {
                                        onUnlockedOrExit()
                                    }.onFailure { err ->
                                        statusNotice = err.localizedMessage ?: "Invalid Offline Unlock PIN."
                                    }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = Emerald400,
                                contentColor = Navy950
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("lock_offline_pin_submit")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LockOpen,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Verify PIN & Unlock Offline", fontWeight = FontWeight.Bold)
                        }
                    }
                }
            }

            AnimatedVisibility(visible = statusNotice != null) {
                statusNotice?.let { msg ->
                    Spacer(modifier = Modifier.height(14.dp))
                    Surface(
                        color = Navy800,
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
            }

            if (isPreviewMode || !isDeviceOwner) {
                Spacer(modifier = Modifier.height(20.dp))
                TextButton(
                    onClick = onUnlockedOrExit,
                    modifier = Modifier.testTag("lock_exit_preview_button")
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Close,
                        contentDescription = null,
                        tint = Slate300,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isPreviewMode) "Exit Preview Lock" else "Return to KistGuard Console",
                        style = MaterialTheme.typography.labelMedium,
                        color = Slate300,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
        }
    }
}

private fun copyToClipboard(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
}
