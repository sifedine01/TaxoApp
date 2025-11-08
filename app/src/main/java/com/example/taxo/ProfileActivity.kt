package com.example.taxo

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.LayoutInflater
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.zxing.BarcodeFormat
import com.google.zxing.MultiFormatWriter
import com.google.zxing.common.BitMatrix
import com.journeyapps.barcodescanner.BarcodeEncoder
import java.util.Locale

class ProfileActivity : AppCompatActivity() {

    // ... (All your variables are correct) ...
    private lateinit var btnBack: ImageView
    private lateinit var btnLogout: Button
    private lateinit var tvDriverName: TextView
    private lateinit var imgProfilePic: ImageView
    private lateinit var imgQrCode: ImageView
    private lateinit var statsContainer: LinearLayout
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // --- CODE ADDED BACK ---
        // Status bar is ALWAYS yellow
        window.statusBarColor = ContextCompat.getColor(this, R.color.taxi_yellow)
        // Make status bar icons DARK (to be visible on yellow)
        WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

        // Nav bar follows the theme (white/dark)
        window.navigationBarColor = ContextCompat.getColor(this, R.color.white)
        // Nav bar icons are set by the theme
        // --- END ---

        setContentView(R.layout.activity_profile)

        btnBack = findViewById(R.id.btn_back)
        btnLogout = findViewById(R.id.btn_logout)
        tvDriverName = findViewById(R.id.tv_driver_name)
        imgProfilePic = findViewById(R.id.img_profile_pic)
        imgQrCode = findViewById(R.id.img_qr_code)
        statsContainer = findViewById(R.id.stats_container)

        auth = FirebaseAuth.getInstance()
        db = FirebaseFirestore.getInstance()

        val currentUser = auth.currentUser
        if (currentUser != null) {
            populateUiAndGenerateQr(currentUser)
            loadDriverStats(currentUser.uid)
        } else {
            logout()
        }

        btnBack.setOnClickListener {
            onBackPressedDispatcher.onBackPressed()
        }

        btnLogout.setOnClickListener {
            logout()
        }
    }

    // ... (All other functions are correct) ...

    private fun populateUiAndGenerateQr(user: FirebaseUser) {
        tvDriverName.text = user.displayName ?: getString(R.string.profile_no_name)
        imgProfilePic.setImageResource(R.drawable.ic_profile_placeholder)

        db.collection("drivers").document(user.uid).get()
            .addOnSuccessListener { document ->

                val qrCodeData: String

                if (document.exists()) {
                    val name = document.getString("name") ?: user.displayName ?: "No Name"
                    val email = document.getString("email") ?: user.email ?: "No Email"
                    val dob = document.getString("dob") ?: "N/A"

                    tvDriverName.text = name
                    qrCodeData = "Name: $name\nEmail: $email\nBirthday: $dob"

                } else {
                    Log.w("ProfileActivity", "Driver document does not exist for UID: ${user.uid}")
                    val name = user.displayName ?: "No Name"
                    val email = user.email ?: "No Email"

                    tvDriverName.text = name
                    qrCodeData = "Name: $name\nEmail: $email\nBirthday: N/A"
                }

                generateQrCode(qrCodeData)
            }
            .addOnFailureListener {
                Log.e("ProfileActivity", "Failed to fetch driver details", it)
                generateQrCode("DriverID: ${user.uid}\nError: Could not fetch details")
            }
    }

    private fun generateQrCode(text: String) {
        try {
            val multiFormatWriter = MultiFormatWriter()
            val bitMatrix: BitMatrix = multiFormatWriter.encode(text, BarcodeFormat.QR_CODE, 600, 600)
            val barcodeEncoder = BarcodeEncoder()
            val bitmap = barcodeEncoder.createBitmap(bitMatrix)
            imgQrCode.setImageBitmap(bitmap)
        } catch (e: Exception) {
            Log.e("ProfileActivity", "Failed to generate QR code", e)
            showToast("Failed to generate QR code")
        }
    }

    private fun loadDriverStats(driverId: String) {
        Log.d("ProfileActivity", "Loading stats for driverId: $driverId")

        statsContainer.removeAllViews()

        db.collection("rides")
            .whereEqualTo("driverId", driverId)
            .get()
            .addOnSuccessListener { snapshot ->
                if (snapshot.isEmpty) {
                    Log.d("ProfileActivity", "No rides found for this driver. Showing default stats.")
                    showDefaultStats()
                    return@addOnSuccessListener
                }

                Log.d("ProfileActivity", "Found ${snapshot.size()} rides. Calculating totals.")

                var totalRides = 0
                var totalDistance = 0.0
                var totalTimeSeconds = 0

                for (doc in snapshot.documents) {
                    totalRides++
                    totalDistance += doc.getDouble("distanceKm") ?: 0.0
                    totalTimeSeconds += doc.getLong("timeSeconds")?.toInt() ?: 0
                }

                val totalTimeHours = totalTimeSeconds / 3600.0
                val avgDistance = if (totalRides > 0) totalDistance / totalRides else 0.0

                addStatToTable("Total Kilometers", String.format(Locale.US, "%.1f km", totalDistance))
                addStatToTable("Total Trips", "$totalRides Trips")
                addStatToTable("Total Time", String.format(Locale.US, "%.1f Hour", totalTimeHours))
                addStatToTable("AVG Distance", String.format(Locale.US, "%.1f km", avgDistance))

            }
            .addOnFailureListener { e ->
                Log.e("ProfileActivity", "Failed to load driver stats", e)
                statsContainer.removeAllViews()
                showDefaultStats()
            }
    }

    private fun showDefaultStats() {
        addStatToTable("Total Kilometers", "0.0 km")
        addStatToTable("Total Trips", "0 Trips")
        addStatToTable("Total Time", "0.0 Hour")
        addStatToTable("AVG Distance", "0.0 km")
    }

    private fun addStatToTable(label: String, value: String) {
        val inflater = getSystemService(Context.LAYOUT_INFLATER_SERVICE) as LayoutInflater
        val statView = inflater.inflate(R.layout.item_profile_stat, statsContainer, false)

        val tvLabel = statView.findViewById<TextView>(R.id.tv_stat_label)
        val tvValue = statView.findViewById<TextView>(R.id.tv_stat_value)

        tvLabel.text = label
        tvValue.text = value

        statsContainer.addView(statView)
    }

    private fun logout() {
        auth.signOut()
        showToast(getString(R.string.toast_logged_out))

        val intent = Intent(this, LoginActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
        }
        startActivity(intent)
        finish()
    }

    private fun showToast(message: String) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }
}