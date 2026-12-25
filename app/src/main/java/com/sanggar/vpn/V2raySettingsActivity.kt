package com.sanggar.vpn

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat

class V2raySettingsActivity : AppCompatActivity() {

    private var rawMode = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_v2ray_settings)

        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)

        val btnBack = findViewById<TextView>(R.id.btnV2rayBack)
        val btnToggleRaw = findViewById<TextView>(R.id.btnV2rayToggleRaw)
        val btnPaste = findViewById<TextView>(R.id.btnV2rayPaste)
        val btnSave = findViewById<TextView>(R.id.btnV2raySave)

        val panelForm = findViewById<ScrollView>(R.id.panelV2rayForm)
        val etRaw = findViewById<EditText>(R.id.etV2rayRaw)

        val etAddress = findViewById<EditText>(R.id.etV2rayAddress)
        val etPort = findViewById<EditText>(R.id.etV2rayPort)
        val etId = findViewById<EditText>(R.id.etV2rayId)
        val swMux = findViewById<SwitchCompat>(R.id.swV2rayMux)
        val swTls = findViewById<SwitchCompat>(R.id.swV2rayTls)

        // Load nilai tersimpan
        etAddress.setText(prefs.getString("v2ray_addr", ""))
        etPort.setText(prefs.getString("v2ray_port", ""))
        etId.setText(prefs.getString("v2ray_id", ""))
        swMux.isChecked = prefs.getBoolean("v2ray_mux", false)
        swTls.isChecked = prefs.getBoolean("v2ray_tls", false)
        etRaw.setText(prefs.getString("v2ray_raw", ""))

        btnBack.setOnClickListener { finish() }

        btnToggleRaw.setOnClickListener {
            rawMode = !rawMode
            if (rawMode) {
                panelForm.visibility = View.GONE
                etRaw.visibility = View.VISIBLE
            } else {
                panelForm.visibility = View.VISIBLE
                etRaw.visibility = View.GONE
            }
        }

        btnPaste.setOnClickListener {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cb.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString() ?: ""
            if (text.isNotBlank()) {
                etRaw.setText(text)
                if (!rawMode) {
                    rawMode = true
                    panelForm.visibility = View.GONE
                    etRaw.visibility = View.VISIBLE
                }
                Toast.makeText(this, "Config V2Ray ditempel", Toast.LENGTH_SHORT).show()
            } else {
                Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show()
            }
        }

        btnSave.setOnClickListener {
            prefs.edit()
                .putString("v2ray_addr", etAddress.text.toString().trim())
                .putString("v2ray_port", etPort.text.toString().trim())
                .putString("v2ray_id", etId.text.toString().trim())
                .putBoolean("v2ray_mux", swMux.isChecked)
                .putBoolean("v2ray_tls", swTls.isChecked)
                .putString("v2ray_raw", etRaw.text.toString())
                .apply()
            Toast.makeText(this, "V2ray Settings disimpan", Toast.LENGTH_SHORT).show()
            finish()
        }
    }
}
