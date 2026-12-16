package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalanceWallet
import androidx.compose.material.icons.filled.Block
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Key
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.PhonelinkLock
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.RestartAlt
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.UsbOff
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material.icons.outlined.Storefront
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.DevicePolicy
import com.example.data.PolicyStatus
import com.example.dpc.KistGuardPolicyEnforcer
import com.example.ui.KistGuardUiState
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber600
import com.example.ui.theme.Crimson400
import com.example.ui.theme.Crimson600
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald600
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.Navy900
import com.example.ui.theme.Teal400
import com.example.ui.theme.Teal600
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun ProtectionDashboardScreen(
    uiState: KistGuardUiState,
    contentPadding: PaddingValues,
    onSyncNow: () -> Unit,
    onOpenLockScreen: () -> Unit,
    onReleaseNoc: () -> Unit,
    onCopyMessage: (String) -> Unit,
    onOfflineUnlockWithPin: (String, (String?) -> Unit) -> Unit,
    onOfflineLockWithPin: (String, (String?) -> Unit) -> Unit,
    onRunOfflineCheck: () -> Unit
) {
    val context = LocalContext.current
    val policy = uiState.policy
    val isDeviceOwner = uiState.systemStatus?.isDeviceOwner == true

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (policy == null) {
                PendingPolicySyncCard(
                    isSyncing = uiState.isSyncing,
                    error = uiState.lastSyncError,
                    onSyncNow = onSyncNow
                )
            } else {
                PolicyHeroStatusCard(
                    policy = policy,
                    isDeviceOwner = isDeviceOwner,
                    lastSyncMillis = uiState.lastSyncMillis,
                    isSyncing = uiState.isSyncing,
                    onSyncNow = onSyncNow,
                    onOpenLockScreen = onOpenLockScreen,
                    onReleaseNoc = onReleaseNoc
                )

                AnimatedVisibility(visible = uiState.lastSyncError != null) {
                    uiState.lastSyncError?.let { syncErr ->
                        Surface(
                            color = MaterialTheme.colorScheme.errorContainer,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text(
                                text = "Last sync notice: $syncErr",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                modifier = Modifier.padding(14.dp)
                            )
                        }
                    }
                }

                // Retailer & EMI Payment Summary Card
                RetailerEmiCard(
                    policy = policy,
                    onPayUpi = {
                        val opened = KistGuardPolicyEnforcer.openUpiPayment(context, policy)
                        if (!opened) {
                            copyValue(context, "UPI ID", policy.upiId)
                            onCopyMessage("No UPI app found. Copied UPI ID: ${policy.upiId}")
                        }
                    },
                    onCallRetailer = {
                        KistGuardPolicyEnforcer.dialSupport(context, policy.supportPhone)
                    },
                    onCopyUpi = {
                        copyValue(context, "UPI ID", policy.upiId)
                        onCopyMessage("Copied UPI ID: ${policy.upiId}")
                    }
                )

                // Hardware Restrictions 2x2 Grid
                HardwareRestrictionsSection(
                    policy = policy,
                    isDeviceOwner = isDeviceOwner
                )

                // Offline Lock & Unlock Protection Card
                if (policy.policyStatus != PolicyStatus.RELEASED) {
                    OfflineProtectionCard(
                        policy = policy,
                        onOfflineUnlockWithPin = onOfflineUnlockWithPin,
                        onOfflineLockWithPin = onOfflineLockWithPin,
                        onRunOfflineCheck = onRunOfflineCheck
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun PolicyHeroStatusCard(
    policy: DevicePolicy,
    isDeviceOwner: Boolean,
    lastSyncMillis: Long,
    isSyncing: Boolean,
    onSyncNow: () -> Unit,
    onOpenLockScreen: () -> Unit,
    onReleaseNoc: () -> Unit
) {
    val (accentColor, badgeLabel, headline, icon) = when (policy.policyStatus) {
        PolicyStatus.ACTIVE -> Quadruple(
            Emerald400,
            "EMI ACTIVE · PROTECTED",
            "Device Active & In Good Standing",
            Icons.Filled.Shield
        )

        PolicyStatus.WARNING -> Quadruple(
            Amber400,
            "EMI REMINDER ACTIVE",
            policy.lockTitle.ifBlank { "Upcoming / Overdue EMI Reminder" },
            Icons.Filled.NotificationsActive
        )

        PolicyStatus.LOCKED -> Quadruple(
            Crimson400,
            "DEVICE LOCKED",
            policy.lockTitle.ifBlank { "EMI Payment Overdue — Locked" },
            Icons.Filled.Lock
        )

        PolicyStatus.RELEASED -> Quadruple(
            Teal400,
            "NOC ISSUED · RELEASED",
            "Loan Completed — Restrictions Cleared",
            Icons.Filled.Verified
        )
    }

    val lastSyncLabel = remember(lastSyncMillis) {
        if (lastSyncMillis <= 0L) {
            "Not synced yet"
        } else {
            SimpleDateFormat("dd MMM, hh:mm:ss a", Locale.getDefault())
                .format(Date(lastSyncMillis))
        }
    }

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(24.dp))
            .background(Navy900)
    ) {
        Canvas(modifier = Modifier.matchParentSize()) {
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(accentColor.copy(alpha = 0.30f), Color.Transparent),
                    center = Offset(size.width * 0.88f, size.height * 0.16f),
                    radius = size.width * 0.75f
                ),
                center = Offset(size.width * 0.88f, size.height * 0.16f),
                radius = size.width * 0.75f
            )
        }

        Column(
            modifier = Modifier.padding(22.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Surface(
                    color = accentColor.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(999.dp),
                    modifier = Modifier.border(
                        1.dp,
                        accentColor.copy(alpha = 0.45f),
                        RoundedCornerShape(999.dp)
                    )
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(8.dp)
                                .clip(CircleShape)
                                .background(accentColor)
                        )
                        Text(
                            text = badgeLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = accentColor
                        )
                    }
                }

                Text(
                    text = "v${policy.commandVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color(0xFF94A3B8)
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(54.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(accentColor.copy(alpha = 0.18f))
                        .border(1.dp, accentColor.copy(alpha = 0.4f), RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = icon,
                        contentDescription = badgeLabel,
                        tint = accentColor,
                        modifier = Modifier.size(28.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = headline,
                        style = MaterialTheme.typography.titleLarge,
                        color = Color.White
                    )
                    Spacer(modifier = Modifier.height(2.dp))
                    Text(
                        text = if (isDeviceOwner) {
                            "Hardware Device Owner enforcement active"
                        } else {
                            "Standard preview mode (provision as Device Owner for full kiosk lock)"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                }
            }

            if (policy.lockMessage.isNotBlank() &&
                (policy.policyStatus == PolicyStatus.WARNING || policy.policyStatus == PolicyStatus.LOCKED)
            ) {
                Surface(
                    color = Color.White.copy(alpha = 0.06f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = policy.lockMessage,
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFE2E8F0),
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }

            // Contextual primary action
            when (policy.policyStatus) {
                PolicyStatus.LOCKED -> {
                    Button(
                        onClick = onOpenLockScreen,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Crimson600,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("open_lock_screen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open Full EMI Lock Screen")
                    }
                }

                PolicyStatus.RELEASED -> {
                    Button(
                        onClick = onReleaseNoc,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = Teal600,
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("complete_noc_release_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.CheckCircle,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Complete NOC & Release Device")
                    }
                }

                else -> Unit
            }

            HorizontalDivider(color = Color.White.copy(alpha = 0.08f))

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = "LAST FIRESTORE SYNC",
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFF94A3B8)
                    )
                    Text(
                        text = lastSyncLabel,
                        style = MaterialTheme.typography.bodySmall,
                        color = Color.White
                    )
                }

                Button(
                    onClick = onSyncNow,
                    enabled = !isSyncing,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Color.White.copy(alpha = 0.12f),
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .height(44.dp)
                        .testTag("sync_now_button")
                ) {
                    if (isSyncing) {
                        CircularProgressIndicator(
                            color = Color.White,
                            strokeWidth = 2.dp,
                            modifier = Modifier.size(16.dp)
                        )
                    } else {
                        Icon(
                            imageVector = Icons.Filled.Refresh,
                            contentDescription = "Sync policy now",
                            modifier = Modifier.size(16.dp)
                        )
                    }
                    Spacer(modifier = Modifier.width(6.dp))
                    Text(
                        text = if (isSyncing) "Syncing" else "Sync Now",
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }
    }
}

@Composable
private fun RetailerEmiCard(
    policy: DevicePolicy,
    onPayUpi: () -> Unit,
    onCallRetailer: () -> Unit,
    onCopyUpi: () -> Unit
) {
    val formattedOverdue = remember(policy.overdueAmount) {
        if (policy.overdueAmount > 0.0) {
            NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(policy.overdueAmount)
        } else {
            "₹0"
        }
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Storefront,
                        contentDescription = "Retailer",
                        tint = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = policy.shopName.ifBlank { "KistGuard Partner Store" },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Activation Key: ${policy.activationKey.ifBlank { "—" }}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "NEXT / OVERDUE EMI",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = formattedOverdue,
                            style = MaterialTheme.typography.headlineSmall,
                            color = if (policy.policyStatus == PolicyStatus.LOCKED) {
                                Crimson600
                            } else if (policy.policyStatus == PolicyStatus.WARNING) {
                                Amber600
                            } else {
                                MaterialTheme.colorScheme.onSurface
                            }
                        )
                    }
                }

                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = "NEXT DUE DATE",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = policy.nextDueDate.ifBlank { "—" },
                            style = MaterialTheme.typography.titleLarge,
                            fontFamily = JetBrainsMonoFamily
                        )
                    }
                }
            }

            if (policy.upiId.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                        .padding(start = 14.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Retailer UPI ID",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Text(
                            text = policy.upiId,
                            style = MaterialTheme.typography.labelLarge,
                            fontFamily = JetBrainsMonoFamily
                        )
                    }
                    IconButton(
                        onClick = onCopyUpi,
                        modifier = Modifier.testTag("dashboard_copy_upi_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.ContentCopy,
                            contentDescription = "Copy UPI ID",
                            tint = MaterialTheme.colorScheme.primary
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                if (policy.upiId.isNotBlank()) {
                    Button(
                        onClick = onPayUpi,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_pay_upi_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.AccountBalanceWallet,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Pay UPI")
                    }
                }
                if (policy.supportPhone.isNotBlank()) {
                    OutlinedButton(
                        onClick = onCallRetailer,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("dashboard_call_retailer_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Call,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Call Shop")
                    }
                }
            }
        }
    }
}

