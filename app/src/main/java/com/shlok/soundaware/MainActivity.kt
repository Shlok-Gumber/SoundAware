package com.shlok.soundaware

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.widget.Button
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.ContextCompat

class MainActivity : AppCompatActivity() {

    private lateinit var toggleButton: Button
    private lateinit var statusText: TextView
    private var isServiceRunning = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        toggleButton = findViewById(R.id.toggleServiceButton)
        statusText = findViewById(R.id.statusText)

        // Load service state
        isServiceRunning = getSharedPreferences("SoundAwarePrefs", MODE_PRIVATE)
            .getBoolean("service_enabled", false)

        updateUI()

        toggleButton.setOnClickListener {
            if (isServiceRunning) {
                stopMonitoringService()
            } else {
                startMonitoringService()
            }
        }
    }

    private fun startMonitoringService() {
        val intent = Intent(this, SoundAwareForegroundService::class.java)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }

        // Save state
        getSharedPreferences("SoundAwarePrefs", MODE_PRIVATE)
            .edit()
            .putBoolean("service_enabled", true)
            .apply()

        isServiceRunning = true
        updateUI()
    }

    private fun stopMonitoringService() {
        val intent = Intent(this, SoundAwareForegroundService::class.java)
        stopService(intent)

        // Save state
        getSharedPreferences("SoundAwarePrefs", MODE_PRIVATE)
            .edit()
            .putBoolean("service_enabled", false)
            .apply()

        isServiceRunning = false
        updateUI()
    }

    private fun updateUI() {
        if (isServiceRunning) {
            toggleButton.text = "Turn OFF Monitoring"
            toggleButton.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_red_light)
            statusText.text = "Actively Monitoring"
            statusText.setTextColor(ContextCompat.getColor(this, android.R.color.holo_green_light))
        } else {
            toggleButton.text = "Turn ON Monitoring"
            toggleButton.backgroundTintList = ContextCompat.getColorStateList(this, android.R.color.holo_green_light)
            statusText.text = "Service is OFF"
            statusText.setTextColor(ContextCompat.getColor(this, android.R.color.darker_gray))
        }
    }
}