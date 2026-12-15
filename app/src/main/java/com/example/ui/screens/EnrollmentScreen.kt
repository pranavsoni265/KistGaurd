package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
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
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.ExpandLess
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.outlined.CloudSync
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.Button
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.KistGuardDefaults
import com.example.ui.KistGuardUiState
import com.example.ui.theme.Cyan500
import com.example.ui.theme.Emerald600
import com.example.ui.theme.Indigo600
import com.example.ui.theme.JetBrainsMonoFamily
import com.example.ui.theme.Navy900

@Composable
fun EnrollmentScreen(
    uiState: KistGuardUiState,
    contentPadding: PaddingValues,
    onEnroll: (rawInput: String, projectId: String, databaseId: String) -> Unit,
    onClearError: () -> Unit,
    onActivateDeviceAdmin: () -> Unit,
    onCopyMessage: (String) -> Unit
) {
    val context = LocalContext.current
    var rawTokenInput by rememberSaveable { mutableStateOf("") }
    var projectIdInput by rememberSaveable {
        mutableStateOf(uiState.config.projectId.ifBlank { KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID })
    }
    var databaseIdInput by rememberSaveable {
        mutableStateOf(uiState.config.databaseId.ifBlank { KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID })
    }
    var showBackendSettings by rememberSaveable { mutableStateOf(false) }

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
                .widthIn(max = 600.dp)
                .align(Alignment.TopCenter),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            // Atmospheric Hero Shield Banner
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Navy900)
            ) {
                Canvas(modifier = Modifier.matchParentSize()) {
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Indigo600.copy(alpha = 0.45f), Color.Transparent),
                            center = Offset(size.width * 0.85f, size.height * 0.15f),
                            radius = size.width * 0.7f
                        ),
                        center = Offset(size.width * 0.85f, size.height * 0.15f),
                        radius = size.width * 0.7f
                    )
                    drawCircle(
                        brush = Brush.radialGradient(
                            colors = listOf(Cyan500.copy(alpha = 0.25f), Color.Transparent),
                            center = Offset(size.width * 0.1f, size.height * 0.9f),
                            radius = size.width * 0.55f
                        ),
                        center = Offset(size.width * 0.1f, size.height * 0.9f),
                        radius = size.width * 0.55f
                    )
                }

                Column(modifier = Modifier.padding(22.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(48.dp)
                                .clip(RoundedCornerShape(14.dp))
                                .background(Indigo600.copy(alpha = 0.28f))
                                .border(
                                    1.dp,
                                    Cyan500.copy(alpha = 0.5f),
                                    RoundedCornerShape(14.dp)
                                ),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Shield,
                                contentDescription = "KistGuard Shield",
                                tint = Color.White,
                                modifier = Modifier.size(26.dp)
                            )
                        }
                        Column {
                            Text(
                                text = "KistGuard Android DPC",
                                style = MaterialTheme.typography.headlineSmall,
                                color = Color.White
                            )
                            Text(
                                text = "ZERO-PII FIRESTORE POLICY CLIENT",
                                style = MaterialTheme.typography.labelSmall,
                                color = Cyan500
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(16.dp))

                    Text(
                        text = "Link this financed handset to your KistGuard Retailer Console using the device's 32-char policyToken or Android Enterprise QR Provisioning JSON.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = Color(0xFFCBD5E1)
                    )
                }
            }

            // Enrollment Input Card
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                modifier = Modifier
                    .fillMaxWidth()
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        RoundedCornerShape(22.dp)
                    )
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = "Enroll Handset",
                            style = MaterialTheme.typography.titleLarge
                        )
                        TextButton(
                            onClick = {
                                val clipboard =
                                    context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                                val pasted =
                                    clipboard?.primaryClip?.getItemAt(0)?.coerceToText(context)?.toString()
                                        .orEmpty()
                                if (pasted.isNotBlank()) {
                                    rawTokenInput = pasted
                                    onClearError()
                                } else {
                                    onCopyMessage("Clipboard is empty.")
                                }
                            },
                            modifier = Modifier.testTag("paste_token_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.ContentPaste,
                                contentDescription = "Paste from clipboard",
                                modifier = Modifier.size(16.dp)
                            )
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Paste")
                        }
                    }

                    OutlinedTextField(
                        value = rawTokenInput,
                        onValueChange = {
                            rawTokenInput = it
                            if (uiState.enrollError != null) onClearError()
                        },
                        label = { Text("Policy Token or QR Provisioning JSON") },
                        placeholder = { Text("Paste 32-char policyToken or QR JSON...") },
                        minLines = 2,
                        maxLines = 5,
                        textStyle = MaterialTheme.typography.bodyMedium.copy(
                            fontFamily = JetBrainsMonoFamily
                        ),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("policy_token_input")
                    )

                    AnimatedVisibility(visible = uiState.enrollError != null) {
                        uiState.enrollError?.let { errorMsg ->
                            Surface(
                                color = MaterialTheme.colorScheme.errorContainer,
                                shape = RoundedCornerShape(12.dp),
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    text = errorMsg,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onErrorContainer,
                                    modifier = Modifier.padding(12.dp)
                                )
                            }
                        }
                    }

                    // Collapsible Firestore Backend Config
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp)) {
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
                                        imageVector = Icons.Outlined.CloudSync,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Column {
                                        Text(
                                            text = "Firestore Backend",
                                            style = MaterialTheme.typography.titleSmall
                                        )
                                        Text(
                                            text = projectIdInput,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                                IconButton(
                                    onClick = { showBackendSettings = !showBackendSettings },
                                    modifier = Modifier.testTag("toggle_backend_config_button")
                                ) {
                                    Icon(
                                        imageVector = if (showBackendSettings) {
                                            Icons.Filled.ExpandLess
                                        } else {
                                            Icons.Filled.ExpandMore
                                        },
                                        contentDescription = "Toggle Firestore backend configuration"
                                    )
                                }
                            }

                            AnimatedVisibility(visible = showBackendSettings) {
                                Column(
                                    modifier = Modifier.padding(top = 10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp)
                                ) {
                                    OutlinedTextField(
                                        value = projectIdInput,
                                        onValueChange = { projectIdInput = it },
                                        label = { Text("Firebase Project ID") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("firebase_project_input")
                                    )
                                    OutlinedTextField(
                                        value = databaseIdInput,
                                        onValueChange = { databaseIdInput = it },
                                        label = { Text("Firestore Database ID") },
                                        singleLine = true,
                                        textStyle = MaterialTheme.typography.bodySmall.copy(
                                            fontFamily = JetBrainsMonoFamily
                                        ),
                                        modifier = Modifier
                                            .fillMaxWidth()
                                            .testTag("firestore_database_input")
                                    )
                                    TextButton(
                                        onClick = {
                                            projectIdInput = KistGuardDefaults.DEFAULT_FIREBASE_PROJECT_ID
                                            databaseIdInput = KistGuardDefaults.DEFAULT_FIRESTORE_DATABASE_ID
                                        },
                                        modifier = Modifier.testTag("reset_defaults_button")
                                    ) {
                                        Text("Reset to KistGuard Console Defaults")
                                    }
                                }
                            }
                        }
                    }

                    Button(
                        onClick = { onEnroll(rawTokenInput, projectIdInput, databaseIdInput) },
                        enabled = !uiState.isEnrolling && rawTokenInput.isNotBlank(),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(54.dp)
                            .testTag("verify_and_link_button")
                    ) {
                        if (uiState.isEnrolling) {
                            CircularProgressIndicator(
                                color = MaterialTheme.colorScheme.onPrimary,
                                strokeWidth = 2.dp,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Verifying with Firestore...")
                        } else {
                            Icon(
                                imageVector = Icons.Filled.Link,
                                contentDescription = null,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(modifier = Modifier.width(10.dp))
                            Text("Verify & Link Device")
                        }
                    }
                }
            }

            // Device Owner & Provisioning Readiness Card
            val sys = uiState.systemStatus
            if (sys != null) {
                Card(
                    shape = RoundedCornerShape(22.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    modifier = Modifier
                        .fillMaxWidth()
                        .border(
                            1.dp,
                            MaterialTheme.colorScheme.outlineVariant,
                            RoundedCornerShape(22.dp)
                        )
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Security,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp)
                            )
                            Text(
                                text = "Device Owner Provisioning",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }

                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            StatusMiniChip(
                                label = if (sys.isDeviceOwner) "Device Owner Active" else "Not Device Owner",
                                active = sys.isDeviceOwner,
                                modifier = Modifier.weight(1f)
                            )
                            StatusMiniChip(
                                label = if (sys.isDeviceAdmin) "Device Admin Active" else "Admin Inactive",
                                active = sys.isDeviceAdmin,
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)

                        CopyableCredentialRow(
                            label = "DPC Package Name (dpcPackageName)",
                            value = sys.packageName,
                            testTag = "copy_enroll_pkg_button",
                            onCopy = {
                                copyValue(context, "DPC Package", sys.packageName)
                                onCopyMessage("Copied package name")
                            }
                        )

                        CopyableCredentialRow(
                            label = "APK Signing SHA-256 (dpcChecksumSha256)",
                            value = sys.apkSignatureSha256UrlSafe,
                            testTag = "copy_enroll_sha_button",
                            onCopy = {
                                copyValue(context, "APK SHA-256", sys.apkSignatureSha256UrlSafe)
                                onCopyMessage("Copied SHA-256 checksum for KistGuard Console")
                            }
                        )

                        if (!sys.isDeviceAdmin) {
                            OutlinedButton(
                                onClick = onActivateDeviceAdmin,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(48.dp)
                                    .testTag("enroll_activate_admin_button")
                            ) {
                                Text("Activate Device Admin Permission")
                            }
                        }

                        Row(
                            verticalAlignment = Alignment.Top,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .padding(top = 2.dp)
                                    .size(16.dp)
                            )
                            Text(
                                text = "Copy the Package Name & SHA-256 into your KistGuard Web Console Settings to generate Zero-Touch QR provisioning codes.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }
}

@Composable
internal fun StatusMiniChip(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (active) {
        Emerald600.copy(alpha = 0.14f)
    } else {
        MaterialTheme.colorScheme.surfaceVariant
    }
    val fg = if (active) Emerald600 else MaterialTheme.colorScheme.onSurfaceVariant
    Surface(
        color = bg,
        shape = RoundedCornerShape(12.dp),
        modifier = modifier
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            if (active) {
                Icon(
                    imageVector = Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = fg,
                    modifier = Modifier.size(15.dp)
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(8.dp)
                        .clip(CircleShape)
                        .background(fg.copy(alpha = 0.6f))
                )
            }
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = fg,
                fontWeight = FontWeight.SemiBold,
                maxLines = 1
            )
        }
    }
}

@Composable
internal fun CopyableCredentialRow(
    label: String,
    value: String,
    testTag: String,
    onCopy: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.55f))
            .padding(start = 12.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            Text(
                text = value,
                style = MaterialTheme.typography.labelSmall,
                fontFamily = JetBrainsMonoFamily,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        IconButton(
            onClick = onCopy,
            modifier = Modifier.testTag(testTag)
        ) {
            Icon(
                imageVector = Icons.Filled.ContentCopy,
                contentDescription = "Copy $label",
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

internal fun copyValue(context: Context, label: String, value: String) {
    val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
    clipboard?.setPrimaryClip(ClipData.newPlainText(label, value))
}
