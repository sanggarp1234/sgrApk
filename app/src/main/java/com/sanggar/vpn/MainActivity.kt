package com.sanggar.vpn

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView

class MainActivity : AppCompatActivity() {

    private var connected = false
    private lateinit var tvLog: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout)
        val navView = findViewById<NavigationView>(R.id.navView)
        val btnMenu = findViewById<TextView>(R.id.btnMenu)

        val tabSsh = findViewById<TextView>(R.id.tabSsh)
        val tabLog = findViewById<TextView>(R.id.tabLog)
        val panelSsh = findViewById<LinearLayout>(R.id.panelSsh)
        val panelLog = findViewById<ScrollView>(R.id.panelLog)
        val etAccount = findViewById<EditText>(R.id.etAccount)
        val btnConnect = findViewById<TextView>(R.id.btnConnect)
        tvLog = findViewById(R.id.tvLogOutput)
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

        btnMenu.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            when (item.itemId) {
                R.id.nav_payload -> showInputDialog("Payload", "payload_key", "GET / HTTP/1.1[crlf]Host: [host_port][crlf][crlf]", true)
                R.id.nav_sni -> showInputDialog("SNI / Bug Host", "sni_key", "contoh: cdn.example.com", false)
                R.id.nav_battery -> openBatterySaver()
                R.id.nav_about -> showAboutDialog()
            }
            true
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

    private fun showInputDialog(title: String, prefKey: String, hint: String, multiline: Boolean) {
        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
        val input = EditText(this).apply {
            setHint(hint)
            setText(prefs.getString(prefKey, ""))
            if (multiline) minLines = 3
        }
        AlertDialog.Builder(this)
            .setTitle(title)
            .setView(input)
            .setPositiveButton("Simpan") { _, _ ->
                prefs.edit().putString(prefKey, input.text.toString()).apply()
                tvLog.append("\n[CONFIG] $title diperbarui.")
                Toast.makeText(this, "$title tersimpan", Toast.LENGTH_SHORT).show()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun openBatterySaver() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            } else {
                Intent(Settings.ACTION_SETTINGS)
            }
            startActivity(intent)
        } catch (e: Exception) {
            Toast.makeText(this, "Tidak dapat membuka pengaturan baterai", Toast.LENGTH_SHORT).show()
        }
    }

    private fun showAboutDialog() {
        val links = arrayOf(
            "Website (config.sanggarz.web.id)",
            "Saluran Telegram",
            "Group Telegram",
            "Saluran WhatsApp",
            "Kontak Kami (WhatsApp)"
        )
        val urls = arrayOf(
            "https://config.sanggarz.web.id/",
            "https://t.me/configsanggar2016",
            "https://t.me/configsanggar",
            "https://whatsapp.com/channel/0029VaxefPcChq6R42ukO725",
            "https://wa.me/+6283100661823"
        )
        AlertDialog.Builder(this)
            .setTitle("Sanggar Premium\nCONFIG SANGGAR INDONESIA • Official group")
            .setItems(links) { _, which ->
                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(urls[which])))
            }
            .setNegativeButton("Tutup", null)
            .show()
    }
}
