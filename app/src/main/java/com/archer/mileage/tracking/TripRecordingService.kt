package com.archer.mileage.tracking

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.location.Location
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.archer.mileage.Notifications
import com.archer.mileage.Permissions
import com.archer.mileage.R
import com.archer.mileage.data.AppDatabase
import com.archer.mileage.data.AppSettings
import com.archer.mileage.data.Trip
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale
import java.util.concurrent.Executors

/**
 * Foreground service that records one drive with GPS.
 *
 * Started when Android reports we got into a vehicle (or by the manual
 * "Start trip" button). The trip ends when:
 *  - Android reports we left the vehicle, and we haven't got back in within
 *    [EXIT_GRACE_MS] (so a long red light doesn't split a trip), or
 *  - the car hasn't moved for [STATIONARY_TIMEOUT_MS], or
 *  - the user taps "End trip".
 *
 * All state is touched only from a single background thread ([worker]).
 */
class TripRecordingService : Service() {

    private val executor = Executors.newSingleThreadExecutor()
    private val worker = executor.asCoroutineDispatcher()
    private val scope = CoroutineScope(SupervisorJob() + worker)

    private lateinit var fused: FusedLocationProviderClient

    // State, only accessed on [worker].
    private var recording = false
    private var tripId: Long? = null
    private var lastFix: Location? = null
    private var distanceMeters = 0.0
    private var lastMovementAt = 0L
    private var vehicleExit: ExitSnapshot? = null

    /** Where we were when Android said we left the vehicle. */
    private data class ExitSnapshot(val at: Long, val meters: Double, val fix: Location?)

