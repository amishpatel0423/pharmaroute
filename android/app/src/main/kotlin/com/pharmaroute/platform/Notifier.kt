package com.pharmaroute.platform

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
import com.pharmaroute.MainActivity
import com.pharmaroute.R

class Notifier(private val context: Context) {
    companion object {
        const val CHANNEL_EMERGENCY = "emergency_stops"
        const val CHANNEL_STOPS = "new_stops"
    }

    fun createChannels() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_EMERGENCY, "Emergency stops", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "A new EMERGENCY stop was added from Discord"
            },
        )
        nm.createNotificationChannel(
            NotificationChannel(CHANNEL_STOPS, "New stops", NotificationManager.IMPORTANCE_DEFAULT).apply {
                description = "Stops added from Discord"
            },
        )
    }

    /** Notification text uses labels only, never addresses. */
    fun notifyNewStops(count: Int, emergencyLabels: List<String>) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) return
        val open = PendingIntent.getActivity(
            context, 0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val emergency = emergencyLabels.isNotEmpty()
        val builder = NotificationCompat.Builder(context, if (emergency) CHANNEL_EMERGENCY else CHANNEL_STOPS)
            .setSmallIcon(R.drawable.ic_stat_route)
            .setAutoCancel(true)
            .setContentIntent(open)
            .setPriority(if (emergency) NotificationCompat.PRIORITY_HIGH else NotificationCompat.PRIORITY_DEFAULT)
        if (emergency) {
            builder.setContentTitle("🚨 New EMERGENCY stop")
                .setContentText("${emergencyLabels.joinToString()}. Tap to re-optimize your route.")
        } else {
            builder.setContentTitle("$count new stop${if (count == 1) "" else "s"} from the pharmacy")
                .setContentText("Tap to view your route.")
        }
        NotificationManagerCompat.from(context).notify(if (emergency) 2 else 1, builder.build())
    }
}
