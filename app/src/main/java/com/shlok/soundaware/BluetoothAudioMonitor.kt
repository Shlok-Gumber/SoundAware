package com.shlok.soundaware

import android.bluetooth.BluetoothDevice
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.util.Log

class BluetoothAudioMonitor(private val context: Context) {

    companion object {
        private const val TAG = "BluetoothAudioMonitor"
        private const val PLAYBACK_CHECK_INTERVAL = 1000L // Check every 1 second
    }

    private var listener: BluetoothAudioListener? = null
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private var isAudioPlaying = false
    private val handler = Handler(Looper.getMainLooper())
    private var playbackCheckRunnable: Runnable? = null

    interface BluetoothAudioListener {
        fun onAudioPlaybackStarted(deviceName: String, streamType: String)
        fun onAudioPlaybackStopped()
    }

    private val bluetoothReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            when (intent?.action) {
                BluetoothDevice.ACTION_ACL_CONNECTED -> {
                    val device = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    device?.let { checkIfAudioDevice(it) }
                }
                BluetoothDevice.ACTION_ACL_DISCONNECTED -> {
                    checkAudioDeviceStatus()
                }
                AudioManager.ACTION_HEADSET_PLUG,
                AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED -> {
                    checkAudioDeviceStatus()
                }
            }
        }
    }

    fun setListener(listener: BluetoothAudioListener) {
        this.listener = listener
    }

    fun startMonitoring() {
        val filter = IntentFilter().apply {
            addAction(BluetoothDevice.ACTION_ACL_CONNECTED)
            addAction(BluetoothDevice.ACTION_ACL_DISCONNECTED)
            addAction(AudioManager.ACTION_HEADSET_PLUG)
            addAction(AudioManager.ACTION_SCO_AUDIO_STATE_UPDATED)
        }
        context.registerReceiver(bluetoothReceiver, filter)

        // Check initial state
        checkAudioDeviceStatus()
    }

    fun stopMonitoring() {
        try {
            context.unregisterReceiver(bluetoothReceiver)
        } catch (e: Exception) {
            Log.e(TAG, "Error unregistering receiver", e)
        }
        stopPlaybackMonitoring()
    }

    private fun checkIfAudioDevice(device: BluetoothDevice) {
        try {
            // Check permission for Android 12+
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                if (context.checkSelfPermission(android.Manifest.permission.BLUETOOTH_CONNECT)
                    != android.content.pm.PackageManager.PERMISSION_GRANTED) {
                    Log.w(TAG, "BLUETOOTH_CONNECT permission not granted")
                    return
                }
            }

            val deviceClass = device.bluetoothClass?.deviceClass

            // Check if it's an audio device based on device class
            val isAudioDevice = when (deviceClass) {
                // Headphones
                0x0404 -> true
                // Headset
                0x0408 -> true
                // Hands-free device
                0x0420 -> true
                // Wearable headset
                0x0418 -> true
                // Earbuds (generic audio/video)
                0x041C -> true
                else -> false
            }

            if (isAudioDevice) {
                val deviceName = device.name ?: "Unknown Device"
                Log.d(TAG, "Audio device connected: $deviceName")

                // Start monitoring for audio playback
                startPlaybackMonitoring()
            } else {
                Log.d(TAG, "Non-audio device connected: ${device.name}, class: $deviceClass")
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException while checking device", e)
        }
    }

    /**
     * Checks if an ear-level audio device is currently connected
     * Returns true only for headphones, earbuds, and headsets
     */
    fun isAudioDeviceConnected(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)

            devices.any { device ->
                when (device.type) {
                    // Bluetooth A2DP (headphones/earbuds)
                    AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> true
                    // Bluetooth SCO (headsets with mic)
                    AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> true
                    // Wired headphones
                    AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> true
                    // Wired headset (with mic)
                    AudioDeviceInfo.TYPE_WIRED_HEADSET -> true
                    // USB headset
                    AudioDeviceInfo.TYPE_USB_HEADSET -> true
                    // Exclude these:
                    // TYPE_BLUETOOTH_A2DP can sometimes be car/TV, but it's primarily headphones
                    // We exclude: TYPE_HDMI, TYPE_DOCK, TYPE_USB_DEVICE, TYPE_AUX_LINE, etc.
                    else -> false
                }.also { isMatch ->
                    if (isMatch) {
                        Log.d(TAG, "Audio device detected: type=${device.type}, name=${device.productName}")
                    }
                }
            }
        } else {
            // Fallback for older Android versions
            audioManager.isBluetoothA2dpOn ||
                    audioManager.isBluetoothScoOn ||
                    audioManager.isWiredHeadsetOn
        }
    }

    private fun checkAudioDeviceStatus() {
        if (isAudioDeviceConnected()) {
            val deviceName = getConnectedAudioDeviceName()
            Log.d(TAG, "Audio device status: Connected - $deviceName")
            startPlaybackMonitoring()
        } else {
            Log.d(TAG, "Audio device status: Disconnected")
            stopPlaybackMonitoring()
        }
    }

    private fun getConnectedAudioDeviceName(): String {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                val devices = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
                devices.forEach { device ->
                    when (device.type) {
                        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP,
                        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> {
                            return device.productName?.toString() ?: "Bluetooth Audio Device"
                        }
                        AudioDeviceInfo.TYPE_WIRED_HEADPHONES,
                        AudioDeviceInfo.TYPE_WIRED_HEADSET -> {
                            return "Wired Headset"
                        }
                        AudioDeviceInfo.TYPE_USB_HEADSET -> {
                            return "USB Headset"
                        }
                    }
                }
            }
        } catch (e: SecurityException) {
            Log.e(TAG, "SecurityException while getting device name", e)
        }
        return "Audio Device"
    }

    /**
     * Starts continuous monitoring of audio playback
     */
    private fun startPlaybackMonitoring() {
        // Stop any existing monitoring first
        stopPlaybackMonitoring()

        playbackCheckRunnable = object : Runnable {
            override fun run() {
                checkAudioPlaybackStatus()
                handler.postDelayed(this, PLAYBACK_CHECK_INTERVAL)
            }
        }

        handler.post(playbackCheckRunnable!!)
        Log.d(TAG, "Started playback monitoring")
    }

    /**
     * Stops playback monitoring
     */
    private fun stopPlaybackMonitoring() {
        playbackCheckRunnable?.let {
            handler.removeCallbacks(it)
            playbackCheckRunnable = null
        }
        if (isAudioPlaying) {
            isAudioPlaying = false
            listener?.onAudioPlaybackStopped()
        }
        Log.d(TAG, "Stopped playback monitoring")
    }

    /**
     * Checks if audio is currently playing through relevant streams
     * Monitors: MUSIC, VOICE_CALL, RING, NOTIFICATION, ALARM
     */
    private fun checkAudioPlaybackStatus() {
        // Only check if audio device is connected
        if (!isAudioDeviceConnected()) {
            if (isAudioPlaying) {
                isAudioPlaying = false
                listener?.onAudioPlaybackStopped()
            }
            return
        }

        val isMusicActive = audioManager.isMusicActive

        // Check mode for voice calls
        val isInCall = audioManager.mode == AudioManager.MODE_IN_CALL ||
                audioManager.mode == AudioManager.MODE_IN_COMMUNICATION

        // Determine which stream is playing
        val streamType = when {
            isMusicActive -> "MUSIC"
            isInCall -> "VOICE_CALL"
            else -> null
        }

        val currentlyPlaying = streamType != null

        // State changed from not playing to playing
        if (currentlyPlaying && !isAudioPlaying) {
            isAudioPlaying = true
            val deviceName = getConnectedAudioDeviceName()
            Log.d(TAG, "Audio playback started: $streamType on $deviceName")
            listener?.onAudioPlaybackStarted(deviceName, streamType!!)
        }
        // State changed from playing to not playing
        else if (!currentlyPlaying && isAudioPlaying) {
            isAudioPlaying = false
            Log.d(TAG, "Audio playback stopped")
            listener?.onAudioPlaybackStopped()
        }
    }
}