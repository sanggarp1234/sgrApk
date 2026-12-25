package com.sanggar.vpn

import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity

class MainActivity : AppCompatActivity() {

    private var connected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val tabSsh = findViewById<TextView>(R.id.tabSsh)
        val tabLog = findViewById<TextView>(R.id.tabLog)
        val panelSsh = findViewById<LinearLayout>(R.id.panelSsh)
        val panelLog = findViewById<ScrollView>(R.id.panelLog)
        val etAccount = findViewById<EditText>(R.id.etAccount)
        val btnConnect = findViewById<TextView>(R.id.btnConnect)
        val tvLog = findViewById<TextView>(R.id.tvLogOutput)
        val fabAdd = findViewById<TextView>(R.id.fabAdd)

        val cbPayload = findViewById<CheckBox>(R.id.cbPayload)
        val cbSsl = findViewById<CheckBox>(R.id.cbSsl)
        val cbEnhanced = findViewById<CheckBox>(R.id.cbEnhanced)
        val cbSlowDns = findViewById<CheckBox>(R.id.cbSlowDns)
        val cbDns = findViewById<CheckBox>(R.id.cbDns)
        val cbV2ray = findViewById<CheckBox>(R.id.cbV2ray)

        fun showSshTab() {
            panelSsh.visibility = View.VISIBLE
            panelLog.visibility = View.GONE
            tabSsh.setBackgroundResource(R.drawable.bg_tab_active)
            tabLog.setBackgroundResource(R.drawable.bg_tab_inactive)
        }

        fun showLogTab() {
            panelSsh.visibility = View.GONE
            panelLog.visibility = View.VISIBLE
            tabSsh.setBackgroundResource(R.drawable.bg_tab_inactive)
            tabLog.setBackgroundResource(R.drawable.bg_tab_active)
        }

        tabSsh.setOnClickListener { showSshTab() }
        tabLog.setOnClickListener { showLogTab() }

        btnConnect.setOnClickListener {
            connected = !connected
            if (connected) {
                val acc = etAccount.text.toString().ifBlank { "default" }
                val modes = mutableListOf<String>()
                if (cbPayload.isChecked) modes.add("Payload")
                if (cbSsl.isChecked) modes.add("SSL")
                if (cbEnhanced.isChecked) modes.add("Enhanced")
                if (cbSlowDns.isChecked) modes.add("SlowDns")
                if (cbDns.isChecked) modes.add("DNS")
                if (cbV2ray.isChecked) modes.add("V2ray")
                val modeText = if (modes.isEmpty()) "SSH Direct" else modes.joinToString(" + ")

                btnConnect.text = "■  DISCONNECT"
                tvLog.append("\n[INFO] Connecting: $acc ($modeText)")
                showLogTab()
            } else {
                btnConnect.text = "⚡  CONNECT"
                tvLog.append("\n[INFO] Disconnected.")
            }
        }

        fabAdd.setOnClickListener {
            Toast.makeText(this, "Import/Buat config .sgr (segera)", Toast.LENGTH_SHORT).show()
        }
    }
}
