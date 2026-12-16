package com.example.ui.screens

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
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudUpload
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInFull
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.VisibilityOff
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.data.DevicePolicy
import com.example.data.FinancedDeviceRecord
import com.example.data.KistGuardValidators
import com.example.data.PaymentMethod
import com.example.data.PolicyStatus
import com.example.data.RetailerProfile
import com.example.ui.RetailerUiState
import com.example.ui.theme.Amber400
import com.example.ui.theme.Amber600
import com.example.ui.theme.Crimson400
import com.example.ui.theme.Crimson600
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Indigo600
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.Navy800
import com.example.ui.theme.Navy900
import com.example.ui.theme.Navy950
import com.example.ui.theme.Slate300
import com.example.ui.theme.Teal400
import com.example.ui.theme.Teal600

@Composable
fun LiveLockSimulatorScreen(
    uiState: RetailerUiState,
    contentPadding: PaddingValues,
    onSelectDevice: (String) -> Unit,
    onCreateDemoDevice: () -> Unit,
    onIssueCommand: (deviceId: String, status: PolicyStatus, title: String?, message: String?) -> Unit,
    onQuickPayInstallment: (FinancedDeviceRecord) -> Unit,
    onLaunchFullScreenLock: (DevicePolicy) -> Unit
) {
    val selected = uiState.selectedDevice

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
                .widthIn(max = 680.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            if (selected == null) {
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
                            imageVector = Icons.Filled.PhoneAndroid,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(44.dp)
                        )
                        Text(
                            text = "Live Customer Lock Simulator",
                            style = MaterialTheme.typography.titleLarge
                        )
                        Text(
                            text = "Create a Demo Handset or register a customer phone to simulate real-time Lock, EMI Reminder, Unlock, and NOC Release.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            textAlign = TextAlign.Center
                        )
                        Button(
                            onClick = onCreateDemoDevice,
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("simulator_create_demo_button")
                        ) {
                            Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(8.dp))
                            Text("Create Demo Handset")
                        }
                    }
                }
            } else {
                // Device Selector Bar
                DeviceSelectorCard(
                    devices = uiState.devices,
                    selected = selected,
                    onSelectDevice = onSelectDevice
                )

                // Remote Command Bar (Retailer Actions)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Button(
                        onClick = {
                            onIssueCommand(
                                selected.id,
                                PolicyStatus.LOCKED,
                                uiState.profile.defaultLockTitle,
                                uiState.profile.defaultLockMessage
                            )
                        },
                        enabled = selected.policyStatus != PolicyStatus.RELEASED,
                        colors = ButtonDefaults.buttonColors(containerColor = Crimson600),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sim_lock_button")
                    ) {
                        Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Lock")
                    }

                    Button(
                        onClick = {
                            onIssueCommand(
                                selected.id,
                                PolicyStatus.WARNING,
                                "EMI Payment Reminder",
                                "Your EMI of ₹${selected.monthlyEmi.toInt()} is due on ${selected.nextDueDate}."
                            )
                        },
                        enabled = selected.policyStatus != PolicyStatus.RELEASED,
                        colors = ButtonDefaults.buttonColors(containerColor = Amber600),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sim_warn_button")
                    ) {
                        Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Remind")
                    }

                    Button(
                        onClick = {
                            onIssueCommand(
                                selected.id,
                                PolicyStatus.ACTIVE,
                                "Device Active",
                                "Payment received. Device unlocked."
                            )
                        },
                        enabled = selected.policyStatus != PolicyStatus.RELEASED,
                        colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                            .testTag("sim_unlock_button")
                    ) {
                        Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Unlock")
                    }
                }

                // Realistic Customer Android Handset Frame
                CustomerPhonePreviewFrame(
                    device = selected,
                    profile = uiState.profile,
                    onSimulatePayAndUnlock = { onQuickPayInstallment(selected) }
                )

                // Launch Real LockScreenActivity on This Device
                Button(
                    onClick = {
                        onLaunchFullScreenLock(selected.toDevicePolicy(uiState.profile))
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = Navy900,
                        contentColor = Color.White
                    ),
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(52.dp)
                        .testTag("launch_real_lock_screen_preview")
                ) {
                    Icon(Icons.Filled.OpenInFull, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("Test Full-Screen Lock Activity on This Phone")
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
private fun DeviceSelectorCard(
    devices: List<FinancedDeviceRecord>,
    selected: FinancedDeviceRecord,
    onSelectDevice: (String) -> Unit
) {
    var expanded by remember { mutableStateOf(false) }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
    ) {
        Box {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = "SIMULATING CUSTOMER HANDSET",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        text = "${selected.customerName} · ${selected.deviceBrand} ${selected.deviceModel}",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
                OutlinedButton(onClick = { expanded = true }) {
                    Text("Switch (${devices.size})")
                }
            }

            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                devices.forEach { dev ->
                    DropdownMenuItem(
                        text = {
                            Text("${dev.customerName} (${dev.deviceModel}) — ${dev.policyStatus.rawValue.uppercase()}")
                        },
                        onClick = {
                            expanded = false
                            onSelectDevice(dev.id)
                        }
                    )
                }
            }
        }
    }
}

