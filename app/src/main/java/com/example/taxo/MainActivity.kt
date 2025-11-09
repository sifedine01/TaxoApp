package com.example.taxo

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.res.Configuration
import android.os.Build
import android.os.Bundle
import android.util.Log
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import androidx.localbroadcastmanager.content.LocalBroadcastManager
import com.google.android.gms.location.FusedLocationProviderClient
import com.google.android.gms.location.LocationServices
import com.google.android.gms.maps.CameraUpdateFactory
import com.google.android.gms.maps.GoogleMap
import com.google.android.gms.maps.OnMapReadyCallback
import com.google.android.gms.maps.SupportMapFragment
import com.google.android.gms.maps.model.LatLng
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.navigation.NavigationView
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import pub.devrel.easypermissions.EasyPermissions
import java.util.Locale

class MainActivity : AppCompatActivity(),
    OnMapReadyCallback,
    NavigationView.OnNavigationItemSelectedListener,
    EasyPermissions.PermissionCallbacks {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navigationView: NavigationView
    private lateinit var btnMenu: FloatingActionButton
    private lateinit var btnProfile: FloatingActionButton
    private lateinit var btnStart: Button
    private lateinit var btnPause: Button
    private lateinit var btnStop: Button
    private lateinit var tvDistance: TextView
    private lateinit var tvTime: TextView
    private lateinit var tvFare: TextView
    private lateinit var btnExpandMeter: ImageButton
    private lateinit var btnThemeToggle: ImageButton

    private var mMap: GoogleMap? = null
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private val defaultLocation = LatLng(36.8986, 10.1865)

    private var isTracking = false
    private var isRidePaused = false

    private lateinit var auth: FirebaseAuth
    private var currentUser: FirebaseUser? = null

    private var isReceiverRegistered = false

    private val rideUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            try {
                if (intent?.action == LocationService.BROADCAST_RIDE_UPDATE) {
                    val status =
                        intent.getSerializableExtra(LocationService.EXTRA_STATUS) as? HashMap<*, *>
                    isTracking = status?.get("isTracking") as? Boolean ?: false
                    isRidePaused = status?.get("isPaused") as? Boolean ?: false
                    val time = intent.getIntExtra(LocationService.EXTRA_TIME, 0)
                    val distance = intent.getDoubleExtra(LocationService.EXTRA_DISTANCE, 0.0)
                    val fare = intent.getDoubleExtra(LocationService.EXTRA_FARE, 0.0)
                    updateRideUI(time, distance, fare)
                    updateButtonUI()
                }
            } catch (e: Exception) {
                Log.e(TAG, "Error in broadcast receiver", e)
            }
        }
    }

    companion object {
        private const val LOCATION_PERMISSION_REQUEST_CODE = 1
        private const val TAG = "MainActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            setContentView(R.layout.activity_main)

            window.statusBarColor = ContextCompat.getColor(this, R.color.white)
            window.navigationBarColor = ContextCompat.getColor(this, R.color.white)

            initializeViews()

            fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
            auth = FirebaseAuth.getInstance()
            currentUser = auth.currentUser

            if (currentUser == null) {
                navigateToLoginScreen()
                return
            }

            setupMap()
            setupThemeToggleButton()
            setupClickListeners()
            setupNavigation()
            setupMeterButtons()
            setupBackPress()

            Log.d(TAG, "MainActivity created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
            Toast.makeText(this, "Error initializing app", Toast.LENGTH_SHORT).show()
        }
    }

    private fun initializeViews() {
        drawerLayout = findViewById(R.id.drawer_layout)
        navigationView = findViewById(R.id.nav_view)
        btnMenu = findViewById(R.id.btn_menu)
        btnProfile = findViewById(R.id.btn_profile)
        btnStart = findViewById(R.id.btn_start)
        btnPause = findViewById(R.id.btn_pause)
        btnStop = findViewById(R.id.btn_stop)
        tvDistance = findViewById(R.id.tv_distance_value)
        tvTime = findViewById(R.id.tv_time_value)
        tvFare = findViewById(R.id.tv_fare_value)
        btnExpandMeter = findViewById(R.id.btn_expand_meter)
        btnThemeToggle = findViewById(R.id.btn_theme_toggle)
    }

    private fun setupMap() {
        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as? SupportMapFragment
        mapFragment?.getMapAsync(this)
    }

    private fun setupClickListeners() {
        btnMenu.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        btnProfile.setOnClickListener {
            try {
                val intent = Intent(this, ProfileActivity::class.java)
                startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error opening profile", e)
                showToast("Error opening profile")
            }
        }

        btnExpandMeter.setOnClickListener {
            try {
                val intent = Intent(this, MeterActivity::class.java)
                startActivity(intent)
            } catch (e: Exception) {
                Log.e(TAG, "Error opening meter", e)
                showToast("Error opening meter")
            }
        }
    }

    private fun setupNavigation() {
        navigationView.setNavigationItemSelectedListener(this)
        navigationView.setCheckedItem(R.id.nav_home)
        updateNavHeader()

        val navFooter = navigationView.findViewById<View>(R.id.nav_footer)
        val btnNavLogout = navFooter?.findViewById<Button>(R.id.btn_nav_logout)
        btnNavLogout?.setOnClickListener {
            logout()
        }
    }

    private fun setupBackPress() {
        onBackPressedDispatcher.addCallback(this, object : OnBackPressedCallback(true) {
            override fun handleOnBackPressed() {
                if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                    drawerLayout.closeDrawer(GravityCompat.START)
                } else {
                    isEnabled = false
                    onBackPressedDispatcher.onBackPressed()
                }
            }
        })
    }

    private fun setupThemeToggleButton() {
        try {
            val currentNightMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
            if (currentNightMode == Configuration.UI_MODE_NIGHT_YES) {
                btnThemeToggle.setImageResource(R.drawable.ic_sun)
            } else {
                btnThemeToggle.setImageResource(R.drawable.ic_moon)
            }

            btnThemeToggle.setOnClickListener {
                val currentMode = resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK
                val newMode = if (currentMode == Configuration.UI_MODE_NIGHT_YES) {
                    AppCompatDelegate.MODE_NIGHT_NO
                } else {
                    AppCompatDelegate.MODE_NIGHT_YES
                }
                AppCompatDelegate.setDefaultNightMode(newMode)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error setting up theme toggle", e)
        }
    }

    override fun onMapReady(googleMap: GoogleMap) {
        try {
            mMap = googleMap
            mMap?.uiSettings?.isZoomControlsEnabled = true
            requestLocationAndNotificationPermissions()
        } catch (e: Exception) {
            Log.e(TAG, "Error in onMapReady", e)
        }
    }

    private fun requestLocationAndNotificationPermissions() {
        try {
            val perms = mutableListOf(
                Manifest.permission.ACCESS_FINE_LOCATION,
                Manifest.permission.ACCESS_COARSE_LOCATION
            )
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                perms.add(Manifest.permission.POST_NOTIFICATIONS)
            }

            if (EasyPermissions.hasPermissions(this, *perms.toTypedArray())) {
                enableMyLocation()
            } else {
                EasyPermissions.requestPermissions(
                    this,
                    "This app needs location and notification permissions to function.",
                    LOCATION_PERMISSION_REQUEST_CODE,
                    *perms.toTypedArray()
                )
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error requesting permissions", e)
        }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        permissions: Array<out String>,
        grantResults: IntArray
    ) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults)
        EasyPermissions.onRequestPermissionsResult(requestCode, permissions, grantResults, this)
    }

    override fun onPermissionsGranted(requestCode: Int, perms: List<String>) {
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            enableMyLocation()
        }
    }

    override fun onPermissionsDenied(requestCode: Int, perms: List<String>) {
        if (requestCode == LOCATION_PERMISSION_REQUEST_CODE) {
            showToast("You must allow location and notifications to use the app.")
            mMap?.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f))
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocation() {
        try {
            mMap?.let { map ->
                map.isMyLocationEnabled = true
                map.uiSettings.isMyLocationButtonEnabled = true
                fusedLocationClient.lastLocation.addOnSuccessListener { location ->
                    if (location != null) {
                        val userLocation = LatLng(location.latitude, location.longitude)
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(userLocation, 15f))
                    } else {
                        map.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f))
                    }
                }.addOnFailureListener { e ->
                    Log.e(TAG, "Error getting location", e)
                    map.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f))
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error enabling my location", e)
        }
    }

    private fun setupMeterButtons() {
        btnStart.setOnClickListener {
            sendCommandToService(LocationService.ACTION_START)
        }

        btnPause.setOnClickListener {
            if (!isRidePaused) {
                sendCommandToService(LocationService.ACTION_PAUSE)
            } else {
                sendCommandToService(LocationService.ACTION_RESUME)
            }
        }

        btnStop.setOnClickListener {
            sendCommandToService(LocationService.ACTION_STOP)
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
            showToast("Error: Could not $action ride")
        }
    }

    private fun updateRideUI(time: Int, distance: Double, fare: Double) {
        try {
            val minutes = time / 60
            val seconds = time % 60
            tvTime.text = String.format(Locale.US, "%02d:%02d", minutes, seconds)
            tvDistance.text = String.format(Locale.US, "%.1f", distance)
            tvFare.text = String.format(Locale.US, "%.2f", fare)
        } catch (e: Exception) {
            Log.e(TAG, "Error updating ride UI", e)
        }
    }

    private fun updateButtonUI() {
        try {
            if (!isTracking) {
                btnStart.visibility = View.VISIBLE
                btnPause.visibility = View.GONE
                btnStop.visibility = View.GONE
                btnPause.text = getString(R.string.button_pause)
            } else {
                btnStart.visibility = View.GONE
                btnPause.visibility = View.VISIBLE
                btnStop.visibility = View.VISIBLE

                if (isRidePaused) {
                    btnPause.text = getString(R.string.button_resume)
                } else {
                    btnPause.text = getString(R.string.button_pause)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Error updating button UI", e)
        }
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
        try {
            when (item.itemId) {
                R.id.nav_home -> {}
                R.id.nav_profile -> {
                    val intent = Intent(this, ProfileActivity::class.java)
                    startActivity(intent)
                }
                R.id.nav_emergency -> showToast(getString(R.string.toast_nav_emergency))
                R.id.nav_reviews -> showToast(getString(R.string.toast_nav_reviews))
            }
            drawerLayout.closeDrawer(GravityCompat.START)
        } catch (e: Exception) {
            Log.e(TAG, "Error handling navigation", e)
        }
        return true
    }

    private fun updateNavHeader() {
        try {
            val headerView = navigationView.getHeaderView(0)
            val tvNavName = headerView.findViewById<TextView>(R.id.nav_header_name)
            val tvNavEmail = headerView.findViewById<TextView>(R.id.nav_header_email)

            tvNavName.text = currentUser?.displayName ?: getString(R.string.driver_name)
            tvNavEmail.text = currentUser?.email ?: getString(R.string.driver_email_placeholder)
        } catch (e: Exception) {
            Log.e(TAG, "Error updating nav header", e)
        }
    }

    private fun logout() {
        try {
            sendCommandToService(LocationService.ACTION_STOP)
            auth.signOut()
            showToast(getString(R.string.toast_logged_out))

            if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
                drawerLayout.closeDrawer(GravityCompat.START)
            }

            navigateToLoginScreen()
        } catch (e: Exception) {
            Log.e(TAG, "Error during logout", e)
            navigateToLoginScreen()
        }
    }

    private fun navigateToLoginScreen() {
        try {
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        } catch (e: Exception) {
            Log.e(TAG, "Error navigating to login", e)
            finish()
        }
    }

    private fun showToast(message: String) {
        try {
            Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing toast", e)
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

    override fun onDestroy() {
        try {
            if (isReceiverRegistered) {
                LocalBroadcastManager.getInstance(this).unregisterReceiver(rideUpdateReceiver)
                isReceiverRegistered = false
            }
            mMap = null
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy", e)
        } finally {
            super.onDestroy()
        }
    }
}