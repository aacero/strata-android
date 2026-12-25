package io.github.aacero.strata.alerts

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import io.github.aacero.strata.MainActivity
import io.github.aacero.strata.R
import io.github.aacero.strata.data.model.StrataSnapshot
import io.github.aacero.strata.data.model.doubleVal
import java.util.Locale

data class AlertEvaluation(
    val newOffline: Boolean,
    val newThermal: Boolean,
    val messages: List<Pair<String, String>>, // (title, body)
)

object AlertEvaluator {
    fun evaluate(
        snap: StrataSnapshot,
        wasOffline: Boolean,
        wasThermal: Boolean,
        thermalThresholdC: Int,
    ): AlertEvaluation {
        val isOffline = !snap.connected
        val tempC = if (snap.connected) {
            snap.sysfsGpu?.tempC ?: snap.hardware.doubleVal("gpu_temp")
        } else null
        val isThermal = tempC != null && tempC >= thermalThresholdC.toDouble()
        val messages = mutableListOf<Pair<String, String>>()

        if (isOffline && !wasOffline) {
            messages.add(
                "${snap.serverName} offline" to (snap.error ?: "Server is unreachable over HTTPS.")
            )
        } else if (!isOffline && wasOffline) {
            messages.add(
                "${snap.serverName} recovered" to "Back online (${snap.backend.displayLabel} · ${snap.modelName})."
            )
        }

        if (isThermal && !wasThermal) {
            messages.add(
                "${snap.serverName} thermal alert" to String.format(
                    Locale.US,
                    "GPU temperature %.1f°C exceeded threshold (%d°C).",
                    tempC,
                    thermalThresholdC,
                )
            )
        } else if (!isThermal && wasThermal && tempC != null && tempC < thermalThresholdC - 3.0) {
            messages.add(
                "${snap.serverName} cooled down" to String.format(
                    Locale.US,
                    "GPU temperature back to %.1f°C.",
                    tempC,
                )
            )
        }

        val nextThermal = when {
            isThermal -> true
            wasThermal && tempC != null && tempC >= thermalThresholdC - 3.0 -> true
            else -> false
        }
        return AlertEvaluation(newOffline = isOffline, newThermal = nextThermal, messages = messages)
    }
}

object AlertNotifier {
    const val CHANNEL_ID = "strata_alerts"

    fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "STRATA Fleet Alerts",
                NotificationManager.IMPORTANCE_HIGH,
            ).apply {
                description = "Offline node, recovery, and GPU thermal threshold alerts"
            }
            val mgr = context.getSystemService(NotificationManager::class.java)
            mgr?.createNotificationChannel(channel)
        }
    }

    fun hasPermission(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    fun notify(context: Context, id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        ensureChannel(context)

        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val pi = PendingIntent.getActivity(
            context,
            id,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setStyle(NotificationCompat.BigTextStyle().bigText(body))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(id, notification)
        } catch (_: SecurityException) {
            // Permission revoked between check and notify
        }
    }
}
