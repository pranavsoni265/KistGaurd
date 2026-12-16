package com.example.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CloudDone
import androidx.compose.material.icons.filled.CloudOff
import androidx.compose.material.icons.filled.CloudSync
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.LockOpen
import androidx.compose.material.icons.filled.MarkEmailRead
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.Payments
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.QrCode2
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material.icons.filled.Verified
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import com.example.data.EnrollmentStatus
import com.example.data.FinancedDeviceRecord
import com.example.data.PaymentMethod
import com.example.data.PolicyStatus
import com.example.data.RetailerGenerators
import com.example.data.RetailerProfile
import com.example.dpc.OfflineUnlockCodec
import com.example.dpc.QrProvisioningUtils
import com.example.ui.RetailerUiState
import com.example.ui.theme.Amber600
import com.example.ui.theme.Crimson600
import com.example.ui.theme.Cyan500
import com.example.ui.theme.Emerald400
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Indigo600
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.Navy900
import com.example.ui.theme.Teal600
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.text.NumberFormat
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RetailerDevicesScreen(
    uiState: RetailerUiState,
    contentPadding: PaddingValues,
    onSearchChange: (String) -> Unit,
    onStatusFilterChange: (PolicyStatus?) -> Unit,
    onSelectDevice: (String) -> Unit,
    onOpenSimulator: (String) -> Unit,
    onCreateDemoDevice: () -> Unit,
    onRegisterDevice: (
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
        onCreated: (String) -> Unit
    ) -> String?,
    onUpdateApkDownloadUrl: (String) -> String?,
    onUpdateQrConfig: (
        apkUrl: String,
        checksumSha256: String?,
        wifiSsid: String?,
        wifiPassword: String?,
        useMobileData: Boolean?,
        silent: Boolean
    ) -> String? = { url, _, _, _, _, _ -> onUpdateApkDownloadUrl(url) },
    onIssueCommand: (deviceId: String, status: PolicyStatus, title: String?, message: String?) -> Unit,
    onMarkEnrolled: (deviceId: String) -> Unit,
    onUpdateRestrictions: (String, Boolean, Boolean, Boolean, Boolean) -> Unit,
    onRecordPayment: (String, Double, PaymentMethod, String, String, Boolean) -> String?,
    onDeleteReleased: (String) -> Unit,
    onCopyMessage: (String) -> Unit,
    onSyncCloudNow: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onOpenCloudSettings: () -> Unit
) {
    val context = LocalContext.current
    var showRegisterDialog by rememberSaveable { mutableStateOf(false) }
    var activeDetailDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var qrPreviewDeviceId by rememberSaveable { mutableStateOf<String?>(null) }
    var paymentDialogDeviceId by rememberSaveable { mutableStateOf<String?>(null) }

    val filteredDevices = remember(uiState.devices, uiState.searchQuery, uiState.statusFilter) {
        uiState.devices.filter { device ->
            val matchesFilter = uiState.statusFilter == null || device.policyStatus == uiState.statusFilter
            val q = uiState.searchQuery.trim().lowercase()
            val matchesSearch = q.isEmpty() ||
                device.customerName.lowercase().contains(q) ||
                device.deviceModel.lowercase().contains(q) ||
                device.deviceBrand.lowercase().contains(q) ||
                device.imei1.contains(q) ||
                device.activationKey.lowercase().contains(q)
            matchesFilter && matchesSearch
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 720.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(start = 18.dp, end = 18.dp, top = 14.dp, bottom = 92.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Cloud Sync Status Banner
            item {
                CloudSyncStatusBanner(
                    uiState = uiState,
                    onSyncCloudNow = onSyncCloudNow,
                    onGoogleSignIn = onGoogleSignIn,
                    onOpenCloudSettings = onOpenCloudSettings
                )
            }

            // Retailer Portfolio Overview Hero Card
            item {
                PortfolioOverviewCard(
                    uiState = uiState,
                    onRegisterClick = { showRegisterDialog = true },
                    onCreateDemoClick = onCreateDemoDevice
                )
            }

            // Search & Filter Row
            item {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = uiState.searchQuery,
                        onValueChange = onSearchChange,
                        placeholder = { Text("Search customer, IMEI, model, or key...") },
                        leadingIcon = {
                            Icon(imageVector = Icons.Filled.Search, contentDescription = "Search")
                        },
                        trailingIcon = {
                            if (uiState.searchQuery.isNotEmpty()) {
                                IconButton(onClick = { onSearchChange("") }) {
                                    Icon(imageVector = Icons.Filled.Close, contentDescription = "Clear search")
                                }
                            }
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("retailer_search_input")
                    )

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        FilterChip(
                            selected = uiState.statusFilter == null,
                            onClick = { onStatusFilterChange(null) },
                            label = { Text("All (${uiState.totalCount})") }
                        )
                        FilterChip(
                            selected = uiState.statusFilter == PolicyStatus.ACTIVE,
                            onClick = { onStatusFilterChange(PolicyStatus.ACTIVE) },
                            label = { Text("Active (${uiState.activeCount})") }
                        )
                        FilterChip(
                            selected = uiState.statusFilter == PolicyStatus.WARNING,
                            onClick = { onStatusFilterChange(PolicyStatus.WARNING) },
                            label = { Text("Reminder (${uiState.warningCount})") }
                        )
                        FilterChip(
                            selected = uiState.statusFilter == PolicyStatus.LOCKED,
                            onClick = { onStatusFilterChange(PolicyStatus.LOCKED) },
                            label = { Text("Locked (${uiState.lockedCount})") }
                        )
                        FilterChip(
                            selected = uiState.statusFilter == PolicyStatus.RELEASED,
                            onClick = { onStatusFilterChange(PolicyStatus.RELEASED) },
                            label = { Text("NOC (${uiState.releasedCount})") }
                        )
                    }
                }
            }

            if (filteredDevices.isEmpty()) {
                item {
                    EmptyRetailerDevicesCard(
                        hasAnyDevices = uiState.devices.isNotEmpty(),
                        onRegisterClick = { showRegisterDialog = true },
                        onCreateDemoClick = onCreateDemoDevice
                    )
                }
            } else {
                items(items = filteredDevices, key = { it.id }) { device ->
                    FinancedDeviceCard(
                        device = device,
                        isSelected = device.id == uiState.selectedDevice?.id,
                        onOpenDetails = {
                            onSelectDevice(device.id)
                            activeDetailDeviceId = device.id
                        },
                        onQuickLockUnlock = {
                            val next = if (device.policyStatus == PolicyStatus.LOCKED) {
                                PolicyStatus.ACTIVE
                            } else {
                                PolicyStatus.LOCKED
                            }
                            onIssueCommand(device.id, next, null, null)
                        },
                        onShowQr = { qrPreviewDeviceId = device.id },
                        onOpenLiveDemo = {
                            onSelectDevice(device.id)
                            onOpenSimulator(device.id)
                        }
                    )
                }
            }
        }

        FloatingActionButton(
            onClick = { showRegisterDialog = true },
            containerColor = MaterialTheme.colorScheme.primary,
            contentColor = MaterialTheme.colorScheme.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("add_financed_device_fab")
        ) {
            Icon(imageVector = Icons.Filled.Add, contentDescription = "Register Financed Phone")
        }
    }

    if (showRegisterDialog) {
        RegisterFinancedDeviceDialog(
            onDismiss = { showRegisterDialog = false },
            onRegister = { name, phone, brand, model, imei1, imei2, price, down, tenure, due ->
                val err = onRegisterDevice(name, phone, brand, model, imei1, imei2, price, down, tenure, due) { createdId ->
                    qrPreviewDeviceId = createdId
                }
                if (err == null) {
                    showRegisterDialog = false
                }
                err
            }
        )
    }

    val detailDevice = uiState.devices.firstOrNull { it.id == activeDetailDeviceId }
    if (detailDevice != null) {
        ModalBottomSheet(
            onDismissRequest = { activeDetailDeviceId = null },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ) {
            DeviceManagementSheet(
                device = detailDevice,
                profile = uiState.profile,
                onIssueCommand = { status, title, msg ->
                    onIssueCommand(detailDevice.id, status, title, msg)
                },
                onMarkEnrolled = { onMarkEnrolled(detailDevice.id) },
                onUpdateRestrictions = { fr, sb, usb, un ->
                    onUpdateRestrictions(detailDevice.id, fr, sb, usb, un)
                },
                onOpenPaymentDialog = { paymentDialogDeviceId = detailDevice.id },
                onShowQr = { qrPreviewDeviceId = detailDevice.id },
                onOpenLiveDemo = {
                    activeDetailDeviceId = null
                    onSelectDevice(detailDevice.id)
                    onOpenSimulator(detailDevice.id)
                },
                onDeleteReleased = {
                    activeDetailDeviceId = null
                    onDeleteReleased(detailDevice.id)
                },
                onCopyMessage = onCopyMessage
            )
        }
    }

    val qrDevice = uiState.devices.firstOrNull { it.id == qrPreviewDeviceId }
    if (qrDevice != null) {
        ProvisioningQrDialog(
            profile = uiState.profile,
            device = qrDevice,
            onDismiss = { qrPreviewDeviceId = null },
            onSaveQrConfig = onUpdateQrConfig,
            onCopy = { label, value ->
                copyValue(context, label, value)
                onCopyMessage("Copied $label")
            }
        )
    }

    val paymentDevice = uiState.devices.firstOrNull { it.id == paymentDialogDeviceId }
    if (paymentDevice != null) {
        RecordPaymentDialog(
            device = paymentDevice,
            onDismiss = { paymentDialogDeviceId = null },
            onSubmit = { amount, method, ref, notes, autoUnlock ->
                val err = onRecordPayment(paymentDevice.id, amount, method, ref, notes, autoUnlock)
                if (err == null) {
                    paymentDialogDeviceId = null
                }
                err
            }
        )
    }
}

