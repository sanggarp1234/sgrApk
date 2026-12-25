package com.sanggar.vpn

import android.content.ClipboardManager
import android.content.Context
import android.os.Bundle
import android.util.Base64
import android.view.View
import android.widget.EditText
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.widget.SwitchCompat
import org.json.JSONArray
import org.json.JSONObject

class V2raySettingsActivity : AppCompatActivity() {

    private var rawMode = false
    private lateinit var etAddress: EditText
    private lateinit var etPort: EditText
    private lateinit var etId: EditText
    private lateinit var swMux: SwitchCompat
    private lateinit var swTls: SwitchCompat
    private lateinit var swInsecure: SwitchCompat
    private lateinit var etHost: EditText
    private lateinit var etPath: EditText
    private lateinit var etSni: EditText
    private lateinit var etRaw: EditText

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_v2ray_settings)

        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)

        val btnBack = findViewById<TextView>(R.id.btnV2rayBack)
        val btnToggleRaw = findViewById<TextView>(R.id.btnV2rayToggleRaw)
        val btnPaste = findViewById<TextView>(R.id.btnV2rayPaste)
        val btnSave = findViewById<TextView>(R.id.btnV2raySave)

        val panelForm = findViewById<ScrollView>(R.id.panelV2rayForm)
        etRaw = findViewById(R.id.etV2rayRaw)

        etAddress = findViewById(R.id.etV2rayAddress)
        etPort = findViewById(R.id.etV2rayPort)
        etId = findViewById(R.id.etV2rayId)
        swMux = findViewById(R.id.swV2rayMux)
        swTls = findViewById(R.id.swV2rayTls)
        swInsecure = findViewById(R.id.swV2rayInsecure)
        etHost = findViewById(R.id.etV2rayHost)
        etPath = findViewById(R.id.etV2rayPath)
        etSni = findViewById(R.id.etV2raySni)

        // Muat data tersimpan
        etAddress.setText(prefs.getString("v2ray_addr", ""))
        etPort.setText(prefs.getString("v2ray_port", ""))
        etId.setText(prefs.getString("v2ray_id", ""))
        swMux.isChecked = prefs.getBoolean("v2ray_mux", false)
        swTls.isChecked = prefs.getBoolean("v2ray_tls", false)
        swInsecure.isChecked = prefs.getBoolean("v2ray_insecure", true)
        etHost.setText(prefs.getString("v2ray_host", ""))
        etPath.setText(prefs.getString("v2ray_path", ""))
        etSni.setText(prefs.getString("v2ray_sni", ""))
        etRaw.setText(prefs.getString("v2ray_raw", ""))

        btnBack.setOnClickListener { finish() }

        btnToggleRaw.setOnClickListener {
            rawMode = !rawMode
            if (rawMode) {
                etRaw.setText(buildVmessJson())
                panelForm.visibility = View.GONE
                etRaw.visibility = View.VISIBLE
            } else {
                panelForm.visibility = View.VISIBLE
                etRaw.visibility = View.GONE
            }
        }

        btnPaste.setOnClickListener {
            val cb = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            val text = cb.primaryClip?.getItemAt(0)?.coerceToText(this)?.toString()?.trim() ?: ""
            if (text.isEmpty()) {
                Toast.makeText(this, "Clipboard kosong", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }

            if (text.startsWith("vmess://", ignoreCase = true)) {
                if (parseVmessLink(text)) {
                    rawMode = false
                    panelForm.visibility = View.VISIBLE
                    etRaw.visibility = View.GONE
                    etRaw.setText(buildVmessJson())
                    Toast.makeText(this, "Akun VMess otomatis terisi!", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(this, "Format vmess:// tidak valid", Toast.LENGTH_SHORT).show()
                }
            } else {
                etRaw.setText(text)
                rawMode = true
                panelForm.visibility = View.GONE
                etRaw.visibility = View.VISIBLE
                Toast.makeText(this, "Config ditempel ke Raw JSON", Toast.LENGTH_SHORT).show()
            }
        }

        btnSave.setOnClickListener {
            val generatedJson = if (rawMode) etRaw.text.toString() else buildVmessJson()
            prefs.edit()
                .putString("v2ray_addr", etAddress.text.toString().trim())
                .putString("v2ray_port", etPort.text.toString().trim())
                .putString("v2ray_id", etId.text.toString().trim())
                .putBoolean("v2ray_mux", swMux.isChecked)
                .putBoolean("v2ray_tls", swTls.isChecked)
                .putBoolean("v2ray_insecure", swInsecure.isChecked)
                .putString("v2ray_host", etHost.text.toString().trim())
                .putString("v2ray_path", etPath.text.toString().trim())
                .putString("v2ray_sni", etSni.text.toString().trim())
                .putString("v2ray_raw", generatedJson)
                .apply()
            Toast.makeText(this, "V2ray Settings disimpan", Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private fun parseVmessLink(link: String): Boolean {
        return try {
            val b64 = link.removePrefix("vmess://").removePrefix("VMESS://").trim()
            val decoded = String(Base64.decode(b64, Base64.DEFAULT), Charsets.UTF_8)
            val json = JSONObject(decoded)

            val add = json.optString("add", "")
            val port = json.optString("port", "443")
            val id = json.optString("id", "")
            val host = json.optString("host", "")
            val path = json.optString("path", "/")
            val sni = json.optString("sni", host)
            val tls = json.optString("tls", "").equals("tls", ignoreCase = true)

            etAddress.setText(add)
            etPort.setText(port)
            etId.setText(id)
            swMux.isChecked = false
            swTls.isChecked = tls
            swInsecure.isChecked = true
            etHost.setText(host)
            etPath.setText(path)
            etSni.setText(sni.ifBlank { host })
            true
        } catch (_: Exception) {
            false
        }
    }

    private fun buildVmessJson(): String {
        val addr = etAddress.text.toString().trim()
        val port = etPort.text.toString().trim().toIntOrNull() ?: 443
        val id = etId.text.toString().trim()
        val host = etHost.text.toString().trim()
        val path = etPath.text.toString().trim().ifBlank { "/vmess" }
        val sni = etSni.text.toString().trim().ifBlank { host }
        val tlsEnabled = swTls.isChecked

        val user = JSONObject().apply {
            put("alterId", 0)
            put("id", id)
            put("level", 8)
            put("security", "auto")
        }
        val vnextItem = JSONObject().apply {
            put("address", addr)
            put("port", port)
            put("users", JSONArray().put(user))
        }
        val stream = JSONObject().apply {
            put("network", "ws")
            put("security", if (tlsEnabled) "tls" else "none")
            if (tlsEnabled) {
                put("tlsSettings", JSONObject().apply {
                    put("allowInsecure", swInsecure.isChecked)
                    put("serverName", sni)
                })
            }
            put("wsSettings", JSONObject().apply {
                put("headers", JSONObject().put("Host", host))
                put("path", path)
            })
        }
        val outbound = JSONObject().apply {
            put("mux", JSONObject().put("enabled", swMux.isChecked))
            put("protocol", "vmess")
            put("settings", JSONObject().put("vnext", JSONArray().put(vnextItem)))
            put("streamSettings", stream)
            put("tag", "VMESS")
        }
        val policy = JSONObject().put(
            "levels",
            JSONObject().put(
                "8",
                JSONObject().apply {
                    put("connIdle", 300)
                    put("downlinkOnly", 1)
                    put("handshake", 4)
                    put("uplinkOnly", 1)
                }
            )
        )
        return JSONObject().apply {
            put("inbounds", JSONArray())
            put("outbounds", JSONArray().put(outbound))
            put("policy", policy)
        }.toString(2)
    }
}