    private val callback = object : LocationCallback() {
        override fun onLocationResult(result: LocationResult) {
            val fixes = result.locations.toList()
            scope.launch { fixes.forEach { onFix(it) } }
        }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        fused = LocationServices.getFusedLocationProviderClient(this)
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> scope.launch { if (recording) finishTrip(useExitSnapshot = false) else shutDown() }
            ACTION_VEHICLE_EXIT -> scope.launch {
                if (recording && vehicleExit == null) {
                    vehicleExit = ExitSnapshot(System.currentTimeMillis(), distanceMeters, lastFix)
                }
            }
            // ACTION_START, or a null intent when Android restarts the service.
            else -> if (!_isRunning.value) begin() else scope.launch { vehicleExit = null }
        }
        return START_STICKY
    }

    private fun begin() {
        try {
            ServiceCompat.startForeground(
                this,
                Notifications.ID_RECORDING,
                buildNotification(0.0),
                ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION,
            )
        } catch (e: Exception) {
            // E.g. Android refused a background start after a restart.
            Log.w(TAG, "Could not start recording", e)
            stopSelf()
            return
        }
        if (!Permissions.hasLocation(this)) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf()
            return
        }
        _isRunning.value = true
        scope.launch {
            recording = true
            resumeOrCloseOpenTrips()
            withContext(Dispatchers.Main) { requestUpdates() }
            watchdog()
        }
    }

    @SuppressLint("MissingPermission")
    private fun requestUpdates() {
        val request = LocationRequest.Builder(Priority.PRIORITY_HIGH_ACCURACY, 5_000L)
            .setMinUpdateIntervalMillis(2_000L)
            .build()
        fused.requestLocationUpdates(request, callback, Looper.getMainLooper())
    }

    /** Continue a trip interrupted moments ago; close older interrupted trips. */
    private suspend fun resumeOrCloseOpenTrips() {
        val now = System.currentTimeMillis()
        lastMovementAt = now
        AppDatabase.get(this).tripDao().activeTrips().forEach { trip ->
            if (tripId == null && now - trip.lastPointTime < RESUME_WINDOW_MS) {
                tripId = trip.id
                distanceMeters = trip.distanceMeters
                lastFix = Location("saved").apply {
                    latitude = trip.endLat
                    longitude = trip.endLng
                    time = trip.lastPointTime
                }
            } else {
                TripFinalizer.finalize(this, trip, notify = false)
            }
        }
    }

    private suspend fun onFix(fix: Location) {
        if (!recording) return
        if (fix.hasAccuracy() && fix.accuracy > MAX_ACCURACY_M) return
        val now = System.currentTimeMillis()
        val dao = AppDatabase.get(this).tripDao()

        val id = tripId
        if (id == null) {
            tripId = dao.insert(
                Trip(
                    startTime = now,
                    lastPointTime = now,
                    startLat = fix.latitude,
                    startLng = fix.longitude,
                    endLat = fix.latitude,
                    endLng = fix.longitude,
                    category = AppSettings(this).defaultCategory.name,
                )
            )
            lastFix = fix
            lastMovementAt = now
            return
        }

        val prev = lastFix ?: run { lastFix = fix; return }
        val step = prev.distanceTo(fix).toDouble()
        if (step < MIN_STEP_M) {
            // Not far enough to count yet, but still moving (e.g. slow traffic).
            if (fix.hasSpeed() && fix.speed > MOVING_SPEED_MPS) lastMovementAt = now
            return
        }
        val seconds = ((fix.time - prev.time).coerceAtLeast(1_000L)) / 1000.0
        if (step / seconds > MAX_SPEED_MPS) return // GPS jump

        distanceMeters += step
        lastFix = fix
        lastMovementAt = now
        dao.updateProgress(id, distanceMeters, fix.latitude, fix.longitude, now)
        Notifications.post(this, Notifications.ID_RECORDING, buildNotification(distanceMeters))
    }

    private suspend fun watchdog() {
        while (recording) {
            delay(WATCHDOG_INTERVAL_MS)
            if (!recording) return
            val now = System.currentTimeMillis()
            val exit = vehicleExit
            when {
                exit != null && now - exit.at > EXIT_GRACE_MS -> finishTrip(useExitSnapshot = true)
                now - lastMovementAt > STATIONARY_TIMEOUT_MS -> finishTrip(useExitSnapshot = false)
            }
        }
    }

    private suspend fun finishTrip(useExitSnapshot: Boolean) {
        if (!recording) return
        recording = false
        fused.removeLocationUpdates(callback)

        val id = tripId
        val dao = AppDatabase.get(this).tripDao()
        val trip = id?.let { dao.get(it) }
        if (trip != null) {
            val exit = vehicleExit.takeIf { useExitSnapshot }
            val endFix = exit?.fix ?: lastFix
            val endTime = (exit?.at ?: lastMovementAt).coerceAtLeast(trip.startTime)
            TripFinalizer.finalize(
                this,
                trip.copy(
                    endTime = endTime,
                    lastPointTime = endTime,
                    distanceMeters = exit?.meters ?: distanceMeters,
                    endLat = endFix?.latitude ?: trip.endLat,
                    endLng = endFix?.longitude ?: trip.endLng,
                ),
                notify = true,
            )
        }
        tripId = null
        lastFix = null
        distanceMeters = 0.0
        vehicleExit = null
        shutDown()
    }

    private suspend fun shutDown() = withContext(Dispatchers.Main) {
        _isRunning.value = false
        ServiceCompat.stopForeground(this@TripRecordingService, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        _isRunning.value = false
        fused.removeLocationUpdates(callback)
        scope.cancel()
        executor.shutdown()
        super.onDestroy()
    }

    private fun buildNotification(meters: Double): Notification {
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, TripRecordingService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, Notifications.CHANNEL_RECORDING)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle("Recording trip")
            .setContentText(String.format(Locale.CANADA, "%.1f km so far", meters / 1000.0))
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setContentIntent(Notifications.openAppIntent(this))
            .addAction(0, "End trip", stop)
            .build()
    }

    companion object {
        private const val TAG = "TripRecording"
        private const val ACTION_START = "com.archer.mileage.START"
        private const val ACTION_STOP = "com.archer.mileage.STOP"
        private const val ACTION_VEHICLE_EXIT = "com.archer.mileage.VEHICLE_EXIT"

        private const val MAX_ACCURACY_M = 50f
        private const val MIN_STEP_M = 15.0
        private const val MOVING_SPEED_MPS = 1.5f
        private const val MAX_SPEED_MPS = 70.0 // ~250 km/h
        private const val EXIT_GRACE_MS = 3 * 60_000L
        private const val STATIONARY_TIMEOUT_MS = 10 * 60_000L
        private const val RESUME_WINDOW_MS = 15 * 60_000L
        private const val WATCHDOG_INTERVAL_MS = 30_000L

        private val _isRunning = MutableStateFlow(false)
        val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

        fun start(context: Context) {
            if (!Permissions.hasLocation(context)) return
            val intent = Intent(context, TripRecordingService::class.java).setAction(ACTION_START)
            try {
                if (_isRunning.value) {
                    // Back in the car during the exit grace period: keep recording.
                    context.startService(intent)
                } else {
                    ContextCompat.startForegroundService(context, intent)
                }
            } catch (e: Exception) {
                Log.w(TAG, "Could not start trip recording", e)
            }
        }

        fun stop(context: Context) = sendIfRunning(context, ACTION_STOP)

        fun vehicleExited(context: Context) = sendIfRunning(context, ACTION_VEHICLE_EXIT)

        private fun sendIfRunning(context: Context, action: String) {
            if (!_isRunning.value) return
            try {
                context.startService(Intent(context, TripRecordingService::class.java).setAction(action))
            } catch (e: Exception) {
                Log.w(TAG, "Could not send $action", e)
            }
        }
    }
}
