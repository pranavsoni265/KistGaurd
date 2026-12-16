package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AdminPanelSettings
import androidx.compose.material.icons.filled.Code
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.PolicyStatus
import com.example.data.SyncAuditEntry
import com.example.ui.KistGuardUiState
import com.example.ui.theme.Amber600
import com.example.ui.theme.Crimson600
import com.example.ui.theme.Emerald600
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.Teal600
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@Composable
fun DpcToolsScreen(
    uiState: KistGuardUiState,
    contentPadding: PaddingValues,
    onActivateDeviceAdmin: () -> Unit,
    onPreviewLockScreen: () -> Unit,
    onRefreshStatus: () -> Unit,
    onApplyFrpSettings: (String, (String?) -> Unit) -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val context = LocalContext.current
    val sys = uiState.systemStatus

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
            // Live DevicePolicyManager Status Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.AdminPanelSettings,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "DevicePolicyManager Status",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        TextButton(
                            onClick = onRefreshStatus,
                            modifier = Modifier.testTag("refresh_dpc_status_button")
                        ) {
                            Text("Refresh")
                        }
                    }

                    if (sys != null) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusMiniChip(
                                label = if (sys.isDeviceOwner) "Device Owner: YES" else "Device Owner: NO",
                                active = sys.isDeviceOwner,
                                modifier = Modifier.weight(1f)
                            )
                            StatusMiniChip(
                                label = if (sys.isDeviceAdmin) "Admin Active: YES" else "Admin Active: NO",
                                active = sys.isDeviceAdmin,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusMiniChip(
                                label = if (sys.isBackgroundSyncScheduled) "Boot Sync: ON" else "Boot Sync: IDLE",
                                active = sys.isBackgroundSyncScheduled,
                                modifier = Modifier.weight(1f)
                            )
                            StatusMiniChip(
                                label = if (sys.isFrpActive) "FRP Guard: ON (${sys.frpAccountCount})" else "FRP Guard: OFF",
                                active = sys.isFrpActive,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        StatusMiniChip(
                            label = sys.androidVersionLabel,
                            active = true,
                            modifier = Modifier.fillMaxWidth()
                        )

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.PhoneAndroid,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(18.dp)
                            )
                            Text(
                                text = "${sys.deviceModelLabel} · ${uiState.config.projectId}",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }

                        if (!sys.isDeviceAdmin) {
                            Button(
                                onClick = onActivateDeviceAdmin,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("dpc_tools_activate_admin_button")
                            ) {
                                Text("Activate Device Admin")
                            }
                        }
                    }
                }
            }

            // Provisioning & ADB Credentials Card
            if (sys != null) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Terminal,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Console & ADB Provisioning",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        CopyableCredentialRow(
                            label = "dpcPackageName",
                            value = sys.packageName,
                            testTag = "copy_dpc_pkg_button",
                            onCopy = {
                                copyValue(context, "DPC Package", sys.packageName)
                                onCopyMessage("Copied dpcPackageName")
                            }
                        )

                        CopyableCredentialRow(
                            label = "dpcChecksumSha256 (URL-Safe Base64)",
                            value = sys.apkSignatureSha256UrlSafe,
                            testTag = "copy_dpc_checksum_button",
                            onCopy = {
                                copyValue(context, "SHA-256 Checksum", sys.apkSignatureSha256UrlSafe)
                                onCopyMessage("Copied dpcChecksumSha256")
                            }
                        )

                        CopyableCredentialRow(
                            label = "ADB Device Owner Provisioning Command",
                            value = sys.adbSetDeviceOwnerCommand,
                            testTag = "copy_adb_command_button",
                            onCopy = {
                                copyValue(context, "ADB Command", sys.adbSetDeviceOwnerCommand)
                                onCopyMessage("Copied ADB set-device-owner command")
                            }
                        )

                        CopyableCredentialRow(
                            label = "Active Policy Token",
                            value = uiState.config.policyToken.ifBlank { "Not linked" },
                            testTag = "copy_policy_token_button",
                            onCopy = {
                                if (uiState.config.policyToken.isNotBlank()) {
                                    copyValue(context, "Policy Token", uiState.config.policyToken)
                                    onCopyMessage("Copied policyToken")
                                }
                            }
                        )
                    }
                }
            }

            // Enterprise Factory Reset Protection (FRP) Card
            if (sys != null) {
                var frpDraft by remember(uiState.config.frpAccountIds) {
                    mutableStateOf(uiState.config.frpAccountIds)
                }
                var frpError by remember { mutableStateOf<String?>(null) }

                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary
                            )
                            Text(
                                text = "Enterprise FRP (Factory Reset Lock)",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text(
                            text = if (sys.isDeviceOwner) {
                                "Set numeric Google Account User ID(s) allowed to unlock this device after a recovery wipe. Automatically cleared on NOC release."
                            } else {
                                "Requires Device Owner (QR provisioning). Save numeric Google User ID(s) below or include them in the QR setup."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedTextField(
                            value = frpDraft,
                            onValueChange = {
                                frpDraft = it
                                frpError = null
                            },
                            label = { Text("Google Account Numeric User IDs") },
                            placeholder = { Text("103456789012345678901") },
                            supportingText = {
                                Text(
                                    text = frpError ?: "15–25 digit Google ID (from Google People API people/me). Do not enter @gmail.com.",
                                    color = if (frpError != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            },
                            isError = frpError != null,
                            textStyle = MaterialTheme.typography.bodySmall.copy(fontFamily = JetBrainsMonoFamily),
                            minLines = 1,
                            maxLines = 3,
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("dpc_tools_frp_input")
                        )
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Button(
                                onClick = {
                                    onApplyFrpSettings(frpDraft) { err ->
                                        frpError = err
                                    }
                                },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(48.dp)
                                    .testTag("dpc_tools_apply_frp_button")
                            ) {
                                Text(if (sys.isDeviceOwner) "Apply FRP Policy" else "Save FRP IDs")
                            }
                            if (sys.isFrpActive || frpDraft.isNotBlank()) {
                                OutlinedButton(
                                    onClick = {
                                        frpDraft = ""
                                        frpError = null
                                        onApplyFrpSettings("") { err ->
                                            frpError = err
                                        }
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .height(48.dp)
                                        .testTag("dpc_tools_clear_frp_button")
                                ) {
                                    Text("Clear")
                                }
                            }
                        }
                    }
                }
            }

            // Lock Screen Simulator / Preview Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(22.dp))
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text(
                        text = "EMI Lock Screen Verification",
                        style = MaterialTheme.typography.titleMedium
                    )
                    Text(
                        text = "Preview how the full-screen EMI payment lock screen renders with your retailer's shop name, overdue amount, UPI payment link, and support number.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(
                        onClick = onPreviewLockScreen,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("preview_lock_screen_button")
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Lock,
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Preview EMI Lock Screen")
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
fun SyncAuditScreen(
    uiState: KistGuardUiState,
    contentPadding: PaddingValues,
    onReleaseOrUnlink: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var showRawJson by remember { mutableStateOf(false) }
    var showUnlinkDialog by remember { mutableStateOf(false) }

    val isDeviceOwnerLocked = uiState.systemStatus?.isDeviceOwner == true &&
        uiState.policy?.policyStatus != PolicyStatus.RELEASED

    Box(
        modifier = Modifier
            .fillMaxSize()
            .padding(contentPadding)
    ) {
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 640.dp)
                .align(Alignment.TopCenter),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Raw Firestore JSON Inspector
            item {
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(modifier = Modifier.padding(16.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Code,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Text(
                                    text = "Firestore Document Payload",
                                    style = MaterialTheme.typography.titleMedium
                                )
                            }
                            IconButton(
                                onClick = { showRawJson = !showRawJson },
                                modifier = Modifier.testTag("toggle_raw_json_button")
                            ) {
                                Icon(
                                    imageVector = if (showRawJson) Icons.Filled.ExpandLess else Icons.Filled.ExpandMore,
                                    contentDescription = "Toggle raw JSON"
                                )
                            }
                        }

                        AnimatedVisibility(visible = showRawJson) {
                            Column(
                                modifier = Modifier.padding(top = 10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                Surface(
                                    color = MaterialTheme.colorScheme.surfaceVariant,
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(
                                        text = uiState.lastRawJson.ifBlank { "No payload synced yet." },
                                        style = MaterialTheme.typography.labelSmall,
                                        fontFamily = JetBrainsMonoFamily,
                                        modifier = Modifier.padding(12.dp)
                                    )
                                }
                                if (uiState.lastRawJson.isNotBlank()) {
                                    TextButton(
                                        onClick = {
                                            copyValue(context, "Firestore Payload", uiState.lastRawJson)
                                            onCopyMessage("Copied raw Firestore JSON")
                                        },
                                        modifier = Modifier.testTag("copy_raw_json_button")
                                    ) {
                                        Text("Copy JSON Payload")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            // Audit Timeline Header
            item {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.padding(top = 4.dp, start = 4.dp)
                ) {
                    Icon(
                        imageVector = Icons.Filled.History,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                    Text(
                        text = "Policy Sync & Enforcement Audit (${uiState.auditEntries.size})",
                        style = MaterialTheme.typography.titleMedium
                    )
                }
            }

            if (uiState.auditEntries.isEmpty()) {
                item {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            text = "No sync events recorded yet. Tap Sync Now on the Protection tab to poll Firestore.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
            } else {
                items(
                    items = uiState.auditEntries,
                    key = { "${it.timestampMillis}_${it.eventType}_${it.commandVersion}" }
                ) { entry ->
                    AuditLogRow(entry = entry)
                }
            }

            // Unlink / NOC Release Action Card
            item {
                Spacer(modifier = Modifier.height(6.dp))
                Card(
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(20.dp))
                ) {
                    Column(
                        modifier = Modifier.padding(18.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Text(
                            text = "Device Enrollment & NOC Release",
                            style = MaterialTheme.typography.titleMedium
                        )
                        Text(
                            text = if (isDeviceOwnerLocked) {
                                "Unlinking is locked by Device Owner policy until the retailer marks this handset as Released (NOC) in KistGuard Console."
                            } else {
                                "Disconnect this handset from the current policyToken or finalize Device Owner NOC release."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        OutlinedButton(
                            onClick = { showUnlinkDialog = true },
                            enabled = !isDeviceOwnerLocked,
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = MaterialTheme.colorScheme.error
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(48.dp)
                                .testTag("unlink_device_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.LinkOff,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                if (uiState.policy?.policyStatus == PolicyStatus.RELEASED) {
                                    "Release Device Owner & Unlink (NOC)"
                                } else {
                                    "Unlink Policy Token"
                                }
                            )
                        }
                    }
                }
            }
        }
    }

    if (showUnlinkDialog) {
        AlertDialog(
            onDismissRequest = { showUnlinkDialog = false },
            title = { Text("Unlink KistGuard Policy?") },
            text = {
                Text(
                    "This clears the stored policyToken, stops background policy sync, and releases Device Owner restrictions if NOC has been issued."
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showUnlinkDialog = false
                        onReleaseOrUnlink()
                    },
                    modifier = Modifier.testTag("confirm_unlink_button")
                ) {
                    Text("Confirm Unlink")
                }
            },
            dismissButton = {
                TextButton(onClick = { showUnlinkDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
private fun AuditLogRow(entry: SyncAuditEntry) {
    val accent = when (entry.eventType) {
        "LOCK_ENFORCED", "SYNC_ERROR", "OFFLINE_AUTO_LOCKED", "OFFLINE_PIN_LOCKED" -> Crimson600
        "WARNING_ACTIVE" -> Amber600
        "NOC_RELEASED", "NOC_UNLINKED" -> Teal600
        else -> Emerald600
    }
    val formattedTime = remember(entry.timestampMillis) {
        SimpleDateFormat("dd MMM · hh:mm:ss a", Locale.getDefault())
            .format(Date(entry.timestampMillis))
    }

    Surface(
        color = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(16.dp),
        modifier = Modifier
            .fillMaxWidth()
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(16.dp))
    ) {
        Row(
            modifier = Modifier.padding(14.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.Top
        ) {
            Box(
                modifier = Modifier
                    .padding(top = 5.dp)
                    .size(10.dp)
                    .clip(CircleShape)
                    .background(accent)
            )
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = entry.eventType,
                        style = MaterialTheme.typography.labelSmall,
                        color = accent,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        text = formattedTime,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = entry.summary,
                    style = MaterialTheme.typography.bodyMedium
                )
            }
        }
    }
}
