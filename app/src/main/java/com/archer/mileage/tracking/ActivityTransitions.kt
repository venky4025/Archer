package com.archer.mileage.tracking

import android.annotation.SuppressLint
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.util.Log
import com.archer.mileage.Permissions
import com.google.android.gms.location.ActivityRecognition
import com.google.android.gms.location.ActivityTransition
import com.google.android.gms.location.ActivityTransitionRequest
import com.google.android.gms.location.DetectedActivity

/**
 * Asks Google Play services to tell us when the phone starts or stops being
 * "in a vehicle". This uses almost no battery: GPS is only switched on once a
 * drive has been detected.
 */
object ActivityTransitions {
    private const val TAG = "ActivityTransitions"
    const val ACTION = "com.archer.mileage.ACTIVITY_TRANSITION"

    @SuppressLint("MissingPermission")
    fun register(context: Context) {
        if (!Permissions.hasActivityRecognition(context)) return
        val transitions = listOf(
            ActivityTransition.ACTIVITY_TRANSITION_ENTER,
            ActivityTransition.ACTIVITY_TRANSITION_EXIT,
        ).map {
            ActivityTransition.Builder()
                .setActivityType(DetectedActivity.IN_VEHICLE)
                .setActivityTransition(it)
                .build()
        }
        ActivityRecognition.getClient(context)
            .requestActivityTransitionUpdates(ActivityTransitionRequest(transitions), pendingIntent(context))
            .addOnSuccessListener { Log.i(TAG, "Drive detection registered") }
            .addOnFailureListener { Log.w(TAG, "Drive detection registration failed", it) }
    }

    @SuppressLint("MissingPermission")
    fun unregister(context: Context) {
        if (!Permissions.hasActivityRecognition(context)) return
        ActivityRecognition.getClient(context)
            .removeActivityTransitionUpdates(pendingIntent(context))
            .addOnFailureListener { Log.w(TAG, "Drive detection removal failed", it) }
    }

    private fun pendingIntent(context: Context): PendingIntent = PendingIntent.getBroadcast(
        context,
        0,
        Intent(context, TransitionReceiver::class.java).setAction(ACTION),
        // Play services fills in the transition result, so this must be mutable.
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE,
    )
}
