package com.example.taxo

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.location.Location
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationCallback
import com.google.android.gms.location.LocationRequest
import com.google.android.gms.location.LocationResult
import com.google.android.gms.location.LocationServices
import com.google.android.gms.location.Priority
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import java.lang.String.format
import java.util.Locale

class LocationService : Service() {

    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private var locationCallback: LocationCallback? = null

    private var previousLocation: Location? = null
    private var totalDistanceMeters = 0.0
    private var secondsElapsed = 0
    private var isRidePaused = false
    private var isTracking = false

    private var handler: Handler? = null
    private var timerRunnable: Runnable? = null

    private val BASE_FARE = 2.50
    private val FARE_PER_MINUTE = 0.50
    private val FARE_PER_KM = 1.50

    private lateinit var db: FirebaseFirestore
    private lateinit var auth: FirebaseAuth

    companion object {
        const val ACTION_START = "ACTION_START"
        const val ACTION_PAUSE = "ACTION_PAUSE"
        const val ACTION_RESUME = "ACTION_RESUME"
        const val ACTION_STOP = "ACTION_STOP"
        const val ACTION_REQUEST_UPDATE = "ACTION_REQUEST_UPDATE"

        const val BROADCAST_RIDE_UPDATE = "BROADCAST_RIDE_UPDATE"
        const val EXTRA_TIME = "EXTRA_TIME"
        const val EXTRA_DISTANCE = "EXTRA_DISTANCE"
        const val EXTRA_FARE = "EXTRA_FARE"
        const val EXTRA_STATUS = "EXTRA_STATUS"
        private const val NOTIFICATION_CHANNEL_ID = "LocationServiceChannel"
        private const val NOTIFICATION_ID = 123
        private const val FINAL_FARE_NOTIFICATION_ID = 124

        private const val TAG = "LocationService"
    }

    override fun onCreate() {
        super.onCreate()
        try {
            fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
            db = FirebaseFirestore.getInstance()
            auth = FirebaseAuth.getInstance()

            handler = Handler(Looper.getMainLooper())

            createLocationCallback()
            Log.d(TAG, "Service created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        try {
            when (intent?.action) {
                ACTION_START -> startRide()
                ACTION_PAUSE -> pauseRide()
                ACTION_RESUME -> resumeRide()
                ACTION_STOP -> stopRide()
                ACTION_REQUEST_UPDATE -> broadcastRideUpdate()
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStartCommand", e)
        }
        return START_NOT_STICKY
    }

    private fun startRide() {
        try {
            if (isTracking) {
                Log.w(TAG, "Ride already tracking")
                return
            }

            isTracking = true
            isRidePaused = false
            secondsElapsed = 0
            totalDistanceMeters = 0.0
            previousLocation = null

            startLocationUpdates()
            startTimer()
            startForeground(NOTIFICATION_ID, createTrackingNotification())
            broadcastRideUpdate()

            Log.d(TAG, "Ride started successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error starting ride", e)
            stopRide()
        }
    }

    private fun pauseRide() {
        try {
            if (!isTracking || isRidePaused) return
            isRidePaused = true
            stopTimer()
            broadcastRideUpdate()
            Log.d(TAG, "Ride paused")
        } catch (e: Exception) {
            Log.e(TAG, "Error pausing ride", e)
        }
    }

    private fun resumeRide() {
        try {
            if (!isTracking || !isRidePaused) return
            isRidePaused = false
            startTimer()
            broadcastRideUpdate()
            Log.d(TAG, "Ride resumed")
        } catch (e: Exception) {
            Log.e(TAG, "Error resuming ride", e)
        }
    }

    private fun stopRide() {
        try {
            if (!isTracking) {
                Log.w(TAG, "Ride not tracking, nothing to stop")
                return
            }

            isTracking = false
            isRidePaused = false
            stopLocationUpdates()
            stopTimer()
            stopForeground(STOP_FOREGROUND_REMOVE)

            saveRideToFirestore()
            sendFinalFareNotification()

            broadcastRideUpdate()

            Log.d(TAG, "Ride stopped successfully")
            stopSelf()
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping ride", e)
            stopSelf()
        }
    }

    private fun saveRideToFirestore() {
        try {
            val driverId = auth.currentUser?.uid
            if (driverId == null) {
                Log.e(TAG, "Cannot save ride, user not logged in")
                return
            }

            val distanceKm = totalDistanceMeters / 1000.0
            val finalFare = calculateFare(distanceKm, secondsElapsed)

            val rideData = hashMapOf(
                "driverId" to driverId,
                "distanceKm" to distanceKm,
                "timeSeconds" to secondsElapsed,
                "fare" to finalFare,
                "timestamp" to System.currentTimeMillis()
            )

            db.collection("rides")
                .add(rideData)
                .addOnSuccessListener {
                    Log.d(TAG, "Ride data saved successfully")
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Error saving ride data", e)
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in saveRideToFirestore", e)
        }
    }

    private fun createLocationCallback() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                try {
                    if (isRidePaused || !isTracking) return

                    val newLocation = locationResult.lastLocation ?: return

                    if (previousLocation != null) {
                        val distance = previousLocation!!.distanceTo(newLocation)
                        if (distance < 100) {
                            totalDistanceMeters += distance
                        } else {
                            Log.w(TAG, "Filtered out unrealistic distance: $distance meters")
                        }
                    }
                    previousLocation = newLocation
                    broadcastRideUpdate()
                } catch (e: Exception) {
                    Log.e(TAG, "Error in location callback", e)
                }
            }
        }
    }

