package com.archer.mileage.report

import android.content.Context
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.archer.mileage.data.AppSettings

/**
 * Runs weekly (Monday morning). Sends every full Monday–Sunday week that
 * hasn't been reported yet, so a missed run catches up next time.
 */
class ReportWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val settings = AppSettings(applicationContext)
        val thisWeek = Reports.currentWeekStart()
        var week = settings.lastReportedWeekStart?.plusWeeks(1) ?: thisWeek.minusWeeks(1)
        // Don't bury the user in emails after a long gap.
        if (week.isBefore(thisWeek.minusWeeks(MAX_CATCH_UP_WEEKS))) week = thisWeek.minusWeeks(MAX_CATCH_UP_WEEKS)

        while (week.isBefore(thisWeek)) {
            val result = Reports.deliver(
                applicationContext,
                week,
                shareOnFailure = runAttemptCount >= MAX_EMAIL_ATTEMPTS,
            )
            Log.i("ReportWorker", "Week $week: $result")
            if (result is DeliveryResult.Failed) return Result.retry()
            settings.lastReportedWeekStart = week
            week = week.plusWeeks(1)
        }
        return Result.success()
    }

    private companion object {
        const val MAX_EMAIL_ATTEMPTS = 3
        const val MAX_CATCH_UP_WEEKS = 4L
    }
}
