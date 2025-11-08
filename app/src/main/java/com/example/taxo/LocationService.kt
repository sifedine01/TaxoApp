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
    private lateinit var locationCallback: LocationCallback

    private var previousLocation: Location? = null
    private var totalDistanceMeters = 0.0
    private var secondsElapsed = 0
    private var isRidePaused = false
    private var isTracking = false

    private val handler = Handler(Looper.getMainLooper())
    private val timerRunnable = object : Runnable {
        override fun run() {
            if (isTracking && !isRidePaused) {
                secondsElapsed++
                broadcastRideUpdate()
                handler.postDelayed(this, 1000)
            }
        }
    }

    // --- These values are correct as per your PDF ---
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
        const val ACTION_REQUEST_UPDATE = "ACTION_REQUEST_UPDATE" // <-- FIX 1

        const val BROADCAST_RIDE_UPDATE = "BROADCAST_RIDE_UPDATE"
        const val EXTRA_TIME = "EXTRA_TIME"
        const val EXTRA_DISTANCE = "EXTRA_DISTANCE"
        const val EXTRA_FARE = "EXTRA_FARE"
        const val EXTRA_STATUS = "EXTRA_STATUS"
        private const val NOTIFICATION_CHANNEL_ID = "LocationServiceChannel"
        private const val NOTIFICATION_ID = 123
        private const val FINAL_FARE_NOTIFICATION_ID = 124
    }

    override fun onCreate() {
        super.onCreate()
        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        db = FirebaseFirestore.getInstance()
        auth = FirebaseAuth.getInstance()
        createLocationCallback()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRide()
            ACTION_PAUSE -> pauseRide()
            ACTION_RESUME -> resumeRide()
            ACTION_STOP -> stopRide()
            ACTION_REQUEST_UPDATE -> broadcastRideUpdate() // <-- FIX 1
        }
        return START_NOT_STICKY
    }

    private fun startRide() {
        if (isTracking) return
        isTracking = true
        isRidePaused = false
        secondsElapsed = 0
        totalDistanceMeters = 0.0
        previousLocation = null

        startLocationUpdates()
        startTimer()
        startForeground(NOTIFICATION_ID, createTrackingNotification())
        broadcastRideUpdate()
    }

    private fun pauseRide() {
        if (!isTracking || isRidePaused) return
        isRidePaused = true
        stopTimer()
        broadcastRideUpdate()
    }

    private fun resumeRide() {
        if (!isTracking || !isRidePaused) return
        isRidePaused = false
        startTimer()
        broadcastRideUpdate()
    }

    private fun stopRide() {
        if (!isTracking) return
        isTracking = false
        isRidePaused = false
        stopLocationUpdates()
        stopTimer()
        stopForeground(STOP_FOREGROUND_REMOVE)

        saveRideToFirestore()
        sendFinalFareNotification()

        broadcastRideUpdate()
        stopSelf()
    }

    private fun saveRideToFirestore() {
        val driverId = auth.currentUser?.uid
        if (driverId == null) {
            Log.e("LocationService", "Cannot save ride, user not logged in")
            return
        }

        val distanceKm = totalDistanceMeters / 1000.0
        val finalFare = calculateFare(distanceKm, secondsElapsed) // Uses new logic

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
                Log.d("LocationService", "Ride data saved successfully")
            }
            .addOnFailureListener { e ->
                Log.e("LocationService", "Error saving ride data", e)
            }
    }

    private fun createLocationCallback() {
        locationCallback = object : LocationCallback() {
            override fun onLocationResult(locationResult: LocationResult) {
                if (isRidePaused || !isTracking) return

                val newLocation = locationResult.lastLocation ?: return

                if (previousLocation != null) {
                    val distance = previousLocation!!.distanceTo(newLocation)
                    totalDistanceMeters += distance
                }
                previousLocation = newLocation
                broadcastRideUpdate()
            }
        }
    }

    private fun startLocationUpdates() {
        val locationRequest = LocationRequest.Builder(
            Priority.PRIORITY_HIGH_ACCURACY, 5000
        ).build()

        try {
            fusedLocationClient.requestLocationUpdates(
                locationRequest,
                locationCallback,
                Looper.getMainLooper()
            )
        } catch (e: SecurityException) {
            Log.e("LocationService", "Location permission not granted", e)
            stopRide()
        }
    }

    private fun stopLocationUpdates() {
        fusedLocationClient.removeLocationUpdates(locationCallback)
    }

    private fun startTimer() {
        handler.post(timerRunnable)
    }

    private fun stopTimer() {
        handler.removeCallbacks(timerRunnable)
    }

    private fun broadcastRideUpdate() {
        val distanceKm = totalDistanceMeters / 1000.0
        val fare = calculateFare(distanceKm, secondsElapsed) // Uses new logic

        val statusMap = hashMapOf("isTracking" to isTracking, "isPaused" to isRidePaused)

        val intent = Intent(BROADCAST_RIDE_UPDATE).apply {
            putExtra(EXTRA_TIME, secondsElapsed)
            putExtra(EXTRA_DISTANCE, distanceKm)
            putExtra(EXTRA_FARE, fare)
            putExtra(EXTRA_STATUS, statusMap)
        }
        LocalBroadcastManager.getInstance(this).sendBroadcast(intent)
    }

    // ---
    // --- FIX 2: THE NEW CALCULATION LOGIC ---
    // ---
    private fun calculateFare(distanceKm: Double, timeSeconds: Int): Double {
        // This calculates *completed* minutes. e.g., 119 seconds / 60 = 1 minute.
        val completedMinutes = timeSeconds / 60

        // This calculates *completed* kilometers. e.g., 1.9 km.toInt() = 1 km.
        val completedKms = distanceKm.toInt()

        val timeFare = completedMinutes * FARE_PER_MINUTE
        val distanceFare = completedKms * FARE_PER_KM

        // This perfectly matches your teacher's logic.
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
            .build()
    }

    private fun sendFinalFareNotification() {
        createNotificationChannel()

        val distanceKm = totalDistanceMeters / 1000.0
        val finalFare = calculateFare(distanceKm, secondsElapsed) // Uses new logic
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
            .build()

        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(FINAL_FARE_NOTIFICATION_ID, notification)
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            NOTIFICATION_CHANNEL_ID,
            "Location Tracking",
            NotificationManager.IMPORTANCE_LOW
        )
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(channel)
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
        stopTimer()
        if (isTracking) {
            stopLocationUpdates()
        }
        super.onDestroy()
    }
}