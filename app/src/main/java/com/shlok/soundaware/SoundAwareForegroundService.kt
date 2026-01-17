package com.shlok.soundaware

import android.app.*
import android.content.Intent
import android.media.RingtoneManager
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.util.Log
import androidx.core.app.NotificationCompat

class SoundAwareForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "soundaware_channel"
        const val ALERT_CHANNEL_ID = "soundaware_alert_channel"
        const val NOTIFICATION_ID = 1001
        const val CHECK_INTERVAL_MS = 3000L
        private const val TAG = "SoundAwareService"
    }

    private lateinit var bluetoothMonitor: BluetoothAudioMonitor
    private lateinit var usageTracker: UsageTracker

    private val handler = Handler(Looper.getMainLooper())
    private var isTracking = false
    private var lastCheckTime: Long = 0

    private val thresholds = listOf(25, 50, 75, 90, 100, 125, 150)

    override fun onCreate() {
        super.onCreate()
        Log.d(TAG, "🚀 Service onCreate()")

        createNotificationChannel()
        createAlertNotificationChannel()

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
        Log.d(TAG, "📞 onStartCommand() called")

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SoundAware")
            .setContentText("Monitoring paused")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)

        // Return START_STICKY so service restarts if killed
        return START_STICKY
    }

    // THIS IS CRITICAL - prevents service from stopping when app is swiped
    override fun onTaskRemoved(intent: Intent?) {
        Log.d(TAG, "⚠️ App removed from recents - but service continues!")

        // Check if user wants service to run
        val prefs = getSharedPreferences("SoundAwarePrefs", MODE_PRIVATE)
        val serviceEnabled = prefs.getBoolean("service_enabled", false)

        if (serviceEnabled) {
            // Restart the service
            val restartServiceIntent = Intent(applicationContext, this::class.java)
            val restartServicePendingIntent = PendingIntent.getService(
                applicationContext,
                1,
                restartServiceIntent,
                PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
            )

            val alarmService = getSystemService(ALARM_SERVICE) as AlarmManager
            alarmService.set(
                AlarmManager.ELAPSED_REALTIME,
                android.os.SystemClock.elapsedRealtime() + 1000,
                restartServicePendingIntent
            )

            Log.d(TAG, "🔄 Service will restart in 1 second")
        } else {
            Log.d(TAG, "🛑 Service disabled by user, will not restart")
            stopSelf()
        }

        super.onTaskRemoved(intent)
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

        handler.post(trackingRunnable)
    }

    private fun stopTracking() {
        if (!isTracking) return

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
        val timeDeltaMinutes = timeDeltaMs / 1000.0 / 60.0

        val riskForPeriod = usageTracker.calculateRiskForPeriod(timeDeltaMinutes)
        val newPercentage = usageTracker.addRiskAndGetPercentage(riskForPeriod)

        checkAndNotifyThresholds(newPercentage)
        updateNotification("Usage: ${newPercentage.toInt()}%")

        lastCheckTime = currentTime

        Log.d(TAG, "✅ Check complete: ${newPercentage.toInt()}% (added ${String.format("%.2f", riskForPeriod)} risk)")
    }

    private fun checkAndNotifyThresholds(currentPercentage: Double) {
        val lastNotified = usageTracker.getLastNotifiedThreshold()

        for (threshold in thresholds) {
            if (currentPercentage >= threshold && lastNotified < threshold) {
                showThresholdNotification(threshold, currentPercentage)
                usageTracker.saveLastNotifiedThreshold(threshold)
                break
            }
        }
    }

    private fun showThresholdNotification(threshold: Int, currentPercentage: Double) {
        val message = when {
            threshold < 100 -> "⚠️ You've used $threshold% of your safe daily listening limit"
            threshold == 100 -> "🚨 You've reached your safe daily listening limit!"
            else -> "⛔ You've exceeded your safe limit by ${threshold - 100}%!"
        }

        val notification = NotificationCompat.Builder(this, ALERT_CHANNEL_ID)
            .setContentTitle("SoundAware Alert")
            .setContentText(message)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setPriority(NotificationCompat.PRIORITY_MAX)
            .setCategory(NotificationCompat.CATEGORY_ALARM)
            .setVisibility(NotificationCompat.VISIBILITY_PUBLIC)
            .setAutoCancel(true)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setVibrate(longArrayOf(0, 500, 200, 500))
            .setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION))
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

    private fun createAlertNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                ALERT_CHANNEL_ID,
                "SoundAware Alerts",
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = "Important alerts about your listening safety"
                enableVibration(true)
                vibrationPattern = longArrayOf(0, 500, 200, 500)
                enableLights(true)
                setSound(
                    RingtoneManager.getDefaultUri(RingtoneManager.TYPE_NOTIFICATION),
                    null
                )
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        Log.d(TAG, "💀 Service onDestroy()")

        // Check if user wants service to run
        val prefs = getSharedPreferences("SoundAwarePrefs", MODE_PRIVATE)
        val serviceEnabled = prefs.getBoolean("service_enabled", false)

        if (serviceEnabled) {
            Log.d(TAG, "🔄 Service will restart because it's still enabled")
            // Service will be restarted by onTaskRemoved or by the system (START_STICKY)
        }

        stopTracking()
        bluetoothMonitor.stopMonitoring()
        super.onDestroy()
    }
}