package com.example.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.model.AdvisoryRequest
import com.example.data.model.AdvisoryStatus
import com.example.data.model.AppNotification

data class AdvisoryNotificationEvent(
    val advisoryId: String,
    val subject: String,
    val professorName: String,
    val status: AdvisoryStatus,
    val scheduleText: String,
    val customTitle: String = "",
    val customMessage: String = ""
)

object AdvisoryNotificationHelper {
    private const val CHANNEL_ID = "asesorias_upiicsa_updates"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                context.getString(R.string.notif_channel_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.notif_channel_desc)
                enableVibration(true)
            }
            val manager = context.getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    fun hasNotificationPermission(context: Context): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    fun openAppNotificationSettings(context: Context) {
        val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).apply {
                putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
            }
        } else {
            Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                data = Uri.fromParts("package", context.packageName, null)
            }
        }.apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
        }
    }

    fun showAdvisoryDecisionNotification(
        context: Context,
        event: AdvisoryNotificationEvent
    ) {
        ensureChannel(context)
        if (!hasNotificationPermission(context)) return

        val (title, body) = when {
            event.customTitle.isNotBlank() && event.customMessage.isNotBlank() -> {
                event.customTitle to event.customMessage
            }
            event.status == AdvisoryStatus.CONFIRMADA -> {
                (event.customTitle.ifBlank { "Solicitud aprobada / agendada · ${event.subject}" }) to
                    (event.customMessage.ifBlank {
                        "${event.professorName} aprobó tu asesoría (${event.scheduleText})."
                    })
            }
            event.status == AdvisoryStatus.RECHAZADA -> {
                (event.customTitle.ifBlank { "Solicitud rechazada · ${event.subject}" }) to
                    (event.customMessage.ifBlank {
                        "${event.professorName} rechazó tu asesoría (${event.scheduleText}). Puedes elegir otro bloque."
                    })
            }
            event.customMessage.isNotBlank() -> {
                (event.customTitle.ifBlank { "Asesorías UPIICSA" }) to event.customMessage
            }
            else -> return
        }

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            event.advisoryId.hashCode(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .setContentIntent(pendingIntent)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(
                event.advisoryId.hashCode(),
                notification
            )
        } catch (_: SecurityException) {
            // Permission may have been revoked asynchronously by the user.
        }
    }

    fun fromAdvisory(advisory: AdvisoryRequest): AdvisoryNotificationEvent {
        return AdvisoryNotificationEvent(
            advisoryId = advisory.id,
            subject = advisory.subject,
            professorName = advisory.professorName,
            status = advisory.advisoryStatus,
            scheduleText = "${advisory.dayLabel} ${advisory.timeSlot}"
        )
    }

    fun fromAppNotification(notif: AppNotification): AdvisoryNotificationEvent {
        return AdvisoryNotificationEvent(
            advisoryId = notif.advisoryId.ifBlank { notif.id },
            subject = notif.subject,
            professorName = notif.professorName,
            status = AdvisoryStatus.fromWire(notif.status),
            scheduleText = notif.scheduleText,
            customTitle = notif.title,
            customMessage = notif.message
        )
    }
}