@Composable
private fun CustomerPhonePreviewFrame(
    device: FinancedDeviceRecord,
    profile: RetailerProfile,
    onSimulatePayAndUnlock: () -> Unit
) {
    Surface(
        color = Navy950,
        shape = RoundedCornerShape(34.dp),
        modifier = Modifier
            .widthIn(max = 360.dp)
            .fillMaxWidth()
            .border(4.dp, Navy800, RoundedCornerShape(34.dp))
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Mock Phone Camera Punch-hole & Status Bar
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "09:41",
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White
                )
                Box(
                    modifier = Modifier
                        .size(12.dp)
                        .clip(CircleShape)
                        .background(Color.Black)
                        .border(1.dp, Navy800, CircleShape)
                )
                Text(
                    text = "KistGuard DPC v${device.commandVersion}",
                    style = MaterialTheme.typography.labelSmall,
                    color = Slate300
                )
            }

            when (device.policyStatus) {
                PolicyStatus.LOCKED -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Color(0xFF1A0B12))
                            .border(1.dp, Crimson400.copy(alpha = 0.5f), RoundedCornerShape(22.dp))
                            .padding(18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(56.dp)
                                .clip(CircleShape)
                                .background(Crimson600.copy(alpha = 0.2f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Filled.Lock, contentDescription = null, tint = Crimson400, modifier = Modifier.size(28.dp))
                        }
                        Text(
                            text = device.lockTitle,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = device.lockMessage,
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300,
                            textAlign = TextAlign.Center
                        )
                        Surface(
                            color = Navy900,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                horizontalAlignment = Alignment.CenterHorizontally
                            ) {
                                Text("OVERDUE EMI", style = MaterialTheme.typography.labelSmall, color = Slate300)
                                Text(
                                    "₹${device.monthlyEmi.toInt()}",
                                    style = MaterialTheme.typography.headlineMedium,
                                    color = Crimson400
                                )
                                Text(
                                    "${profile.shopName} · ${profile.upiId}",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = Emerald400
                                )
                            }
                        }
                        Button(
                            onClick = onSimulatePayAndUnlock,
                            colors = ButtonDefaults.buttonColors(containerColor = Crimson600),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(46.dp)
                                .testTag("sim_customer_pay_unlock")
                        ) {
                            Icon(Icons.Filled.AccountBalanceWallet, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Simulate Customer UPI Pay & Unlock")
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.Filled.Call, contentDescription = null, tint = Slate300, modifier = Modifier.size(14.dp))
                            Text(profile.supportPhone, style = MaterialTheme.typography.bodySmall, color = Slate300)
                        }
                    }
                }

                PolicyStatus.WARNING -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Navy900)
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Surface(
                            color = Amber600.copy(alpha = 0.2f),
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Amber400.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                        ) {
                            Column(modifier = Modifier.padding(12.dp)) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, tint = Amber400, modifier = Modifier.size(16.dp))
                                    Text("EMI REMINDER", style = MaterialTheme.typography.labelSmall, color = Amber400)
                                }
                                Spacer(modifier = Modifier.height(4.dp))
                                Text(device.lockMessage, style = MaterialTheme.typography.bodySmall, color = Color.White)
                            }
                        }
                        Button(
                            onClick = onSimulatePayAndUnlock,
                            colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Record EMI #${device.paidInstallments + 1} Paid")
                        }
                    }
                }

                PolicyStatus.ACTIVE -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Navy900)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Shield, contentDescription = null, tint = Emerald400, modifier = Modifier.size(44.dp))
                        Text(
                            text = "Phone Unlocked & Active",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            text = "Customer can use all apps normally. KistGuard DPC hardware tamper protection is active in background.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Next EMI ₹${device.monthlyEmi.toInt()} due ${device.nextDueDate}",
                            style = MaterialTheme.typography.labelSmall,
                            color = Emerald400
                        )
                    }
                }

                PolicyStatus.RELEASED -> {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(22.dp))
                            .background(Navy900)
                            .padding(20.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(Icons.Filled.Verified, contentDescription = null, tint = Teal400, modifier = Modifier.size(44.dp))
                        Text(
                            text = "NOC Issued — Fully Released",
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White
                        )
                        Text(
                            text = "All EMI installments completed. Device Owner restrictions have been permanently cleared.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Slate300,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }

            // Pill Home Bar
            Box(
                modifier = Modifier
                    .width(96.dp)
                    .height(4.dp)
                    .clip(RoundedCornerShape(999.dp))
                    .background(Slate300.copy(alpha = 0.45f))
            )
        }
    }
}

