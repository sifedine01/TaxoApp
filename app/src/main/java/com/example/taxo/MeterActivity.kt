package com.example.taxo

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ActivityInfo
import android.os.Build
import android.os.Bundle
import android.util.Log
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

    private lateinit var tvMeterFare: TextView
    private lateinit var tvMeterDistance: TextView
    private lateinit var tvMeterTime: TextView

    private lateinit var btnMeterStart: Button
    private lateinit var btnMeterPause: Button
    private lateinit var btnMeterStop: Button
    private lateinit var btnMeterClose: ImageButton
    private lateinit var layoutMeterPauseStop: LinearLayout

    private var isTracking = false
    private var isRidePaused = false
    private var isReceiverRegistered = false

    companion object {
        private const val TAG = "MeterActivity"
    }

    private val rideUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            try {
                if (intent?.action == LocationService.BROADCAST_RIDE_UPDATE) {
                    val status = intent.getSerializableExtra(LocationService.EXTRA_STATUS) as? HashMap<*, *>
                    isTracking = status?.get("isTracking") as? Boolean ?: false
                    isRidePaused = status?.get("isPaused") as? Boolean ?: false

                    val fare = intent.getDoubleExtra(LocationService.EXTRA_FARE, 0.0)
                    val distance = intent.getDoubleExtra(LocationService.EXTRA_DISTANCE, 0.0)
                    val time = intent.getIntExtra(LocationService.EXTRA_TIME, 0)

                    updateMeterUI(fare, distance, time)
                    updateButtonUI()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in broadcast receiver", e)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            setContentView(R.layout.activity_meter)

            requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE

            setupFullScreen()
            initializeViews()
            setupClickListeners()

            Log.d(TAG, "MeterActivity created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
            finish()
        }
    }

    private fun setupFullScreen() {
        try {
            WindowCompat.setDecorFitsSystemWindows(window, false)
            WindowInsetsControllerCompat(window, window.decorView).let { controller ->
                controller.hide(WindowInsetsCompat.Type.systemBars())
                controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
            window.navigationBarColor = ContextCompat.getColor(this, R.color.white)
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightNavigationBars = true
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up full screen", e)
        }
    }

    private fun initializeViews() {
        tvMeterFare = findViewById(R.id.tv_meter_fare)
        tvMeterDistance = findViewById(R.id.tv_meter_distance)
        tvMeterTime = findViewById(R.id.tv_meter_time)

        btnMeterStart = findViewById(R.id.btn_meter_start)
        btnMeterPause = findViewById(R.id.btn_meter_pause)
        btnMeterStop = findViewById(R.id.btn_meter_stop)
        btnMeterClose = findViewById(R.id.btn_meter_close)
        layoutMeterPauseStop = findViewById(R.id.layout_meter_pause_stop)
    }

    private fun setupClickListeners() {
        btnMeterClose.setOnClickListener {
            finish()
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
            finish()
        }
    }

    override fun onStart() {
        super.onStart()
        try {
            if (!isReceiverRegistered) {
                LocalBroadcastManager.getInstance(this).registerReceiver(
                    rideUpdateReceiver,
                    IntentFilter(LocationService.BROADCAST_RIDE_UPDATE)
                )
                isReceiverRegistered = true
                Log.d(TAG, "Receiver registered")
            }
            sendCommandToService(LocationService.ACTION_REQUEST_UPDATE)
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStart", e)
        }
    }

    override fun onStop() {
        super.onStop()
        try {
            if (isReceiverRegistered) {
                LocalBroadcastManager.getInstance(this).unregisterReceiver(rideUpdateReceiver)
                isReceiverRegistered = false
                Log.d(TAG, "Receiver unregistered")
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onStop", e)
        }
    }

    private fun updateMeterUI(fare: Double, distance: Double, time: Int) {
        try {
            tvMeterFare.text = String.format(Locale.US, "%.2f", fare)
            tvMeterDistance.text = String.format(Locale.US, "%.2f", distance)

            val minutes = time / 60
            val seconds = time % 60
            tvMeterTime.text = String.format(Locale.US, "%02d:%02d", minutes, seconds)
        } catch (e: Exception) {
            Log.e(TAG, "Error updating meter UI", e)
        }
    }

    private fun updateButtonUI() {
        try {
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
        } catch (e: Exception) {
            Log.e(TAG, "Error updating button UI", e)
        }
    }

    private fun sendCommandToService(action: String) {
        try {
            val intent = Intent(this, LocationService::class.java).apply {
                this.action = action
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error sending command to service: $action", e)
        }
    }

    override fun onDestroy() {
        try {
            if (isReceiverRegistered) {
                LocalBroadcastManager.getInstance(this).unregisterReceiver(rideUpdateReceiver)
                isReceiverRegistered = false
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy", e)
        } finally {
            super.onDestroy()
        }
    }
}