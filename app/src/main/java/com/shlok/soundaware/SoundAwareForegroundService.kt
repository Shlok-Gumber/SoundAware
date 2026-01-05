package com.shlok.soundaware

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat

class SoundAwareForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "soundaware_channel"
        const val NOTIFICATION_ID = 1001
        const val CHECK_INTERVAL_MS = 3000L  // 3 seconds
        private const val TAG = "SoundAwareService"
    }

    private lateinit var bluetoothMonitor: BluetoothAudioMonitor
    private lateinit var usageTracker: UsageTracker

    private val handler = Handler(Looper.getMainLooper())
    private var isTracking = false
    private var lastCheckTime: Long = 0

    // Thresholds to notify at (in percentage)
    private val thresholds = listOf(25, 50, 75, 90, 100, 125, 150)

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        usageTracker = UsageTracker(this)

        bluetoothMonitor = BluetoothAudioMonitor(this)
        bluetoothMonitor.setListener(object : BluetoothAudioMonitor.BluetoothAudioListener {

            override fun onAudioPlaybackStarted(deviceName: String, streamType: String) {
                Log.d(TAG, "🎵 Audio playing on $deviceName via $streamType stream")
                startTracking()
            }

            override fun onAudioPlaybackStopped() {
                Log.d(TAG, "🔇 Audio playback stopped")
                stopTracking()
            }
        })
        bluetoothMonitor.startMonitoring()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SoundAware")
            .setContentText("Monitoring paused")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun startTracking() {
        if (isTracking) {
            Log.d(TAG, "⚠️ Already tracking, ignoring duplicate start")
            return
        }

        isTracking = true
        lastCheckTime = System.currentTimeMillis()

        Log.d(TAG, "▶️ Started tracking at ${getCurrentUsagePercentage().toInt()}%")
        updateNotification("Actively monitoring")

        // Start the periodic check
        handler.post(trackingRunnable)
    }

    private fun stopTracking() {
        if (!isTracking) return

        // Do final calculation before stopping
        performPeriodicCheck()

        isTracking = false
        handler.removeCallbacks(trackingRunnable)

        Log.d(TAG, "⏸️ Stopped tracking at ${getCurrentUsagePercentage().toInt()}%")
        updateNotification("Monitoring paused")
    }

    private val trackingRunnable = object : Runnable {
        override fun run() {
            if (isTracking) {
                performPeriodicCheck()
                handler.postDelayed(this, CHECK_INTERVAL_MS)
            }
        }
    }

    private fun performPeriodicCheck() {
        val currentTime = System.currentTimeMillis()
        val timeDeltaMs = currentTime - lastCheckTime
        val timeDeltaMinutes = timeDeltaMs / 1000.0 / 60.0  // Convert to minutes

        // Calculate risk for this time period
        val riskForPeriod = usageTracker.calculateRiskForPeriod(timeDeltaMinutes)

        // Add to accumulated risk and get new percentage
        val newPercentage = usageTracker.addRiskAndGetPercentage(riskForPeriod)

        // Check if we crossed any threshold
        checkAndNotifyThresholds(newPercentage)

        // Update notification with current percentage
        updateNotification("Usage: ${newPercentage.toInt()}%")

        // Update last check time
        lastCheckTime = currentTime

        Log.d(TAG, "✅ Check complete: ${newPercentage.toInt()}% (added ${String.format("%.2f", riskForPeriod)} risk)")
    }

    private fun checkAndNotifyThresholds(currentPercentage: Double) {
        val lastNotified = usageTracker.getLastNotifiedThreshold()

        for (threshold in thresholds) {
            if (currentPercentage >= threshold && lastNotified < threshold) {
                showThresholdNotification(threshold, currentPercentage)
                usageTracker.saveLastNotifiedThreshold(threshold)
                break  // Only notify one threshold at a time
            }
        }
    }

    private fun showThresholdNotification(threshold: Int, currentPercentage: Double) {
        val message = when {
            threshold < 100 -> "⚠️ You've used $threshold% of your safe daily listening limit"
            threshold == 100 -> "🚨 You've reached your safe daily listening limit!"
            else -> "⛔ You've exceeded your safe limit by ${threshold - 100}%!"
        }

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SoundAware Alert")
            .setContentText(message)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setAutoCancel(true)
            .build()

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(threshold, notification)

        Log.d(TAG, "🔔 Threshold notification: $threshold% (actual: ${currentPercentage.toInt()}%)")
    }

    private fun updateNotification(status: String) {
        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SoundAware")
            .setContentText(status)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()

        val notificationManager = getSystemService(NotificationManager::class.java)
        notificationManager.notify(NOTIFICATION_ID, notification)
    }

    private fun getCurrentUsagePercentage(): Double {
        return usageTracker.getCurrentUsagePercentage()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SoundAware Monitoring",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        stopTracking()
        bluetoothMonitor.stopMonitoring()
        super.onDestroy()
    }
}