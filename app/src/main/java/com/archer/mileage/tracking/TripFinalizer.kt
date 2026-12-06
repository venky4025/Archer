package com.archer.mileage.tracking

import android.content.Context
import android.location.Geocoder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.archer.mileage.Notifications
import com.archer.mileage.R
import com.archer.mileage.data.AppDatabase
import com.archer.mileage.data.Trip
import com.archer.mileage.data.km
import java.util.Locale

object TripFinalizer {
    /** Drives shorter than this are treated as noise (moving the car in a lot, GPS drift). */
    const val MIN_TRIP_METERS = 500.0

    /**
     * Marks [trip] as finished, looking up street addresses for both ends.
     * Returns the saved trip, or null if it was too short and was deleted.
     */
    suspend fun finalize(context: Context, trip: Trip, notify: Boolean): Trip? {
        val dao = AppDatabase.get(context).tripDao()
        if (trip.distanceMeters < MIN_TRIP_METERS) {
            dao.delete(trip.id)
            return null
        }
        val finished = trip.copy(
            endTime = trip.endTime ?: trip.lastPointTime,
            startAddress = trip.startAddress ?: address(context, trip.startLat, trip.startLng),
            endAddress = trip.endAddress ?: address(context, trip.endLat, trip.endLng),
        )
        dao.update(finished)
        if (notify) notifyRecorded(context, finished)
        return finished
    }

    /**
     * Closes trips left open because the recording service was killed
     * (phone restarted, battery saver, crash). Safe to call any time the
     * service isn't running.
     */
    suspend fun closeStaleTrips(context: Context) {
        if (TripRecordingService.isRunning.value) return
        AppDatabase.get(context).tripDao().activeTrips().forEach {
            finalize(context, it, notify = false)
        }
    }

    @Suppress("DEPRECATION")
    fun address(context: Context, lat: Double, lng: Double): String? = try {
        if (!Geocoder.isPresent()) null
        else Geocoder(context, Locale.getDefault()).getFromLocation(lat, lng, 1)
            ?.firstOrNull()?.getAddressLine(0)
    } catch (e: Exception) {
        Log.w("TripFinalizer", "Address lookup failed", e)
        null
    }

    private fun notifyRecorded(context: Context, trip: Trip) {
        val text = buildString {
            append(String.format(Locale.CANADA, "%.1f km", trip.km))
            trip.endAddress?.let { append(" to ").append(it.substringBefore(',')) }
            append(" — tap to mark Business or Personal")
        }
        val notification = NotificationCompat.Builder(context, Notifications.CHANNEL_TRIPS)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Trip recorded")
            .setContentText(text)
            .setContentIntent(Notifications.openAppIntent(context))
            .setAutoCancel(true)
            .build()
        Notifications.post(context, Notifications.tripNotificationId(trip.id), notification)
    }
}