    private fun startLocationUpdates() {
        try {
            val locationRequest = LocationRequest.Builder(
                Priority.PRIORITY_HIGH_ACCURACY, 5000
            ).apply {
                setMinUpdateIntervalMillis(3000)
                setMaxUpdateDelayMillis(10000)
            }.build()

            locationCallback?.let { callback ->
                fusedLocationClient.requestLocationUpdates(
                    locationRequest,
                    callback,
                    Looper.getMainLooper()
                )
                Log.d(TAG, "Location updates started")
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "Location permission not granted", e)
            stopRide()
        } catch (e: Exception) {
            Log.e(TAG, "Error starting location updates", e)
            stopRide()
        }
    }

    private fun stopLocationUpdates() {
        try {
            locationCallback?.let { callback ->
                fusedLocationClient.removeLocationUpdates(callback)
                Log.d(TAG, "Location updates stopped")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping location updates", e)
        }
    }

    private fun startTimer() {
        try {
            stopTimer()

            timerRunnable = object : Runnable {
                override fun run() {
                    try {
                        if (isTracking && !isRidePaused) {
                            secondsElapsed++
                            broadcastRideUpdate()
                            handler?.postDelayed(this, 1000)
                        }
                    } catch (e: Exception) {
                        Log.e(TAG, "Error in timer runnable", e)
                    }
                }
            }

            handler?.post(timerRunnable!!)
            Log.d(TAG, "Timer started")
        } catch (e: Exception) {
            Log.e(TAG, "Error starting timer", e)
        }
    }

    private fun stopTimer() {
        try {
            timerRunnable?.let { runnable ->
                handler?.removeCallbacks(runnable)
            }
            timerRunnable = null
            Log.d(TAG, "Timer stopped")
        } catch (e: Exception) {
            Log.e(TAG, "Error stopping timer", e)
        }
    }

    private fun broadcastRideUpdate() {
        try {
            val distanceKm = totalDistanceMeters / 1000.0
            val fare = calculateFare(distanceKm, secondsElapsed)

            val statusMap = hashMapOf("isTracking" to isTracking, "isPaused" to isRidePaused)

            val intent = Intent(BROADCAST_RIDE_UPDATE).apply {
                putExtra(EXTRA_TIME, secondsElapsed)
                putExtra(EXTRA_DISTANCE, distanceKm)
                putExtra(EXTRA_FARE, fare)
                putExtra(EXTRA_STATUS, statusMap)
            }
            LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Error broadcasting ride update", e)
        }
    }

    private fun calculateFare(distanceKm: Double, timeSeconds: Int): Double {
        val completedMinutes = timeSeconds / 60
        val completedKms = distanceKm.toInt()
        val timeFare = completedMinutes * FARE_PER_MINUTE
        val distanceFare = completedKms * FARE_PER_KM
        return BASE_FARE + distanceFare + timeFare
    }

    private fun createTrackingNotification(): Notification {
        createNotificationChannel()

        val notificationIntent = Intent(this, MainActivity::class.java)
        val pendingIntent = PendingIntent.getActivity(
            this, 0, notificationIntent, PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
            .setContentTitle(getString(R.string.notification_tracking_title))
            .setContentText(getString(R.string.notification_tracking_text))
            .setSmallIcon(R.drawable.ic_taxi_logo)
            .setContentIntent(pendingIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    private fun sendFinalFareNotification() {
        try {
            createNotificationChannel()

            val distanceKm = totalDistanceMeters / 1000.0
            val finalFare = calculateFare(distanceKm, secondsElapsed)
            val totalTime = formatTime(secondsElapsed)
            val distanceStr = format(Locale.US, "%.1f km", distanceKm)

            val notificationText =
                getString(R.string.notification_final_fare_text, finalFare, distanceStr, totalTime)

            val notification = NotificationCompat.Builder(this, NOTIFICATION_CHANNEL_ID)
                .setContentTitle(getString(R.string.notification_final_fare_title))
                .setContentText(notificationText)
                .setStyle(NotificationCompat.BigTextStyle().bigText(notificationText))
                .setSmallIcon(R.drawable.ic_taxi_logo)
                .setAutoCancel(true)
                .setPriority(NotificationCompat.PRIORITY_HIGH)
                .build()

            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(FINAL_FARE_NOTIFICATION_ID, notification)
        } catch (e: Exception) {
            Log.e(TAG, "Error sending final fare notification", e)
        }
    }

    private fun createNotificationChannel() {
        try {
            val channel = NotificationChannel(
                NOTIFICATION_CHANNEL_ID,
                "Location Tracking",
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = "Tracks your ride location"
                setShowBadge(false)
            }
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.createNotificationChannel(channel)
        } catch (e: Exception) {
            Log.e(TAG, "Error creating notification channel", e)
        }
    }

    private fun formatTime(totalSeconds: Int): String {
        val minutes = totalSeconds / 60
        val seconds = totalSeconds % 60
        return format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    override fun onBind(intent: Intent?): IBinder? {
        return null
    }

    override fun onDestroy() {
        try {
            Log.d(TAG, "Service being destroyed")
            stopTimer()
            if (isTracking) {
                stopLocationUpdates()
            }

            handler = null
            timerRunnable = null
            locationCallback = null
            previousLocation = null

        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy", e)
        } finally {
            super.onDestroy()
        }
    }

    override fun onTaskRemoved(rootIntent: Intent?) {
        try {
            Log.d(TAG, "Task removed - keeping service alive")
            // Don't stop the service when user swipes away the app
        } catch (e: Exception) {
            Log.e(TAG, "Error in onTaskRemoved", e)
        }
        super.onTaskRemoved(rootIntent)
    }
}