@Composable
private fun OfflineProtectionCard(
    policy: DevicePolicy,
    onOfflineUnlockWithPin: (String, (String?) -> Unit) -> Unit,
    onOfflineLockWithPin: (String, (String?) -> Unit) -> Unit,
    onRunOfflineCheck: () -> Unit
) {
    var expanded by remember { mutableStateOf(policy.policyStatus == PolicyStatus.LOCKED) }
    var pinInput by remember { mutableStateOf("") }
    var pinError by remember { mutableStateOf<String?>(null) }
    val isLocked = policy.policyStatus == PolicyStatus.LOCKED

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    modifier = Modifier.weight(1f),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Filled.WifiOff,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary
                    )
                    Column {
                        Text(
                            text = "Offline Lock & Unlock Guard",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "Auto-locks offline after ${policy.nextDueDate.ifBlank { "due date" }} if EMI is unpaid.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                TextButton(
                    onClick = onRunOfflineCheck,
                    modifier = Modifier.testTag("dashboard_offline_check_button")
                ) {
                    Text("Check")
                }
            }

            OutlinedButton(
                onClick = { expanded = !expanded },
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("dashboard_offline_pin_toggle")
            ) {
                Icon(Icons.Filled.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    if (isLocked) "Enter Retailer Offline Unlock PIN"
                    else "Have Retailer Offline Lock PIN?"
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            pinInput = it.filter(Char::isDigit).take(8)
                            pinError = null
                        },
                        label = {
                            Text(
                                if (isLocked) "8-Digit Offline Unlock PIN"
                                else "8-Digit Offline Lock PIN"
                            )
                        },
                        placeholder = { Text("8 digits") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        textStyle = MaterialTheme.typography.titleMedium.copy(fontFamily = JetBrainsMonoFamily),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("dashboard_offline_pin_input")
                    )

                    pinError?.let { err ->
                        Text(
                            text = err,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.error
                        )
                    }

                    Button(
                        onClick = {
                            if (isLocked) {
                                onOfflineUnlockWithPin(pinInput) { err ->
                                    if (err == null) {
                                        pinInput = ""
                                        expanded = false
                                    }
                                    pinError = err
                                }
                            } else {
                                onOfflineLockWithPin(pinInput) { err ->
                                    if (err == null) {
                                        pinInput = ""
                                    }
                                    pinError = err
                                }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (isLocked) Emerald600 else Crimson600
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("dashboard_offline_pin_submit")
                    ) {
                        Icon(
                            imageVector = if (isLocked) Icons.Filled.LockOpen else Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(if (isLocked) "Unlock Offline Now" else "Apply Offline Lock PIN")
                    }
                }
            }
        }
    }
}