@Composable
private fun CloudSyncStatusBanner(
    uiState: RetailerUiState,
    onSyncCloudNow: () -> Unit,
    onGoogleSignIn: () -> Unit,
    onOpenCloudSettings: () -> Unit
) {
    val containerColor: Color
    val borderColor: Color
    val accentColor: Color
    val icon = if (uiState.isCloudSyncActive) Icons.Filled.CloudDone else Icons.Filled.CloudOff

    if (uiState.isCloudSyncActive) {
        containerColor = Emerald600.copy(alpha = 0.10f)
        borderColor = Emerald600.copy(alpha = 0.35f)
        accentColor = Emerald600
    } else {
        containerColor = Indigo600.copy(alpha = 0.10f)
        borderColor = Indigo600.copy(alpha = 0.35f)
        accentColor = Indigo600
    }

    Surface(
        color = containerColor,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, borderColor, RoundedCornerShape(16.dp))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = accentColor,
                    modifier = Modifier.size(22.dp)
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = when {
                            uiState.isCloudSyncActive -> "Cloud Sync Active"
                            !uiState.isFirebaseConfigured -> "Local Mode (Firebase Config Missing)"
                            else -> "Connect Google Cloud Sync"
                        },
                        style = MaterialTheme.typography.labelLarge,
                        color = accentColor
                    )
                    Text(
                        text = when {
                            uiState.isCloudSyncActive ->
                                "${uiState.cloudAccount.email.ifBlank { uiState.cloudAccount.displayName }} · Live across phones"
                            !uiState.isFirebaseConfigured ->
                                "Export APK from AI Studio or add GOOGLE_SERVICES_JSON secret in GitHub for Cloud Sync."
                            else ->
                                "1-tap Google Sign-In to control real customer phones"
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }

                if (uiState.isCloudBusy) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(22.dp),
                        strokeWidth = 2.5.dp,
                        color = accentColor
                    )
                } else if (uiState.isCloudSyncActive) {
                    OutlinedButton(
                        onClick = onSyncCloudNow,
                        shape = RoundedCornerShape(10.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier
                            .heightIn(min = 48.dp)
                            .testTag("cloud_banner_sync_button")
                    ) {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Sync", style = MaterialTheme.typography.labelMedium, maxLines = 1)
                    }
                }
            }

            if (!uiState.isCloudBusy && !uiState.isCloudSyncActive) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Button(
                        onClick = onGoogleSignIn,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier
                            .weight(1f)
                            .heightIn(min = 48.dp)
                            .testTag("cloud_banner_google_signin_button")
                    ) {
                        Icon(Icons.Filled.CloudSync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Google Sign-In", style = MaterialTheme.typography.labelLarge, maxLines = 1)
                    }
                    OutlinedButton(
                        onClick = onOpenCloudSettings,
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.heightIn(min = 48.dp)
                    ) {
                        Text("Setup", style = MaterialTheme.typography.labelLarge, maxLines = 1)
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

@Composable
private fun PortfolioOverviewCard(
    uiState: RetailerUiState,
    onRegisterClick: () -> Unit,
    onCreateDemoClick: () -> Unit
) {
    val portfolioText = remember(uiState.totalPendingPortfolio) {
        NumberFormat.getCurrencyInstance(Locale("en", "IN"))
            .format(uiState.totalPendingPortfolio)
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
                    colors = listOf(Indigo600.copy(alpha = 0.42f), Color.Transparent),
                    center = Offset(size.width * 0.9f, size.height * 0.15f),
                    radius = size.width * 0.72f
                ),
                center = Offset(size.width * 0.9f, size.height * 0.15f),
                radius = size.width * 0.72f
            )
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(Cyan500.copy(alpha = 0.22f), Color.Transparent),
                    center = Offset(size.width * 0.1f, size.height * 0.9f),
                    radius = size.width * 0.55f
                ),
                center = Offset(size.width * 0.1f, size.height * 0.9f),
                radius = size.width * 0.55f
            )
        }

        Column(
            modifier = Modifier.padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = uiState.profile.shopName,
                        style = MaterialTheme.typography.labelMedium,
                        color = Cyan500
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = portfolioText,
                        style = MaterialTheme.typography.displaySmall,
                        color = Color.White
                    )
                    Text(
                        text = "Pending EMI Portfolio · ${uiState.totalCount} Devices",
                        style = MaterialTheme.typography.bodySmall,
                        color = Color(0xFF94A3B8)
                    )
                }

                Surface(
                    color = Emerald400.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text(
                        text = "${uiState.lockedCount} LOCKED",
                        style = MaterialTheme.typography.labelSmall,
                        color = if (uiState.lockedCount > 0) Color(0xFFF87171) else Emerald400,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                StatPill("Pending", uiState.pendingCount.toString(), Color(0xFF818CF8), Modifier.weight(1f))
                StatPill("Active", uiState.activeCount.toString(), Emerald400, Modifier.weight(1f))
                StatPill("Locked", uiState.lockedCount.toString(), Color(0xFFF87171), Modifier.weight(1f))
                StatPill("NOC", uiState.releasedCount.toString(), Color(0xFF2DD4BF), Modifier.weight(1f))
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Button(
                    onClick = onRegisterClick,
                    shape = RoundedCornerShape(14.dp),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("hero_register_device_button")
                ) {
                    Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Register Phone",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
                OutlinedButton(
                    onClick = onCreateDemoClick,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 10.dp, vertical = 10.dp),
                    modifier = Modifier
                        .weight(1f)
                        .heightIn(min = 48.dp)
                        .testTag("hero_demo_device_button")
                ) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text(
                        text = "Demo Device",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }
        }
    }
}

