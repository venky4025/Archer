package com.archer.mileage

import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import com.archer.mileage.ui.MainActivity

object Notifications {
    const val CHANNEL_RECORDING = "recording"
    const val CHANNEL_TRIPS = "trips"
    const val CHANNEL_REPORTS = "reports"

    const val ID_RECORDING = 1
    const val ID_REPORT = 2
    private const val ID_TRIP_BASE = 1000

    fun createChannels(context: Context) {
        val nm = context.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(
            listOf(
                NotificationChannel(
                    CHANNEL_RECORDING, "Trip recording", NotificationManager.IMPORTANCE_LOW,
                ).apply { description = "Shown while a drive is being recorded" },
                NotificationChannel(
                    CHANNEL_TRIPS, "Recorded trips", NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "A trip finished and can be classified" },
                NotificationChannel(
                    CHANNEL_REPORTS, "Weekly reports", NotificationManager.IMPORTANCE_DEFAULT,
                ).apply { description = "Weekly mileage report status" },
            )
        )
    }

    fun tripNotificationId(tripId: Long) = ID_TRIP_BASE + (tripId % 100_000).toInt()

    @SuppressLint("MissingPermission")
    fun post(context: Context, id: Int, notification: Notification) {
        if (!Permissions.hasNotifications(context)) return
        NotificationManagerCompat.from(context).notify(id, notification)
    }

    fun openAppIntent(context: Context): PendingIntent = PendingIntent.getActivity(
        context,
        0,
        Intent(context, MainActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP or Intent.FLAG_ACTIVITY_CLEAR_TOP),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}
