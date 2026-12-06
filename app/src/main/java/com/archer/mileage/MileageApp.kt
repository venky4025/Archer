package com.archer.mileage

import android.app.Application
import com.archer.mileage.data.AppSettings
import com.archer.mileage.report.ReportScheduler
import com.archer.mileage.tracking.ActivityTransitions

class MileageApp : Application() {
    override fun onCreate() {
        super.onCreate()
        Notifications.createChannels(this)
        ReportScheduler.schedule(this)
        if (AppSettings(this).autoTracking && Permissions.canAutoTrack(this)) {
            ActivityTransitions.register(this)
        }
    }
}