@Composable
private fun StatPill(label: String, value: String, color: Color, modifier: Modifier = Modifier) {
    Surface(
        color = Color.White.copy(alpha = 0.06f),
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 4.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(text = value, style = MaterialTheme.typography.titleMedium, color = color, maxLines = 1)
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = Color(0xFF94A3B8),
                maxLines = 1,
                softWrap = false
            )
        }
    }
}

@Composable
private fun FinancedDeviceCard(
    device: FinancedDeviceRecord,
    isSelected: Boolean,
    onOpenDetails: () -> Unit,
    onQuickLockUnlock: () -> Unit,
    onShowQr: () -> Unit,
    onOpenLiveDemo: () -> Unit
) {
    val isPendingLink = device.enrollmentStatus == EnrollmentStatus.PENDING &&
        device.policyStatus != PolicyStatus.RELEASED
    val (statusColor, statusLabel) = when {
        device.policyStatus == PolicyStatus.RELEASED -> Teal600 to "NOC RELEASED"
        device.policyStatus == PolicyStatus.LOCKED -> Crimson600 to "LOCKED"
        device.policyStatus == PolicyStatus.WARNING -> Amber600 to "REMINDER"
        isPendingLink -> Indigo600 to "PENDING LINK"
        else -> Emerald600 to "ACTIVE"
    }

    val progress = if (device.tenureMonths > 0) {
        device.paidInstallments.toFloat() / device.tenureMonths.toFloat()
    } else {
        0f
    }

    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        modifier = Modifier
            .fillMaxWidth()
            .border(
                width = if (isSelected) 1.5.dp else 1.dp,
                color = if (isSelected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = RoundedCornerShape(20.dp)
            )
            .clickable(onClick = onOpenDetails)
            .testTag("device_card_${device.id}")
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.Top
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.weight(1f)
                ) {
                    Box(
                        modifier = Modifier
                            .size(42.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(statusColor.copy(alpha = 0.14f)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PhoneAndroid,
                            contentDescription = null,
                            tint = statusColor,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                    Column {
                        Text(
                            text = device.customerName,
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = "${device.deviceBrand} ${device.deviceModel}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }

                Surface(
                    color = statusColor.copy(alpha = 0.14f),
                    shape = RoundedCornerShape(999.dp)
                ) {
                    Text(
                        text = statusLabel,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColor,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text(
                    text = "Key: ${device.activationKey}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.primary
                )
                Text(
                    text = "IMEI: ${device.imei1}",
                    style = MaterialTheme.typography.labelSmall,
                    fontFamily = JetBrainsMonoFamily,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Icon(
                    imageVector = if (isPendingLink) Icons.Filled.QrCode2 else Icons.Filled.Verified,
                    contentDescription = null,
                    tint = if (isPendingLink) Indigo600 else statusColor,
                    modifier = Modifier.size(14.dp)
                )
                Text(
                    text = when {
                        device.enrollmentStatus == EnrollmentStatus.RELEASED -> "NOC issued · Handset released"
                        isPendingLink -> "Not linked to customer phone yet · Scan QR or enter Key in DPC"
                        else -> "Linked to customer phone · DPC enrolled"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (isPendingLink) Indigo600 else MaterialTheme.colorScheme.onSurfaceVariant
                )
            }

            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "EMI ${device.paidInstallments}/${device.tenureMonths} · ₹${device.monthlyEmi.toInt()}/mo",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "Due ${device.nextDueDate}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    color = statusColor,
                    trackColor = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(999.dp))
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (device.policyStatus != PolicyStatus.RELEASED) {
                    Button(
                        onClick = onQuickLockUnlock,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = if (device.policyStatus == PolicyStatus.LOCKED) {
                                Emerald600
                            } else {
                                Crimson600
                            },
                            contentColor = Color.White
                        ),
                        shape = RoundedCornerShape(12.dp),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                        modifier = Modifier
                            .weight(1f)
                            .height(42.dp)
                            .testTag("quick_lock_button_${device.id}")
                    ) {
                        Icon(
                            imageVector = if (device.policyStatus == PolicyStatus.LOCKED) {
                                Icons.Filled.LockOpen
                            } else {
                                Icons.Filled.Lock
                            },
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(
                            text = if (device.policyStatus == PolicyStatus.LOCKED) "Unlock" else "Lock Now",
                            style = MaterialTheme.typography.labelMedium
                        )
                    }
                }

                OutlinedButton(
                    onClick = onShowQr,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("qr_button_${device.id}")
                ) {
                    Icon(Icons.Filled.QrCode2, contentDescription = "Provisioning QR", modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("QR", style = MaterialTheme.typography.labelMedium)
                }

                OutlinedButton(
                    onClick = onOpenLiveDemo,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    modifier = Modifier
                        .height(42.dp)
                        .testTag("sim_button_${device.id}")
                ) {
                    Text("Demo", style = MaterialTheme.typography.labelMedium)
                }
            }
        }
    }
}

@Composable
private fun EmptyRetailerDevicesCard(
    hasAnyDevices: Boolean,
    onRegisterClick: () -> Unit,
    onCreateDemoClick: () -> Unit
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
                text = if (hasAnyDevices) "No Matching Devices" else "No Financed Phones Registered",
                style = MaterialTheme.typography.titleLarge
            )
            Text(
                text = if (hasAnyDevices) {
                    "Try clearing your search or status filter."
                } else {
                    "Register a customer handset to generate an Activation Key & Android Enterprise Provisioning QR, or create a 1-tap Demo Device to test Lock/Unlock."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (!hasAnyDevices) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Button(
                        onClick = onRegisterClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Register Phone")
                    }
                    OutlinedButton(
                        onClick = onCreateDemoClick,
                        modifier = Modifier
                            .weight(1f)
                            .height(48.dp)
                    ) {
                        Text("Create Demo")
                    }
                }
            }
        }
    }
}

@Composable
private fun DeviceManagementSheet(
    device: FinancedDeviceRecord,
    profile: RetailerProfile,
    onIssueCommand: (PolicyStatus, String?, String?) -> Unit,
    onMarkEnrolled: () -> Unit,
    onUpdateRestrictions: (Boolean, Boolean, Boolean, Boolean) -> Unit,
    onOpenPaymentDialog: () -> Unit,
    onShowQr: () -> Unit,
    onOpenLiveDemo: () -> Unit,
    onDeleteReleased: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var lockMessageDraft by remember(device.id, device.lockMessage) { mutableStateOf(device.lockMessage) }
    var disableReset by remember(device.id, device.disableFactoryReset) { mutableStateOf(device.disableFactoryReset) }
    var disableSafe by remember(device.id, device.disableSafeBoot) { mutableStateOf(device.disableSafeBoot) }
    var disableUsb by remember(device.id, device.disableUsbTransfer) { mutableStateOf(device.disableUsbTransfer) }
    var disableUninstall by remember(device.id, device.disableUninstall) { mutableStateOf(device.disableUninstall) }

    val isReleased = device.policyStatus == PolicyStatus.RELEASED

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "${device.deviceBrand} ${device.deviceModel}",
                    style = MaterialTheme.typography.headlineSmall
                )
                Text(
                    text = "${device.customerName} · ${device.customerPhone}",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            OutlinedButton(onClick = onOpenLiveDemo) {
                Text("Open Live Demo")
            }
        }

        CopyableCredentialRow(
            label = "Activation Key & Policy Token",
            value = "${device.activationKey} · ${device.policyToken}",
            testTag = "copy_sheet_token",
            onCopy = {
                copyValue(context, "policyToken", device.policyToken)
                onCopyMessage("Copied policyToken (${device.activationKey})")
            }
        )

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Button(
                onClick = onShowQr,
                shape = RoundedCornerShape(12.dp),
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp)
            ) {
                Icon(Icons.Filled.QrCode2, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text("Provision QR")
            }
            if (!isReleased) {
                Button(
                    onClick = onOpenPaymentDialog,
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.Payments, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Record EMI")
                }
            }
        }

        if (device.enrollmentStatus == EnrollmentStatus.PENDING) {
            OutlinedButton(
                onClick = onMarkEnrolled,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Mark Handset as Enrolled (Device Owner Ready)")
            }
        }

        if (!isReleased) {
            HorizontalDivider()
            Text(text = "Remote DPC Commands", style = MaterialTheme.typography.titleMedium)

            OutlinedTextField(
                value = lockMessageDraft,
                onValueChange = { lockMessageDraft = it },
                label = { Text("Customer Lock / Reminder Message") },
                minLines = 2,
                maxLines = 3,
                modifier = Modifier.fillMaxWidth()
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Button(
                    onClick = {
                        onIssueCommand(PolicyStatus.LOCKED, profile.defaultLockTitle, lockMessageDraft)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Crimson600),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.Lock, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Lock")
                }
                Button(
                    onClick = {
                        onIssueCommand(PolicyStatus.WARNING, "EMI Payment Reminder", lockMessageDraft)
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Amber600),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.NotificationsActive, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Remind")
                }
                Button(
                    onClick = {
                        onIssueCommand(PolicyStatus.ACTIVE, "Device Active", "EMI payment verified. Access restored.")
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = Emerald600),
                    modifier = Modifier
                        .weight(1f)
                        .height(48.dp)
                ) {
                    Icon(Icons.Filled.LockOpen, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("Unlock")
                }
            }

            HorizontalDivider()
            val offlineUnlockPin = remember(device.policyToken, device.activationKey, device.commandVersion) {
                OfflineUnlockCodec.formatPinDisplay(
                    OfflineUnlockCodec.generateOfflineUnlockCode(
                        policyToken = device.policyToken,
                        activationKey = device.activationKey,
                        commandVersion = device.commandVersion
                    )
                )
            }
            val offlineLockPin = remember(device.policyToken, device.activationKey, device.commandVersion) {
                OfflineUnlockCodec.formatPinDisplay(
                    OfflineUnlockCodec.generateOfflineLockCode(
                        policyToken = device.policyToken,
                        activationKey = device.activationKey,
                        commandVersion = device.commandVersion
                    )
                )
            }

            Text(text = "Offline Lock & Unlock PINs (Today)", style = MaterialTheme.typography.titleMedium)
            Text(
                text = "Customer phone automatically offline-locks after ${device.nextDueDate}. Read the 8-digit Offline PIN below over phone call/SMS when customer has no internet.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            CopyableCredentialRow(
                label = "Offline Unlock PIN (Valid Today)",
                value = offlineUnlockPin,
                testTag = "copy_offline_unlock_pin",
                onCopy = {
                    val raw = offlineUnlockPin.filter(Char::isDigit)
                    copyValue(context, "Offline Unlock PIN", raw)
                    onCopyMessage("Copied Offline Unlock PIN: $offlineUnlockPin")
                }
            )

            CopyableCredentialRow(
                label = "Offline Lock PIN (Valid Today)",
                value = offlineLockPin,
                testTag = "copy_offline_lock_pin",
                onCopy = {
                    val raw = offlineLockPin.filter(Char::isDigit)
                    copyValue(context, "Offline Lock PIN", raw)
                    onCopyMessage("Copied Offline Lock PIN: $offlineLockPin")
                }
            )

            HorizontalDivider()
            Text(text = "Hardware Tamper Protection", style = MaterialTheme.typography.titleMedium)

            RestrictionToggleRow("Block Factory Reset", disableReset) { disableReset = it }
            RestrictionToggleRow("Block Safe Boot", disableSafe) { disableSafe = it }
            RestrictionToggleRow("Block USB File Transfer & ADB", disableUsb) { disableUsb = it }
            RestrictionToggleRow("Block App Uninstall", disableUninstall) { disableUninstall = it }

            OutlinedButton(
                onClick = {
                    onUpdateRestrictions(disableReset, disableSafe, disableUsb, disableUninstall)
                },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Push Restriction Policy")
            }

            Button(
                onClick = {
                    onIssueCommand(
                        PolicyStatus.RELEASED,
                        "NOC Released",
                        "Full EMI paid! Device Owner restrictions released."
                    )
                },
                colors = ButtonDefaults.buttonColors(containerColor = Teal600),
                modifier = Modifier
                    .fillMaxWidth()
                    .height(48.dp)
            ) {
                Icon(Icons.Filled.Verified, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(modifier = Modifier.width(8.dp))
                Text("Issue NOC & Permanently Release Phone")
            }
        } else {
            OutlinedButton(
                onClick = onDeleteReleased,
                colors = ButtonDefaults.outlinedButtonColors(contentColor = Crimson600),
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Remove Completed NOC Record")
            }
        }

        if (device.payments.isNotEmpty()) {
            HorizontalDivider()
            Text(text = "Payment Ledger (${device.payments.size})", style = MaterialTheme.typography.titleMedium)
            device.payments.take(5).forEach { pay ->
                val dateLabel = SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(pay.paidAtMillis))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = "EMI #${pay.installmentNumber} · ${pay.paymentMethod.label} ($dateLabel)",
                        style = MaterialTheme.typography.bodySmall
                    )
                    Text(
                        text = "₹${pay.amount.toInt()}",
                        style = MaterialTheme.typography.labelMedium,
                        color = Emerald600
                    )
                }
            }
        }

        if (device.commands.isNotEmpty()) {
            HorizontalDivider()
            Text(text = "Command Audit (${device.commands.size})", style = MaterialTheme.typography.titleMedium)
            device.commands.take(5).forEach { cmd ->
                val timeLabel = SimpleDateFormat("dd MMM · hh:mm a", Locale.getDefault()).format(Date(cmd.issuedAtMillis))
                Column {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween
                    ) {
                        Text(cmd.commandType.label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                        Text(timeLabel, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Text(cmd.message, style = MaterialTheme.typography.bodySmall)
                }
            }
        }

        Spacer(modifier = Modifier.height(24.dp))
    }
}

@Composable
private fun RestrictionToggleRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(text = label, style = MaterialTheme.typography.bodyMedium)
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun ProvisioningQrDialog(
    profile: RetailerProfile,
    device: FinancedDeviceRecord,
    onDismiss: () -> Unit,
    onSaveQrConfig: (
        apkUrl: String,
        checksumSha256: String?,
        wifiSsid: String?,
        wifiPassword: String?,
        useMobileData: Boolean?,
        silent: Boolean
    ) -> String?,
    onCopy: (String, String) -> Unit
) {
    val scope = rememberCoroutineScope()
    var apkUrlDraft by remember(profile.dpcApkUrl) { mutableStateOf(profile.dpcApkUrl) }
    var checksumDraft by remember(profile.dpcChecksumSha256) { mutableStateOf(profile.dpcChecksumSha256) }
    var wifiSsidDraft by remember(profile.wifiSsid) { mutableStateOf(profile.wifiSsid) }
    var wifiPassDraft by remember(profile.wifiPassword) { mutableStateOf(profile.wifiPassword) }
    var apkUrlError by remember { mutableStateOf<String?>(null) }
    var isTestingLink by remember { mutableStateOf(false) }
    var linkTestMessage by remember { mutableStateOf<String?>(null) }
    var linkTestSuccess by remember { mutableStateOf<Boolean?>(null) }
    val isPlaceholderUrl = profile.dpcApkUrl.contains("kistguard.app", ignoreCase = true) ||
        !profile.dpcApkUrl.startsWith("https://")
    val isRedirectProneGithubRelease = apkUrlDraft.trim().contains("/releases/download/", ignoreCase = true)

    val hasPendingEdits = apkUrlDraft.trim() != profile.dpcApkUrl ||
        checksumDraft.trim().trimEnd('=') != profile.dpcChecksumSha256.trim().trimEnd('=') ||
        wifiSsidDraft.trim() != profile.wifiSsid.trim() ||
        wifiPassDraft != profile.wifiPassword

    LaunchedEffect(profile.dpcApkUrl) {
        if (profile.dpcApkUrl.startsWith("https://")) {
            val result = checkApkUrlAndChecksum(profile.dpcApkUrl)
            val remoteSha = result.hostedChecksum
            if (!remoteSha.isNullOrBlank() &&
                remoteSha != profile.dpcChecksumSha256.trim().trimEnd('=')
            ) {
                checksumDraft = remoteSha
                onSaveQrConfig(profile.dpcApkUrl, remoteSha, null, null, null, true)
                linkTestSuccess = result.ok
                linkTestMessage = "${result.message} · QR Checksum synced!"
            }
        }
    }

    val qrPayload = remember(profile, device) {
        QrProvisioningUtils.buildAndroidEnterpriseProvisioningJson(profile, device)
    }
    val qrBitmap = remember(qrPayload) {
        QrProvisioningUtils.generateQrBitmap(qrPayload, sizePx = 560)
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Android Enterprise Setup QR") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = if (profile.wifiSsid.isNotBlank()) {
                        "Welcome screen par 6-tap karke QR scan karein — phone '${profile.wifiSsid}' Wi-Fi se auto-connect hokar KistGuard DPC install karega."
                    } else {
                        "Welcome screen par 6-tap karke QR scan karein — Setup Wizard pehle Wi-Fi password poochega (ya niche Shop Wi-Fi save karein auto-connect ke liye)."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (qrBitmap != null) {
                    Surface(
                        color = Color.White,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .size(200.dp)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
                    ) {
                        Image(
                            bitmap = qrBitmap.asImageBitmap(),
                            contentDescription = "Android Enterprise Provisioning QR Code",
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(10.dp)
                        )
                    }
                }

                if (isPlaceholderUrl) {
                    Surface(
                        color = Amber600.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Direct download mate niche tamara exported .apk ni real HTTPS URL save karo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Amber600,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                if (isRedirectProneGithubRelease) {
                    Surface(
                        color = Amber600.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "Warning: GitHub Releases links redirect (302) karti he jisse Android Setup Wizard 10 min bad 'Couldn't download the admin app' error de sakta he. Direct raw.githubusercontent.com/.../apk-dist/kistguard-dpc.apk URL use karo.",
                            style = MaterialTheme.typography.bodySmall,
                            color = Amber600,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                OutlinedTextField(
                    value = wifiSsidDraft,
                    onValueChange = { wifiSsidDraft = it },
                    label = { Text("Shop Wi-Fi Name / SSID (Optional)") },
                    placeholder = { Text("Blank = ask Wi-Fi on reset phone") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_wifi_ssid_input")
                )

                OutlinedTextField(
                    value = wifiPassDraft,
                    onValueChange = { wifiPassDraft = it },
                    label = { Text("Shop Wi-Fi Password (Optional)") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_wifi_password_input")
                )

                OutlinedTextField(
                    value = apkUrlDraft,
                    onValueChange = {
                        apkUrlDraft = it
                        apkUrlError = null
                        linkTestMessage = null
                        linkTestSuccess = null
                    },
                    label = { Text("Direct DPC APK HTTPS URL") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_apk_url_input")
                )

                OutlinedTextField(
                    value = checksumDraft,
                    onValueChange = { checksumDraft = it },
                    label = { Text("Hosted APK SHA-256 Checksum") },
                    singleLine = true,
                    textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("qr_checksum_input")
                )

                apkUrlError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }

                if (hasPendingEdits) {
                    Button(
                        onClick = {
                            apkUrlError = onSaveQrConfig(
                                apkUrlDraft,
                                checksumDraft,
                                wifiSsidDraft,
                                wifiPassDraft,
                                false,
                                false
                            )
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 48.dp)
                            .testTag("qr_save_apk_url_button")
                    ) {
                        Text("Save & Update QR Code")
                    }
                }

                OutlinedButton(
                    enabled = !isTestingLink && apkUrlDraft.trim().startsWith("https://"),
                    onClick = {
                        val targetUrl = apkUrlDraft.trim()
                        isTestingLink = true
                        linkTestMessage = null
                        linkTestSuccess = null
                        scope.launch {
                            val result = checkApkUrlAndChecksum(targetUrl)
                            val remoteSha = result.hostedChecksum
                            if (!remoteSha.isNullOrBlank()) {
                                checksumDraft = remoteSha
                                onSaveQrConfig(targetUrl, remoteSha, wifiSsidDraft, wifiPassDraft, false, true)
                                linkTestSuccess = result.ok
                                linkTestMessage = "${result.message} · Checksum synced ($remoteSha)"
                            } else {
                                linkTestSuccess = result.ok
                                linkTestMessage = result.message
                            }
                            isTestingLink = false
                        }
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .testTag("qr_test_apk_url_button")
                ) {
                    if (isTestingLink) {
                        CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Checking Link & Checksum...")
                    } else {
                        Icon(Icons.Filled.Sync, contentDescription = null, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("Test APK Link & Sync Checksum")
                    }
                }

                linkTestMessage?.let { msg ->
                    val statusTint = when (linkTestSuccess) {
                        true -> Emerald600
                        false -> Crimson600
                        null -> Amber600
                    }
                    Surface(
                        color = statusTint.copy(alpha = 0.12f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = msg,
                            style = MaterialTheme.typography.bodySmall,
                            color = statusTint,
                            modifier = Modifier.padding(10.dp)
                        )
                    }
                }

                CopyableCredentialRow(
                    label = "Activation Key",
                    value = device.activationKey,
                    testTag = "qr_copy_activation_key",
                    onCopy = { onCopy("Activation Key", device.activationKey) }
                )

                CopyableCredentialRow(
                    label = "32-char policyToken (for Customer DPC)",
                    value = device.policyToken,
                    testTag = "qr_copy_policy_token",
                    onCopy = { onCopy("policyToken", device.policyToken) }
                )

                OutlinedButton(
                    onClick = { onCopy("QR Provisioning JSON", qrPayload) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Filled.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Copy Full Provisioning JSON")
                }
            }
        },
        confirmButton = {
            Button(
                onClick = onDismiss,
                modifier = Modifier.heightIn(min = 48.dp)
            ) {
                Text("Done")
            }
        }
    )
}

private data class ApkReachabilityResult(
    val ok: Boolean?,
    val message: String,
    val hostedChecksum: String? = null
)

private suspend fun checkApkUrlAndChecksum(url: String): ApkReachabilityResult = withContext(Dispatchers.IO) {
    runCatching {
        val client = OkHttpClient.Builder()
            .followRedirects(false)
            .followSslRedirects(false)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .build()

        val headReq = Request.Builder().url(url).head().build()
        val baseResult = client.newCall(headReq).execute().use { resp ->
            val code = resp.code
            when {
                code in 300..399 -> {
                    val loc = resp.header("Location").orEmpty()
                    ApkReachabilityResult(
                        ok = null,
                        message = "Redirect ($code) detected -> ${loc.take(60)}. Use the direct apk-dist raw URL."
                    )
                }
                code == 200 || code == 206 -> {
                    val len = resp.header("Content-Length")?.toLongOrNull() ?: -1L
                    val sizeInfo = if (len > 0) String.format(Locale.US, " · %.1f MB", len / (1024.0 * 1024.0)) else ""
                    ApkReachabilityResult(
                        ok = true,
                        message = "Direct HTTP $code OK$sizeInfo"
                    )
                }
                code == 405 -> {
                    val rangeReq = Request.Builder().url(url).addHeader("Range", "bytes=0-0").get().build()
                    client.newCall(rangeReq).execute().use { rangeResp ->
                        val rCode = rangeResp.code
                        if (rCode == 200 || rCode == 206) {
                            ApkReachabilityResult(ok = true, message = "Direct HTTP $rCode OK")
                        } else {
                            ApkReachabilityResult(ok = false, message = "HTTP $rCode — APK link not ready.")
                        }
                    }
                }
                code == 404 -> {
                    ApkReachabilityResult(
                        ok = false,
                        message = "HTTP 404 Not Found — Push latest code to GitHub & wait for green tick."
                    )
                }
                else -> {
                    ApkReachabilityResult(ok = false, message = "HTTP $code (${resp.message})")
                }
            }
        }

        if (baseResult.ok == true && url.endsWith(".apk", ignoreCase = true)) {
            val shaUrl = url.dropLast(4) + ".sha256"
            val shaReq = Request.Builder().url(shaUrl).get().build()
            val hostedSha = runCatching {
                client.newCall(shaReq).execute().use { shaResp ->
                    if (shaResp.isSuccessful) {
                        shaResp.body?.string()
                            ?.trim()
                            ?.trimEnd('=')
                            ?.takeIf { it.length in 40..64 && !it.contains(' ') }
                    } else {
                        null
                    }
                }
            }.getOrNull()
            return@runCatching if (hostedSha != null) {
                baseResult.copy(hostedChecksum = hostedSha)
            } else {
                baseResult.copy(
                    ok = null,
                    message = "${baseResult.message} — Push latest code to GitHub once so kistguard-dpc.sha256 syncs with this APK."
                )
            }
        }
        baseResult
    }.getOrElse { ex ->
        ApkReachabilityResult(
            ok = false,
            message = "Network error: ${ex.message ?: "Unable to reach APK server"}"
        )
    }
}

@Composable
private fun RegisterFinancedDeviceDialog(
    onDismiss: () -> Unit,
    onRegister: (
        customerName: String,
        customerPhone: String,
        deviceBrand: String,
        deviceModel: String,
        imei1: String,
        imei2: String,
        totalPrice: Double,
        downPayment: Double,
        tenureMonths: Int,
        nextDueDate: String
    ) -> String?
) {
    var customerName by remember { mutableStateOf("") }
    var customerPhone by remember { mutableStateOf("") }
    var brand by remember { mutableStateOf("") }
    var model by remember { mutableStateOf("") }
    var imei1 by remember { mutableStateOf("") }
    var imei2 by remember { mutableStateOf("") }
    var totalPrice by remember { mutableStateOf("25000") }
    var downPayment by remember { mutableStateOf("5000") }
    var tenureMonths by remember { mutableStateOf("6") }
    var nextDueDate by remember { mutableStateOf(RetailerGenerators.defaultNextMonthDate()) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Register Financed Handset") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = customerName,
                    onValueChange = { customerName = it },
                    label = { Text("Customer Full Name") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = customerPhone,
                    onValueChange = { customerPhone = it },
                    label = { Text("Customer Phone") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = brand,
                        onValueChange = { brand = it },
                        label = { Text("Brand") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = model,
                        onValueChange = { model = it },
                        label = { Text("Model") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                OutlinedTextField(
                    value = imei1,
                    onValueChange = { if (it.length <= 15) imei1 = it.filter(Char::isDigit) },
                    label = { Text("IMEI 1 (15 digits)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = imei2,
                    onValueChange = { if (it.length <= 15) imei2 = it.filter(Char::isDigit) },
                    label = { Text("IMEI 2 (Optional)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = totalPrice,
                        onValueChange = { totalPrice = it },
                        label = { Text("Price (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = downPayment,
                        onValueChange = { downPayment = it },
                        label = { Text("Down (₹)") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = tenureMonths,
                        onValueChange = { tenureMonths = it.filter(Char::isDigit) },
                        label = { Text("Months") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    OutlinedTextField(
                        value = nextDueDate,
                        onValueChange = { nextDueDate = it },
                        label = { Text("First EMI Date") },
                        singleLine = true,
                        modifier = Modifier.weight(1.4f)
                    )
                }

                errorMsg?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val err = onRegister(
                        customerName,
                        customerPhone,
                        brand,
                        model,
                        imei1,
                        imei2,
                        totalPrice.toDoubleOrNull() ?: 0.0,
                        downPayment.toDoubleOrNull() ?: 0.0,
                        tenureMonths.toIntOrNull() ?: 0,
                        nextDueDate
                    )
                    errorMsg = err
                }
            ) {
                Text("Create Key & QR")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}

@Composable
private fun RecordPaymentDialog(
    device: FinancedDeviceRecord,
    onDismiss: () -> Unit,
    onSubmit: (Double, PaymentMethod, String, String, Boolean) -> String?
) {
    var amountStr by remember { mutableStateOf(device.monthlyEmi.toInt().toString()) }
    var method by remember { mutableStateOf(PaymentMethod.UPI) }
    var referenceNo by remember { mutableStateOf("") }
    var notes by remember { mutableStateOf("") }
    var autoUnlock by remember { mutableStateOf(true) }
    var errorMsg by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Record EMI Installment") },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text(
                    text = "${device.customerName} · Installment #${device.paidInstallments + 1} of ${device.tenureMonths}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                OutlinedTextField(
                    value = amountStr,
                    onValueChange = { amountStr = it },
                    label = { Text("Amount Paid (₹)") },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(
                    modifier = Modifier.horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    PaymentMethod.entries.forEach { option ->
                        FilterChip(
                            selected = method == option,
                            onClick = { method = option },
                            label = { Text(option.label) }
                        )
                    }
                }
                OutlinedTextField(
                    value = referenceNo,
                    onValueChange = { referenceNo = it },
                    label = { Text("UPI / Receipt Ref No (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = notes,
                    onValueChange = { notes = it },
                    label = { Text("Notes (Optional)") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = autoUnlock, onCheckedChange = { autoUnlock = it })
                    Text("Auto-unlock handset if locked/warning", style = MaterialTheme.typography.bodySmall)
                }
                errorMsg?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val err = onSubmit(
                        amountStr.toDoubleOrNull() ?: 0.0,
                        method,
                        referenceNo,
                        notes,
                        autoUnlock
                    )
                    errorMsg = err
                }
            ) {
                Text("Save Payment")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
