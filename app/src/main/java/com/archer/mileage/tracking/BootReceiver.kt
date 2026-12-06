package com.archer.mileage.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.archer.mileage.Permissions
import com.archer.mileage.data.AppSettings
import com.archer.mileage.report.ReportScheduler

/** Drive detection registrations are lost on reboot or app update, so redo them. */
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> {
                if (AppSettings(context).autoTracking && Permissions.canAutoTrack(context)) {
                    ActivityTransitions.register(context)
                }
                ReportScheduler.schedule(context)
            }
        }
    }
}