@Composable
private fun HardwareRestrictionsSection(
    policy: DevicePolicy,
    isDeviceOwner: Boolean
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
            text = "DPC Hardware Restrictions",
            style = MaterialTheme.typography.titleMedium,
            modifier = Modifier.padding(horizontal = 4.dp)
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RestrictionTile(
                title = "Factory Reset",
                apiName = "DISALLOW_FACTORY_RESET",
                enabled = policy.disableFactoryReset,
                isDeviceOwner = isDeviceOwner,
                icon = Icons.Filled.RestartAlt,
                modifier = Modifier.weight(1f)
            )
            RestrictionTile(
                title = "Safe Boot",
                apiName = "DISALLOW_SAFE_BOOT",
                enabled = policy.disableSafeBoot,
                isDeviceOwner = isDeviceOwner,
                icon = Icons.Filled.PhonelinkLock,
                modifier = Modifier.weight(1f)
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            RestrictionTile(
                title = "USB Transfer",
                apiName = "DISALLOW_USB_TRANSFER",
                enabled = policy.disableUsbTransfer,
                isDeviceOwner = isDeviceOwner,
                icon = Icons.Filled.UsbOff,
                modifier = Modifier.weight(1f)
            )
            RestrictionTile(
                title = "Uninstall Guard",
                apiName = "setUninstallBlocked",
                enabled = policy.disableUninstall,
                isDeviceOwner = isDeviceOwner,
                icon = Icons.Filled.DeleteForever,
                modifier = Modifier.weight(1f)
            )
        }
    }
}

