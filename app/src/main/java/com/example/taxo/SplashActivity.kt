package com.example.taxo

import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat
import com.google.firebase.auth.FirebaseAuth

class SplashActivity : AppCompatActivity() {

    private val SPLASH_DELAY: Long = 2000
    private lateinit var auth: FirebaseAuth
    private var handler: Handler? = null
    private var runnable: Runnable? = null

    companion object {
        private const val TAG = "SplashActivity"
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        try {
            setContentView(R.layout.activity_splash)

            window.statusBarColor = ContextCompat.getColor(this, R.color.white)
            window.navigationBarColor = ContextCompat.getColor(this, R.color.white)

            auth = FirebaseAuth.getInstance()

            handler = Handler(Looper.getMainLooper())
            runnable = Runnable {
                try {
                    navigateToNextScreen()
                } catch (e: Exception) {
                    Log.e(TAG, "Error navigating from splash", e)
                    navigateToLogin()
                }
            }

            handler?.postDelayed(runnable!!, SPLASH_DELAY)

            Log.d(TAG, "SplashActivity created successfully")
        } catch (e: Exception) {
            Log.e(TAG, "Error in onCreate", e)
            navigateToLogin()
        }
    }

    private fun navigateToNextScreen() {
        try {
            val currentUser = auth.currentUser
            if (currentUser != null) {
                Log.d(TAG, "User logged in, going to MainActivity")
                val intent = Intent(this, MainActivity::class.java)
                intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                startActivity(intent)
            } else {
                Log.d(TAG, "No user, going to LoginActivity")
                navigateToLogin()
            }
            finish()
        } catch (e: Exception) {
            Log.e(TAG, "Error in navigateToNextScreen", e)
            navigateToLogin()
        }
    }

    private fun navigateToLogin() {
        try {
            val intent = Intent(this, LoginActivity::class.java)
            intent.flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
            startActivity(intent)
            finish()
        } catch (e: Exception) {
            Log.e(TAG, "Critical error: cannot navigate to login", e)
            finish()
        }
    }

    override fun onDestroy() {
        try {
            runnable?.let { handler?.removeCallbacks(it) }
            handler = null
            runnable = null
        } catch (e: Exception) {
            Log.e(TAG, "Error in onDestroy", e)
        } finally {
            super.onDestroy()
        }
    }
}