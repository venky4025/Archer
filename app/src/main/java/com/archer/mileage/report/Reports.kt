package com.archer.mileage.report

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationCompat
import androidx.core.content.FileProvider
import com.archer.mileage.Notifications
import com.archer.mileage.R
import com.archer.mileage.data.AppSettings
import com.archer.mileage.tracking.TripFinalizer
import java.io.File
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.temporal.TemporalAdjusters

sealed interface DeliveryResult {
    data class Emailed(val to: String) : DeliveryResult
    data object ShareNotificationPosted : DeliveryResult
    data class Failed(val reason: String) : DeliveryResult
}

object Reports {
    /** Weeks run Monday to Sunday. */
    fun weekStartOf(date: LocalDate): LocalDate =
        date.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    fun currentWeekStart(): LocalDate = weekStartOf(LocalDate.now())

    /**
     * Emails the report for the week starting [weekStart]. If email isn't set
     * up, or it fails and [shareOnFailure] is true, posts a notification that
     * opens the share sheet with the CSV instead.
     */
    suspend fun deliver(context: Context, weekStart: LocalDate, shareOnFailure: Boolean): DeliveryResult {
        TripFinalizer.closeStaleTrips(context)
        val report = ReportBuilder.build(context, weekStart)
        val settings = AppSettings(context)
        if (!settings.emailConfigured) {
            postShareNotification(context, report, "Email isn't set up. Tap to share the report.")
            return DeliveryResult.ShareNotificationPosted
        }
        return try {
            EmailSender.send(settings, report)
            DeliveryResult.Emailed(settings.reportEmail)
        } catch (e: Exception) {
            val reason = e.message ?: e.javaClass.simpleName
            if (shareOnFailure) {
                postShareNotification(context, report, "Email failed ($reason). Tap to share the report.")
                DeliveryResult.ShareNotificationPosted
            } else {
                DeliveryResult.Failed(reason)
            }
        }
    }

    private fun postShareNotification(context: Context, report: WeeklyReport, message: String) {
        val dir = File(context.cacheDir, "reports").apply { mkdirs() }
        val file = File(dir, report.fileName).apply { writeText(report.csv) }
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/csv"
            putExtra(Intent.EXTRA_STREAM, uri)
            putExtra(Intent.EXTRA_SUBJECT, report.subject)
            putExtra(Intent.EXTRA_TEXT, report.text)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        val chooser = Intent.createChooser(send, "Send mileage report")
        val pending = PendingIntent.getActivity(
            context,
            report.weekStart.hashCode(),
            chooser,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_REPORTS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(report.subject)
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setContentIntent(pending)
            .setAutoCancel(true)
            .build()
        Notifications.post(context, Notifications.ID_REPORT, notification)
    }
}
