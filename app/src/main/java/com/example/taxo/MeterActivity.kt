package com.example.taxo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.LinearLayout
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import java.util.Locale

class MeterActivity : AppCompatActivity() {

    // --- ADDED NEW VARIABLES ---
    private lateinit var tvMeterFare: TextView
    private lateinit var tvMeterDistance: TextView
    private lateinit var tvMeterTime: TextView
    // --- END ---

    private lateinit var btnMeterStart: Button
    private lateinit var btnMeterPause: Button
    private lateinit var btnMeterStop: Button
    private lateinit var btnMeterClose: ImageButton
    private lateinit var layoutMeterPauseStop: LinearLayout

    private var isTracking = false
    private var isRidePaused = false

    // --- THIS RECEIVER IS UPDATED ---
    private val rideUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action == LocationService.BROADCAST_RIDE_UPDATE) {
                // Get the status from the service
                val status = intent.getSerializableExtra(LocationService.EXTRA_STATUS) as? HashMap<*, *>
                isTracking = status?.get("isTracking") as? Boolean ?: false
                isRidePaused = status?.get("isPaused") as? Boolean ?: false

                // --- GET ALL THE DATA ---
                val fare = intent.getDoubleExtra(LocationService.EXTRA_FARE, 0.0)
                val distance = intent.getDoubleExtra(LocationService.EXTRA_DISTANCE, 0.0)
                val time = intent.getIntExtra(LocationService.EXTRA_TIME, 0)
                // --- END ---

                updateMeterUI(fare, distance, time) // Call updated function
                updateButtonUI()
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_meter)

        // --- 1. Force Landscape Mode ---
        requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

        // --- 2. Force Full-Screen & White Nav Bar ---
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowInsetsControllerCompat(window, window.decorView).let { controller ->
            controller.hide(WindowInsetsCompat.Type.systemBars())
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        }
        window.navigationBarColor = ContextCompat.getColor(this, R.color.white)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true


        // --- 3. Find Views (UPDATED) ---
        tvMeterFare = findViewById(R.id.tv_meter_fare)
        tvMeterDistance = findViewById(R.id.tv_meter_distance) // <-- ADDED
        tvMeterTime = findViewById(R.id.tv_meter_time)       // <-- ADDED

        btnMeterStart = findViewById(R.id.btn_meter_start)
        btnMeterPause = findViewById(R.id.btn_meter_pause)
        btnMeterStop = findViewById(R.id.btn_meter_stop)
        btnMeterClose = findViewById(R.id.btn_meter_close)
        layoutMeterPauseStop = findViewById(R.id.layout_meter_pause_stop)

        // --- 4. Set Click Listeners (Unchanged) ---
        btnMeterClose.setOnClickListener {
            finish() // This just closes the activity
        }

        btnMeterStart.setOnClickListener {
            sendCommandToService(LocationService.ACTION_START)
        }

        btnMeterPause.setOnClickListener {
            if (!isRidePaused) {
                sendCommandToService(LocationService.ACTION_PAUSE)
            } else {
                sendCommandToService(LocationService.ACTION_RESUME)
            }
        }

        btnMeterStop.setOnClickListener {
            sendCommandToService(LocationService.ACTION_STOP)
            finish() // Close the meter screen when the ride stops
        }
    }

    // --- 5. Register/Unregister the Receiver (UPDATED) ---
    override fun onStart() {
        super.onStart()
        LocalBroadcastManager.getInstance(this).registerReceiver(
            rideUpdateReceiver,
            IntentFilter(LocationService.BROADCAST_RIDE_UPDATE)
        )
        // Ask the service for its current state (FIXES SYNC BUG)
        sendCommandToService(LocationService.ACTION_REQUEST_UPDATE)
    }

    override fun onStop() {
        super.onStop()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(rideUpdateReceiver)
    }

    // --- 6. Helper Functions (UPDATED) ---

    // --- THIS FUNCTION IS UPDATED ---
    private fun updateMeterUI(fare: Double, distance: Double, time: Int) {
        // Format and set all three values
        tvMeterFare.text = String.format(Locale.US, "%.2f", fare)
        tvMeterDistance.text = String.format(Locale.US, "%.2f", distance)

        val minutes = time / 60
        val seconds = time % 60
        tvMeterTime.text = String.format(Locale.US, "%02d:%02d", minutes, seconds)
    }

    // ... (updateButtonUI and sendCommandToService are unchanged) ...
    private fun updateButtonUI() {
        if (!isTracking) {
            btnMeterStart.visibility = View.VISIBLE
            layoutMeterPauseStop.visibility = View.GONE
            btnMeterPause.text = getString(R.string.button_pause)
        } else {
            btnMeterStart.visibility = View.GONE
            layoutMeterPauseStop.visibility = View.VISIBLE

            if (isRidePaused) {
                btnMeterPause.text = getString(R.string.button_resume)
            } else {
                btnMeterPause.text = getString(R.string.button_pause)
            }
        }
    }

    private fun sendCommandToService(action: String) {
        val intent = Intent(this, LocationService::class.java).apply {
            this.action = action
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
}