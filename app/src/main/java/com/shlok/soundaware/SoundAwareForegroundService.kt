package com.shlok.soundaware

import android.app.*
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat

class SoundAwareForegroundService : Service() {

    companion object {
        const val CHANNEL_ID = "soundaware_channel"
        const val NOTIFICATION_ID = 1001
    }

    private lateinit var bluetoothMonitor: BluetoothAudioMonitor

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()

        bluetoothMonitor = BluetoothAudioMonitor(this)
        bluetoothMonitor.setListener(object : BluetoothAudioMonitor.BluetoothAudioListener {

            override fun onAudioPlaybackStarted(deviceName: String, streamType: String) {
                Log.d("Service", "🎵 Audio playing on $deviceName via $streamType stream")
                // TODO: Start your volume monitoring logic here
                // This is where you'd track volume levels, duration, etc.
            }

            override fun onAudioPlaybackStopped() {
                Log.d("Service", "🔇 Audio playback stopped")
                // TODO: Stop your volume monitoring logic here
            }
        })
        bluetoothMonitor.startMonitoring()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {

        val notification = NotificationCompat.Builder(this, CHANNEL_ID)
            .setContentTitle("SoundAware is running")
            .setContentText("Monitoring your sound usage")
            .setSmallIcon(R.mipmap.ic_launcher)
            .setOngoing(true)
            .build()

        startForeground(NOTIFICATION_ID, notification)
        return START_STICKY
    }

    override fun onBind(intent: Intent?): IBinder? = null

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "SoundAware Foreground Service",
                NotificationManager.IMPORTANCE_LOW
            )
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    override fun onDestroy() {
        bluetoothMonitor.stopMonitoring()
        super.onDestroy()
    }
}