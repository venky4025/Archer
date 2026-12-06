package com.archer.mileage.tracking

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.util.Log
import com.archer.mileage.data.AppSettings
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionResult
import com.google.android.gms.location.DetectedActivity

class TransitionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (!ActivityTransitionResult.hasResult(intent)) return
        if (!AppSettings(context).autoTracking) return
        val result = ActivityTransitionResult.extractResult(intent) ?: return
        val event = result.transitionEvents
            .lastOrNull { it.activityType == DetectedActivity.IN_VEHICLE } ?: return

        if (event.transitionType == ActivityTransition.ACTIVITY_TRANSITION_ENTER) {
            Log.i("TransitionReceiver", "Vehicle entered")
            TripRecordingService.start(context)
        } else {
            Log.i("TransitionReceiver", "Vehicle exited")
            TripRecordingService.vehicleExited(context)
        }
    }
}
