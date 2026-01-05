package com.shlok.soundaware

import android.content.Context
import android.content.SharedPreferences
import android.media.AudioManager
import android.util.Log
import java.util.*

class UsageTracker(private val context: Context) {

    private val prefs: SharedPreferences =
        context.getSharedPreferences("soundaware_prefs", Context.MODE_PRIVATE)

    private val audioManager: AudioManager =
        context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    companion object {
        const val SAFE_REFERENCE_VOLUME = 0.5  // 50% is the "safe" baseline
        private const val TAG = "UsageTracker"
    }

    // Get user preference
    private fun getUserPreference(): ListeningPreference {
        val prefName = prefs.getString("user_preference", ListeningPreference.BALANCED.name)
        return ListeningPreference.valueOf(prefName ?: ListeningPreference.BALANCED.name)
    }

    // Get accumulated risk for today
    fun getAccumulatedRisk(): Double {
        val today = getTodayDateKey()
        val lastDate = prefs.getString("last_tracking_date", "")

        return if (lastDate == today) {
            prefs.getFloat("accumulated_risk", 0f).toDouble()
        } else {
            // New day, reset
            resetDailyTracking()
            0.0
        }
    }

    // Save accumulated risk
    private fun saveAccumulatedRisk(risk: Double) {
        prefs.edit().apply {
            putFloat("accumulated_risk", risk.toFloat())
            putString("last_tracking_date", getTodayDateKey())
            apply()
        }
    }

    // Get last notified threshold
    fun getLastNotifiedThreshold(): Int {
        val today = getTodayDateKey()
        val lastDate = prefs.getString("last_tracking_date", "")

        return if (lastDate == today) {
            prefs.getInt("last_notified_threshold", 0)
        } else {
            0
        }
    }

    // Save last notified threshold
    fun saveLastNotifiedThreshold(threshold: Int) {
        prefs.edit().putInt("last_notified_threshold", threshold).apply()
    }

    // Calculate risk for a time period
    fun calculateRiskForPeriod(durationMinutes: Double): Double {
        val currentVolume = getCurrentVolumePercentage()
        val preference = getUserPreference()

        // Step 1: Normalize volume (0.0 to 1.0)
        val normalizedVolume = currentVolume / 100.0

        // Step 2: Relative loudness compared to safe reference (0.5)
        val relativeLoudness = normalizedVolume / SAFE_REFERENCE_VOLUME

        // Step 3: Apply power curve (exponential damage)
        val volumeRisk = relativeLoudness * relativeLoudness  // squared

        // Step 4: Apply user preference multiplier
        val adjustedRiskPerMinute = volumeRisk * preference.riskMultiplier

        // Step 5: Multiply by time duration
        val totalRisk = adjustedRiskPerMinute * durationMinutes

        Log.d(TAG, "📊 Risk Calculation:")
        Log.d(TAG, "  Volume: ${currentVolume.toInt()}%")
        Log.d(TAG, "  Duration: $durationMinutes min")
        Log.d(TAG, "  Normalized: $normalizedVolume")
        Log.d(TAG, "  Relative Loudness: $relativeLoudness")
        Log.d(TAG, "  Volume Risk: $volumeRisk")
        Log.d(TAG, "  Risk/min (with multiplier): $adjustedRiskPerMinute")
        Log.d(TAG, "  Total Risk: $totalRisk")

        return totalRisk
    }

    // Add risk and return new percentage
    fun addRiskAndGetPercentage(riskToAdd: Double): Double {
        val currentRisk = getAccumulatedRisk()
        val newRisk = currentRisk + riskToAdd
        saveAccumulatedRisk(newRisk)

        val preference = getUserPreference()
        val percentage = (newRisk / preference.dailyRiskBudget) * 100.0

        Log.d(TAG, "💾 Updated Risk: $newRisk / ${preference.dailyRiskBudget} = ${percentage.toInt()}%")

        return percentage
    }

    // Get current usage percentage
    fun getCurrentUsagePercentage(): Double {
        val currentRisk = getAccumulatedRisk()
        val preference = getUserPreference()
        return (currentRisk / preference.dailyRiskBudget) * 100.0
    }

    // Get current volume percentage
    private fun getCurrentVolumePercentage(): Double {
        val currentVolume = audioManager.getStreamVolume(AudioManager.STREAM_MUSIC)
        val maxVolume = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
        return (currentVolume.toDouble() / maxVolume) * 100.0
    }

    // Reset daily tracking
    private fun resetDailyTracking() {
        prefs.edit().apply {
            putFloat("accumulated_risk", 0f)
            putInt("last_notified_threshold", 0)
            putString("last_tracking_date", getTodayDateKey())
            apply()
        }
        Log.d(TAG, "🔄 Daily tracking reset")
    }

    // Get today's date as key (YYYY-MM-DD)
    private fun getTodayDateKey(): String {
        val calendar = Calendar.getInstance()
        return "${calendar.get(Calendar.YEAR)}-${calendar.get(Calendar.MONTH) + 1}-${calendar.get(Calendar.DAY_OF_MONTH)}"
    }

    // Get stats for display
    fun getUsageStats(): UsageStats {
        val preference = getUserPreference()
        val accumulatedRisk = getAccumulatedRisk()
        val percentage = getCurrentUsagePercentage()

        return UsageStats(
            accumulatedRisk = accumulatedRisk,
            dailyBudget = preference.dailyRiskBudget,
            percentage = percentage,
            preference = preference
        )
    }
}

data class UsageStats(
    val accumulatedRisk: Double,
    val dailyBudget: Double,
    val percentage: Double,
    val preference: ListeningPreference
)