@Composable
fun RetailerShopSettingsScreen(
    uiState: RetailerUiState,
    contentPadding: PaddingValues,
    onSaveProfile: (RetailerProfile) -> Unit,
    onSwitchToCustomerDpc: () -> Unit,
    onCopyMessage: (String) -> Unit,
    onSignInCloud: (apiKey: String, email: String, password: String) -> Unit,
    onSignUpCloud: (apiKey: String, email: String, password: String) -> Unit,
    onResendVerification: () -> Unit,
    onRefreshCloudVerification: () -> Unit,
    onSyncCloudNow: () -> Unit,
    onSignOutCloud: () -> Unit,
    onClearCloudError: () -> Unit
) {
    val profile = uiState.profile
    var shopName by remember(profile.shopName) { mutableStateOf(profile.shopName) }
    var ownerName by remember(profile.ownerName) { mutableStateOf(profile.ownerName) }
    var supportPhone by remember(profile.supportPhone) { mutableStateOf(profile.supportPhone) }
    var upiId by remember(profile.upiId) { mutableStateOf(profile.upiId) }
    var dpcPkg by remember(profile.dpcPackageName) { mutableStateOf(profile.dpcPackageName) }
    var dpcApkUrl by remember(profile.dpcApkUrl) { mutableStateOf(profile.dpcApkUrl) }
    var dpcChecksum by remember(profile.dpcChecksumSha256) { mutableStateOf(profile.dpcChecksumSha256) }
    var lockTitle by remember(profile.defaultLockTitle) { mutableStateOf(profile.defaultLockTitle) }
    var lockMessage by remember(profile.defaultLockMessage) { mutableStateOf(profile.defaultLockMessage) }
    var frpAccountIds by remember(profile.frpAccountIds) { mutableStateOf(profile.frpAccountIds) }
    var frpError by remember { mutableStateOf<String?>(null) }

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
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            FirebaseCloudAccountCard(
                uiState = uiState,
                onSignInCloud = onSignInCloud,
                onSignUpCloud = onSignUpCloud,
                onResendVerification = onResendVerification,
                onRefreshCloudVerification = onRefreshCloudVerification,
                onSyncCloudNow = onSyncCloudNow,
                onSignOutCloud = onSignOutCloud,
                onClearCloudError = onClearCloudError
            )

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
                    Text("Retailer Shop & Payment Details", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = shopName,
                        onValueChange = { shopName = it },
                        label = { Text("Shop Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = ownerName,
                        onValueChange = { ownerName = it },
                        label = { Text("Owner Name") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = supportPhone,
                        onValueChange = { supportPhone = it },
                        label = { Text("Support Phone") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = upiId,
                        onValueChange = { upiId = it },
                        label = { Text("Retailer UPI ID (for Locked Phone Pay)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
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
                    modifier = Modifier.padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Android DPC Provisioning Defaults", style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = dpcPkg,
                        onValueChange = { dpcPkg = it },
                        label = { Text("DPC Package Name") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dpcChecksum,
                        onValueChange = { dpcChecksum = it },
                        label = { Text("APK SHA-256 Checksum (URL-Safe Base64)") },
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = dpcApkUrl,
                        onValueChange = { dpcApkUrl = it },
                        label = { Text("Hosted DPC APK URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lockTitle,
                        onValueChange = { lockTitle = it },
                        label = { Text("Default Lock Screen Title") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = lockMessage,
                        onValueChange = { lockMessage = it },
                        label = { Text("Default Lock Screen Message") },
                        minLines = 2,
                        maxLines = 4,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = frpAccountIds,
                        onValueChange = {
                            frpAccountIds = it
                            frpError = null
                        },
                        label = { Text("Enterprise FRP Google User IDs (Optional)") },
                        placeholder = { Text("21-digit numeric ID, e.g. 103456789012345678901") },
                        supportingText = {
                            Text(
                                text = frpError
                                    ?: "Added to QR provisioning so only your numeric Google User ID (not @gmail.com) can unlock after a forced factory reset.",
                                color = if (frpError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        },
                        isError = frpError != null,
                        textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                        minLines = 1,
                        maxLines = 3,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("retailer_frp_ids_input")
                    )

                    Button(
                        onClick = {
                            if (KistGuardValidators.hasInvalidFrpEntries(frpAccountIds)) {
                                frpError = "Use numeric 15–25 digit Google User ID(s) separated by commas — email addresses are not supported by Android FRP."
                                return@Button
                            }
                            val normalizedFrp = KistGuardValidators.parseFrpAccountIds(frpAccountIds)
                                .joinToString(",")
                            onSaveProfile(
                                RetailerProfile(
                                    shopName = shopName.trim(),
                                    ownerName = ownerName.trim(),
                                    supportPhone = supportPhone.trim(),
                                    upiId = upiId.trim(),
                                    dpcPackageName = dpcPkg.trim(),
                                    dpcApkUrl = dpcApkUrl.trim(),
                                    dpcChecksumSha256 = dpcChecksum.trim(),
                                    defaultLockTitle = lockTitle.trim(),
                                    defaultLockMessage = lockMessage.trim(),
                                    frpAccountIds = normalizedFrp
                                )
                            )
                        },
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(50.dp)
                            .testTag("save_retailer_settings_button")
                    ) {
                        Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Save Shop & DPC Settings")
                    }
                }
            }

            OutlinedButton(
                onClick = onSwitchToCustomerDpc,
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Text("Switch to Customer DPC Client Mode")
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun FirebaseCloudAccountCard(
    uiState: RetailerUiState,
    onSignInCloud: (apiKey: String, email: String, password: String) -> Unit,
    onSignUpCloud: (apiKey: String, email: String, password: String) -> Unit,
    onResendVerification: () -> Unit,
    onRefreshCloudVerification: () -> Unit,
    onSyncCloudNow: () -> Unit,
    onSignOutCloud: () -> Unit,
    onClearCloudError: () -> Unit
) {
    val session = uiState.cloudSession
    var apiKeyDraft by rememberSaveable(session.webApiKey) { mutableStateOf(session.webApiKey) }
    var emailDraft by rememberSaveable(session.email) { mutableStateOf(session.email) }
    var passwordDraft by rememberSaveable { mutableStateOf("") }
    var showPassword by rememberSaveable { mutableStateOf(false) }

    val borderColor = when {
        uiState.isCloudSyncActive -> Emerald600.copy(alpha = 0.45f)
        uiState.hasUnverifiedEmail -> Amber600.copy(alpha = 0.45f)
        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
    }

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.5.dp, borderColor, RoundedCornerShape(22.dp))
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    imageVector = when {
                        uiState.isCloudSyncActive -> Icons.Filled.CloudDone
                        uiState.hasUnverifiedEmail -> Icons.Filled.MarkEmailRead
                        else -> Icons.Filled.CloudUpload
                    },
                    contentDescription = null,
                    tint = when {
                        uiState.isCloudSyncActive -> Emerald600
                        uiState.hasUnverifiedEmail -> Amber600
                        else -> MaterialTheme.colorScheme.primary
                    }
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            uiState.isCloudSyncActive -> "Firebase Cloud Sync Connected"
                            uiState.hasUnverifiedEmail -> "Email Verification Pending"
                            else -> "Firebase Cloud Sync (Real Phone Lock)"
                        },
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = when {
                            uiState.isCloudSyncActive -> "Logged in as ${session.email} · Synced to KistGuard Cloud"
                            uiState.hasUnverifiedEmail -> "Verification link sent to ${session.email}"
                            else -> "Sign in once so registered devices & Lock/Unlock sync to Firestore for customer phones."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            when {
                uiState.isCloudSyncActive -> {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = onSyncCloudNow,
                            enabled = !uiState.isCloudBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cloud_sync_now_button")
                        ) {
                            if (uiState.isCloudBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Sync Now")
                            }
                        }
                        OutlinedButton(
                            onClick = onSignOutCloud,
                            enabled = !uiState.isCloudBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("cloud_signout_button")
                        ) {
                            Text("Sign Out")
                        }
                    }
                }

                uiState.hasUnverifiedEmail -> {
                    Text(
                        text = "Firestore requires a verified email. Open the Firebase verification link in your email inbox (check Spam too), then tap I've Verified.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Button(
                            onClick = onRefreshCloudVerification,
                            enabled = !uiState.isCloudBusy,
                            colors = ButtonDefaults.buttonColors(containerColor = Amber600),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cloud_verify_refresh_button")
                        ) {
                            if (uiState.isCloudBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = Color.White
                                )
                            } else {
                                Text("I've Verified")
                            }
                        }
                        OutlinedButton(
                            onClick = onResendVerification,
                            enabled = !uiState.isCloudBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .height(48.dp)
                                .testTag("cloud_resend_email_button")
                        ) {
                            Text("Resend")
                        }
                    }
                    TextButton(
                        onClick = onSignOutCloud,
                        enabled = !uiState.isCloudBusy,
                        modifier = Modifier.testTag("cloud_signout_button")
                    ) {
                        Text("Use Different Account")
                    }
                }

                else -> {
                    val hasSavedKey = apiKeyDraft.trim().isNotBlank()
                    var showApiKeyField by rememberSaveable { mutableStateOf(!hasSavedKey) }

                    if (!showApiKeyField && hasSavedKey) {
                        Surface(
                            color = Emerald600.copy(alpha = 0.08f),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .border(1.dp, Emerald600.copy(alpha = 0.25f), RoundedCornerShape(12.dp))
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(
                                    text = "Firebase Web API Key saved",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = Emerald600
                                )
                                TextButton(onClick = { showApiKeyField = true }) {
                                    Text("Edit Key")
                                }
                            }
                        }
                    } else {
                        OutlinedTextField(
                            value = apiKeyDraft,
                            onValueChange = {
                                apiKeyDraft = it
                                onClearCloudError()
                            },
                            label = { Text("Firebase Web API Key (Saved Permanently)") },
                            placeholder = { Text("AIzaSy...") },
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            singleLine = true,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("cloud_api_key_input")
                        )
                    }
                    OutlinedTextField(
                        value = emailDraft,
                        onValueChange = {
                            emailDraft = it
                            onClearCloudError()
                        },
                        label = { Text("Retailer Email") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email),
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cloud_email_input")
                    )
                    OutlinedTextField(
                        value = passwordDraft,
                        onValueChange = {
                            passwordDraft = it
                            onClearCloudError()
                        },
                        label = { Text("Password (min 6 chars)") },
                        visualTransformation = if (showPassword) VisualTransformation.None else PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        trailingIcon = {
                            IconButton(onClick = { showPassword = !showPassword }) {
                                Icon(
                                    imageVector = if (showPassword) Icons.Filled.VisibilityOff else Icons.Filled.Visibility,
                                    contentDescription = if (showPassword) "Hide password" else "Show password"
                                )
                            }
                        },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("cloud_password_input")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Button(
                            onClick = { onSignInCloud(apiKeyDraft, emailDraft, passwordDraft) },
                            enabled = !uiState.isCloudBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cloud_signin_button")
                        ) {
                            if (uiState.isCloudBusy) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(18.dp),
                                    strokeWidth = 2.dp,
                                    color = MaterialTheme.colorScheme.onPrimary
                                )
                            } else {
                                Text("Sign In")
                            }
                        }
                        OutlinedButton(
                            onClick = { onSignUpCloud(apiKeyDraft, emailDraft, passwordDraft) },
                            enabled = !uiState.isCloudBusy,
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("cloud_signup_button")
                        ) {
                            Text("Create Account")
                        }
                    }
                }
            }

            uiState.cloudError?.let { err ->
                Text(
                    text = err,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

