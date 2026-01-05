package com.shlok.soundaware

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.Button
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class PreferenceSetupActivity : AppCompatActivity() {

    private lateinit var radioGroup: RadioGroup
    private lateinit var btnSave: Button

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        // Check if preference already set
        val prefs = getSharedPreferences("soundaware_prefs", Context.MODE_PRIVATE)
        if (prefs.contains("user_preference")) {
            // Already set, go to main activity
            startMainActivity()
            return
        }

        setContentView(R.layout.activity_preference_setup)

        radioGroup = findViewById(R.id.radioGroupPreference)
        btnSave = findViewById(R.id.btnSavePreference)

        btnSave.setOnClickListener {
            val selectedId = radioGroup.checkedRadioButtonId

            if (selectedId == -1) {
                Toast.makeText(this, "Please select a preference", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            val preference = when (selectedId) {
                R.id.radioRelaxed -> ListeningPreference.RELAXED
                R.id.radioBalanced -> ListeningPreference.BALANCED
                R.id.radioHighVolume -> ListeningPreference.HIGH_VOLUME
                else -> ListeningPreference.BALANCED
            }

            savePreference(preference)
            startMainActivity()
        }
    }

    private fun savePreference(preference: ListeningPreference) {
        val prefs = getSharedPreferences("soundaware_prefs", Context.MODE_PRIVATE)
        prefs.edit().apply {
            putString("user_preference", preference.name)
            apply()
        }
        Toast.makeText(this, "Preference saved!", Toast.LENGTH_SHORT).show()
    }

    private fun startMainActivity() {
        val intent = Intent(this, MainActivity::class.java)
        startActivity(intent)
        finish()
    }
}

enum class ListeningPreference(
    val dailyRiskBudget: Double,
    val riskMultiplier: Double
) {
    RELAXED(330.0, 0.85),      // ~300-360 min range, using 330 as middle
    BALANCED(210.0, 1.00),     // ~180-240 min range, using 210 as middle
    HIGH_VOLUME(90.0, 1.15)    // ~60-120 min range, using 90 as middle
}