@Composable
private fun RestrictionTile(
    title: String,
    apiName: String,
    enabled: Boolean,
    isDeviceOwner: Boolean,
    icon: ImageVector,
    modifier: Modifier = Modifier
) {
    val statusText = when {
        !enabled -> "Allowed"
        isDeviceOwner -> "Enforced"
        else -> "Policy On"
    }
    val tint = when {
        !enabled -> MaterialTheme.colorScheme.onSurfaceVariant
        isDeviceOwner -> Emerald600
        else -> Amber600
    }

    Card(
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = modifier.border(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant,
            RoundedCornerShape(18.dp)
        )
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = if (enabled) icon else Icons.Filled.Block,
                    contentDescription = title,
                    tint = tint,
                    modifier = Modifier.size(20.dp)
                )
                Surface(
                    color = tint.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.labelSmall,
                        color = tint,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                    )
                }
            }
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = FontWeight.SemiBold
            )
            Text(
                text = apiName,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun PendingPolicySyncCard(
    isSyncing: Boolean,
    error: String?,
    onSyncNow: () -> Unit
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Shield,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp)
            )
            Text(
                text = "Waiting for First Policy Sync",
                style = MaterialTheme.typography.titleLarge
            )
            if (!error.isNullOrBlank()) {
                Text(
                    text = error,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Button(
                onClick = onSyncNow,
                enabled = !isSyncing,
                modifier = Modifier
                    .height(48.dp)
                    .testTag("pending_sync_button")
            ) {
                Text(if (isSyncing) "Syncing..." else "Sync Policy Now")
            }
        }
    }
}

private data class Quadruple<A, B, C, D>(
    val first: A,
    val second: B,
    val third: C,
    val fourth: D
)
