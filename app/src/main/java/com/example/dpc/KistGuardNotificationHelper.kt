package com.example.dpc

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.DevicePolicy
import com.example.data.FinancedDeviceRecord
import com.example.data.PolicyStatus
import java.text.NumberFormat
import java.util.Locale

class KistGuardNotificationHelper(private val context: Context) {
    private val appContext = context.applicationContext

    fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = appContext.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
                ?: return
            val channel = NotificationChannel(
                CHANNEL_ID,
                "EMI Alerts & Lock Status",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Critical EMI due reminders, device lock notices, and unlock confirmations."
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                appContext,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun showPolicyNotification(policy: DevicePolicy, previousStatus: PolicyStatus?) {
        if (!hasNotificationPermission()) return
        ensureChannel()

        val manager = NotificationManagerCompat.from(appContext)
        when (policy.policyStatus) {
            PolicyStatus.WARNING -> {
                val amountFormatted = if (policy.overdueAmount > 0.0) {
                    NumberFormat.getCurrencyInstance(Locale("en", "IN")).format(policy.overdueAmount)
                } else {
                    "EMI Due"
                }
                val title = policy.lockTitle.ifBlank { "EMI Payment Reminder ($amountFormatted)" }
                val body = buildString {
                    append(
                        policy.lockMessage.ifBlank {
                            "Your EMI of $amountFormatted is due on ${policy.nextDueDate.ifBlank { "soon" }}."
                        }
                    )
                    if (policy.shopName.isNotBlank()) {
                        append(" · ${policy.shopName}")
                    }
                }

                val openIntent = PendingIntent.getActivity(
                    appContext,
                    101,
                    Intent(appContext, MainActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_HIGH)
                    .setCategory(NotificationCompat.CATEGORY_REMINDER)
                    .setContentIntent(openIntent)
                    .setAutoCancel(true)

                buildUpiPendingIntent(policy)?.let { upiPendingIntent ->
                    builder.addAction(0, "Pay EMI via UPI", upiPendingIntent)
                }

                notifySafely(manager, NOTIFY_REMINDER_ID, builder.build())
            }

            PolicyStatus.LOCKED -> {
                val title = policy.lockTitle.ifBlank { "Device Locked — EMI Overdue" }
                val body = policy.lockMessage.ifBlank {
                    "Pay your overdue EMI via UPI or contact ${policy.shopName.ifBlank { "your retailer" }} to unlock."
                }
                val lockIntent = PendingIntent.getActivity(
                    appContext,
                    102,
                    Intent(appContext, LockScreenActivity::class.java).apply {
                        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    },
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )

                val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle(title)
                    .setContentText(body)
                    .setStyle(NotificationCompat.BigTextStyle().bigText(body))
                    .setPriority(NotificationCompat.PRIORITY_MAX)
                    .setCategory(NotificationCompat.CATEGORY_ALARM)
                    .setOngoing(true)
                    .setContentIntent(lockIntent)

                buildUpiPendingIntent(policy)?.let { upiPendingIntent ->
                    builder.addAction(0, "Pay EMI & Unlock", upiPendingIntent)
                }

                notifySafely(manager, NOTIFY_REMINDER_ID, builder.build())
            }

            PolicyStatus.ACTIVE -> {
                manager.cancel(NOTIFY_REMINDER_ID)
                if (previousStatus == PolicyStatus.LOCKED || previousStatus == PolicyStatus.WARNING) {
                    val openIntent = PendingIntent.getActivity(
                        appContext,
                        103,
                        Intent(appContext, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                        .setSmallIcon(R.mipmap.ic_launcher)
                        .setContentTitle("EMI Payment Confirmed — Device Unlocked")
                        .setContentText("Thank you! Your ${policy.shopName.ifBlank { "KistGuard" }} handset access is restored.")
                        .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                        .setContentIntent(openIntent)
                        .setAutoCancel(true)
                    notifySafely(manager, NOTIFY_UNLOCK_ID, builder.build())
                }
            }

            PolicyStatus.RELEASED -> {
                manager.cancel(NOTIFY_REMINDER_ID)
                val openIntent = PendingIntent.getActivity(
                    appContext,
                    104,
                    Intent(appContext, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
                    .setSmallIcon(R.mipmap.ic_launcher)
                    .setContentTitle("NOC Issued — Loan Completed")
                    .setContentText("All EMI restrictions have been cleared for ${policy.activationKey}.")
                    .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                    .setContentIntent(openIntent)
                    .setAutoCancel(true)
                notifySafely(manager, NOTIFY_UNLOCK_ID, builder.build())
            }
        }
    }

    fun showTamperAlertNotification(device: FinancedDeviceRecord, reason: String) {
        if (!hasNotificationPermission()) return
        ensureChannel()

        val manager = NotificationManagerCompat.from(appContext)
        val openIntent = PendingIntent.getActivity(
            appContext,
            301,
            Intent(appContext, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val title = "Hard-Reset / Tamper Alert · ${device.customerName}"
        val body = "${device.deviceBrand} ${device.deviceModel} (${device.activationKey}): $reason"
        val builder = NotificationCompat.Builder(appContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_ERROR)
            .setContentIntent(openIntent)
            .setAutoCancel(true)
        notifySafely(manager, NOTIFY_TAMPER_BASE_ID + (device.id.hashCode() and 0xFF), builder.build())
    }

    private fun notifySafely(
        manager: NotificationManagerCompat,
        id: Int,
        notification: android.app.Notification
    ) {
        try {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
                ContextCompat.checkSelfPermission(
                    appContext,
                    Manifest.permission.POST_NOTIFICATIONS
                ) == PackageManager.PERMISSION_GRANTED
            ) {
                manager.notify(id, notification)
            }
        } catch (_: SecurityException) {
            // Permission revoked concurrently at runtime.
        }
    }

    private fun buildUpiPendingIntent(policy: DevicePolicy): PendingIntent? {
        if (policy.upiId.isBlank()) return null
        val uri = Uri.Builder()
            .scheme("upi")
            .authority("pay")
            .appendQueryParameter("pa", policy.upiId.trim())
            .appendQueryParameter("pn", policy.shopName.ifBlank { "KistGuard Retailer" })
            .appendQueryParameter("cu", "INR")
            .apply {
                if (policy.overdueAmount > 0.0) {
                    appendQueryParameter("am", policy.overdueAmount.toInt().toString())
                }
            }
            .build()
        val intent = Intent(Intent.ACTION_VIEW, uri).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        return PendingIntent.getActivity(
            appContext,
            201,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    companion object {
        private const val CHANNEL_ID = "kistguard_emi_alerts"
        private const val NOTIFY_REMINDER_ID = 7101
        private const val NOTIFY_UNLOCK_ID = 7102
        private const val NOTIFY_TAMPER_BASE_ID = 7200
    }
}
