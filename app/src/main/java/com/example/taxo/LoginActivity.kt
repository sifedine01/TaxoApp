package com.example.taxo

import android.app.DatePickerDialog
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.Button
import android.widget.EditText
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.constraintlayout.widget.ConstraintLayout
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import com.google.android.material.tabs.TabLayout
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.UserProfileChangeRequest
import com.google.firebase.firestore.FirebaseFirestore
import java.util.Calendar

class LoginActivity : AppCompatActivity() {

    private lateinit var tabLayout: TabLayout
    private lateinit var loginGroup: ConstraintLayout
    private lateinit var signupGroup: ConstraintLayout
    private lateinit var etLoginEmail: EditText
    private lateinit var etLoginPass: EditText
    private lateinit var btnLogin: Button
    private lateinit var etSignupName: EditText
    private lateinit var etSignupEmail: EditText
    private lateinit var etSignupDob: EditText
    private lateinit var etSignupPass: EditText
    private lateinit var btnSignup: Button
    private lateinit var auth: FirebaseAuth
    private lateinit var db: FirebaseFirestore
    private var selectedDob: String = ""

    companion object {
        private const val TAG = "LoginActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            window.statusBarColor = ContextCompat.getColor(this, R.color.taxi_yellow)
            WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = true

            window.navigationBarColor = ContextCompat.getColor(this, R.color.white)

            setContentView(R.layout.activity_login)

            auth = FirebaseAuth.getInstance()
            db = FirebaseFirestore.getInstance()

            initializeViews()
            setupTabLayout()
            setupClickListeners()

            Log.d(TAG, "LoginActivity created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
            Toast.makeText(this, "Error initializing login screen", Toast.LENGTH_SHORT).show()
        }
    }

    private fun initializeViews() {
        tabLayout = findViewById(R.id.tab_layout)
        loginGroup = findViewById(R.id.group_login)
        signupGroup = findViewById(R.id.group_signup)

        etLoginEmail = findViewById(R.id.et_login_email)
        etLoginPass = findViewById(R.id.et_login_password)
        btnLogin = findViewById(R.id.btn_login)

        etSignupName = findViewById(R.id.et_signup_name)
        etSignupEmail = findViewById(R.id.et_signup_email)
        etSignupDob = findViewById(R.id.et_signup_dob)
        etSignupPass = findViewById(R.id.et_signup_password)
        btnSignup = findViewById(R.id.btn_signup)
    }

    private fun setupTabLayout() {
        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab?) {
                when (tab?.position) {
                    0 -> {
                        loginGroup.visibility = View.VISIBLE
                        signupGroup.visibility = View.GONE
                    }
                    1 -> {
                        loginGroup.visibility = View.GONE
                        signupGroup.visibility = View.VISIBLE
                    }
                }
            }
            override fun onTabUnselected(tab: TabLayout.Tab?) {}
            override fun onTabReselected(tab: TabLayout.Tab?) {}
        })
    }

    private fun setupClickListeners() {
        etSignupDob.setOnClickListener {
            showDatePickerDialog()
        }

        btnLogin.setOnClickListener {
            performLogin()
        }

        btnSignup.setOnClickListener {
            performSignup()
        }
    }

    private fun performLogin() {
        try {
            val email = etLoginEmail.text.toString().trim()
            val password = etLoginPass.text.toString().trim()

            if (email.isEmpty() || password.isEmpty()) {
                showToast(getString(R.string.toast_empty_fields))
                return
            }

            auth.signInWithEmailAndPassword(email, password)
                .addOnSuccessListener {
                    showToast(getString(R.string.toast_login_success))
                    navigateToMain()
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Login failed", e)
                    showToast(getString(R.string.toast_login_fail, e.localizedMessage ?: "Unknown error"))
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error in performLogin", e)
            showToast("Login error occurred")
        }
    }

    private fun performSignup() {
        try {
            val name = etSignupName.text.toString().trim()
            val email = etSignupEmail.text.toString().trim()
            val password = etSignupPass.text.toString().trim()

            if (name.isEmpty() || email.isEmpty() || password.isEmpty() || selectedDob.isEmpty()) {
                showToast(getString(R.string.toast_empty_fields))
                return
            }

            auth.createUserWithEmailAndPassword(email, password)
                .addOnSuccessListener { authResult ->
                    val user = authResult.user
                    val profileUpdates = UserProfileChangeRequest.Builder()
                        .setDisplayName(name)
                        .build()

                    user?.updateProfile(profileUpdates)
                        ?.addOnCompleteListener { task ->
                            if (task.isSuccessful) {
                                saveUserToFirestore(user.uid, name, email, selectedDob)
                            } else {
                                Log.e(TAG, "Profile update failed", task.exception)
                                showToast(getString(R.string.toast_signup_fail_profile))
                            }
                            showToast(getString(R.string.toast_signup_success))
                            navigateToMain()
                        }
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Signup failed", e)
                    showToast(getString(R.string.toast_signup_fail, e.localizedMessage ?: "Unknown error"))
                }
        } catch (e: Exception) {
            Log.e(TAG, "Error in performSignup", e)
            showToast("Signup error occurred")
        }
    }

    private fun showDatePickerDialog() {
        try {
            val calendar = Calendar.getInstance()
            val year = calendar.get(Calendar.YEAR)
            val month = calendar.get(Calendar.MONTH)
            val day = calendar.get(Calendar.DAY_OF_MONTH)

            val datePickerDialog = DatePickerDialog(
                this,
                { _, selectedYear, selectedMonth, selectedDay ->
                    val formattedDate = "$selectedDay/${selectedMonth + 1}/$selectedYear"
                    etSignupDob.setText(formattedDate)
                    selectedDob = formattedDate
                },
                year,
                month,
                day
            )
            datePickerDialog.datePicker.maxDate = System.currentTimeMillis()
            datePickerDialog.show()
        } catch (e: Exception) {
            Log.e(TAG, "Error showing date picker", e)
            showToast("Error opening date picker")
        }
    }

    private fun saveUserToFirestore(uid: String, name: String, email: String, dob: String) {
        try {
            val userMap = hashMapOf(
                "name" to name,
                "email" to email,
                "dob" to dob,
                "joinedAt" to System.currentTimeMillis()
            )

            db.collection("drivers").document(uid)
                .set(userMap)
                .addOnSuccessListener {
                    Log.d(TAG, "User data saved successfully")
                }
                .addOnFailureListener { e ->
                    Log.e(TAG, "Error saving user to Firestore", e)
                }
        } catch (e: Exception) {
            Log.e(TAG, "Exception in saveUserToFirestore", e)
        }
    }

    private fun navigateToMain() {
        try {
            val intent = Intent(this, MainActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        } catch (e: Exception) {
            Log.e(TAG, "Error navigating to main", e)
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
}