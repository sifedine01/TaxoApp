package com.example.taxo

import android.Manifest
import android.annotation.SuppressLint
import android.content.*
import android.content.res.Configuration
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.IBinder
import android.provider.Settings
import android.util.Log
import android.view.MenuItem
import android.view.View
import android.widget.Button
import android.widget.ImageButton
import android.widget.TextView
import android.widget.Toast
import androidx.activity.OnBackPressedCallback
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.core.content.ContextCompat
import androidx.core.view.GravityCompat
import androidx.core.view.WindowCompat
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

    private lateinit var mMap: GoogleMap
    private lateinit var fusedLocationClient: FusedLocationProviderClient
    private val defaultLocation = LatLng(36.8986, 10.1865)

    private var isTracking = false
    private var isRidePaused = false

    private lateinit var auth: FirebaseAuth
    private var currentUser: FirebaseUser? = null

    private val rideUpdateReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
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
        }
    }

    companion object {
        private const val LOCATION_PERMISSION_REQUEST_CODE = 1
        private const val NOTIFICATION_PERMISSION_REQUEST_CODE = 2
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        window.statusBarColor = ContextCompat.getColor(this, R.color.white)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.white)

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

        fusedLocationClient = LocationServices.getFusedLocationProviderClient(this)
        auth = FirebaseAuth.getInstance()
        currentUser = auth.currentUser

        if (currentUser == null) {
            navigateToLoginScreen()
            return
        }

        val mapFragment = supportFragmentManager
            .findFragmentById(R.id.map) as SupportMapFragment
        mapFragment.getMapAsync(this)

        setupThemeToggleButton()

        btnMenu.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }
        btnProfile.setOnClickListener {
            val intent = Intent(this, ProfileActivity::class.java)
            startActivity(intent)
        }
        btnExpandMeter.setOnClickListener {
            val intent = Intent(this, MeterActivity::class.java)
            startActivity(intent)
        }
        navigationView.setNavigationItemSelectedListener(this)
        navigationView.setCheckedItem(R.id.nav_home)
        updateNavHeader()
        val navFooter = navigationView.findViewById<View>(R.id.nav_footer)
        val btnNavLogout = navFooter?.findViewById<Button>(R.id.btn_nav_logout)
        btnNavLogout?.setOnClickListener {
            logout()
        }
        setupMeterButtons()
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
    }

    override fun onMapReady(googleMap: GoogleMap) {
        mMap = googleMap
        mMap.uiSettings.isZoomControlsEnabled = true
        requestLocationAndNotificationPermissions()
    }
    private fun requestLocationAndNotificationPermissions() {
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
            mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f))
        }
    }

    @SuppressLint("MissingPermission")
    private fun enableMyLocation() {
        mMap.isMyLocationEnabled = true
        mMap.uiSettings.isMyLocationButtonEnabled = true
        fusedLocationClient.lastLocation.addOnSuccessListener { location ->
            if (location != null) {
                val userLocation = LatLng(location.latitude, location.longitude)
                mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(userLocation, 15f))
            } else {
                mMap.moveCamera(CameraUpdateFactory.newLatLngZoom(defaultLocation, 12f))
            }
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
        val intent = Intent(this, LocationService::class.java).apply {
            this.action = action
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }
    private fun updateRideUI(time: Int, distance: Double, fare: Double) {
        val minutes = time / 60
        val seconds = time % 60
        tvTime.text = String.format(Locale.US, "%02d:%02d", minutes, seconds)
        tvDistance.text = String.format(Locale.US, "%.1f", distance)
        tvFare.text = String.format(Locale.US, "%.2f", fare)
    }

    private fun updateButtonUI() {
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
    }

    override fun onNavigationItemSelected(item: MenuItem): Boolean {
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
        return true
    }

    private fun updateNavHeader() {
        val headerView = navigationView.getHeaderView(0)
        val tvNavName = headerView.findViewById<TextView>(R.id.nav_header_name)
        val tvNavEmail = headerView.findViewById<TextView>(R.id.nav_header_email)

        tvNavName.text = currentUser?.displayName ?: getString(R.string.driver_name)
        tvNavEmail.text = currentUser?.email ?: getString(R.string.driver_email_placeholder)
    }

    private fun logout() {
        sendCommandToService(LocationService.ACTION_STOP)
        auth.signOut()
        showToast(getString(R.string.toast_logged_out))

        if (drawerLayout.isDrawerOpen(GravityCompat.START)) {
            drawerLayout.closeDrawer(GravityCompat.START)
        }

        navigateToLoginScreen()
    }

    private fun navigateToLoginScreen() {
        val intent = Intent(this, LoginActivity::class.java)
        intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        startActivity(intent)
        finish()
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    override fun onStart() {
        super.onStart()
        LocalBroadcastManager.getInstance(this).registerReceiver(
            rideUpdateReceiver,
            IntentFilter(LocationService.BROADCAST_RIDE_UPDATE)
        )
        sendCommandToService(LocationService.ACTION_REQUEST_UPDATE)
    }

    override fun onStop() {
        super.onStop()
        LocalBroadcastManager.getInstance(this).unregisterReceiver(rideUpdateReceiver)
    }
}