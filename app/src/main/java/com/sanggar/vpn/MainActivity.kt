package com.sanggar.vpn

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
cd /tmp/sgrApk-build && cat << 'EOF' > app/src/main/java/com/sanggar/vpn/MainActivity.kt
package com.sanggar.vpn

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.LayoutInflater
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView

class MainActivity : AppCompatActivity() {

    private var connected = false
    private var fabMenuOpen = false
    private lateinit var tvLog: TextView
    private lateinit var btnConnect: TextView
    private lateinit var etAccount: EditText

    private var pendingHost = ""
    private var pendingPort = 22
    private var pendingUser = ""
    private var pendingPass = ""

    private val vpnPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            startVpnService()
        } else {
            tvLog.append("\n[WARN] Izin VPN ditolak.")
        }
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra(SanggarVpnService.EXTRA_MSG) ?: return
            val state = intent.getBooleanExtra(SanggarVpnService.EXTRA_STATE, false)
            tvLog.append("\n$msg")
            connected = state
            btnConnect.text = if (connected) "■  DISCONNECT" else "⚡  CONNECT"
        }
    }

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
        etAccount = findViewById(R.id.etAccount)
        btnConnect = findViewById(R.id.btnConnect)
        tvLog = findViewById(R.id.tvLogOutput)

        val fabAdd = findViewById<TextView>(R.id.fabAdd)
        val fabMenuContainer = findViewById<LinearLayout>(R.id.fabMenuContainer)
        val btnSaveConfig = findViewById<TextView>(R.id.btnSaveConfig)
        val btnOpenConfig = findViewById<TextView>(R.id.btnOpenConfig)
        val btnCloudConfig = findViewById<TextView>(R.id.btnCloudConfig)

        val cbPayload = findViewById<CheckBox>(R.id.cbPayload)
        val cbEnhanced = findViewById<CheckBox>(R.id.cbEnhanced)
        val cbDns = findViewById<CheckBox>(R.id.cbDns)

        cbPayload.isChecked = true
        cbEnhanced.isChecked = true
        cbDns.isChecked = true

        cbPayload.setOnCheckedChangeListener { _, isChecked ->
            if (isChecked) showPayload3dDialog()
        }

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

        fun toggleFabMenu() {
            fabMenuOpen = !fabMenuOpen
            fabMenuContainer.visibility = if (fabMenuOpen) View.VISIBLE else View.GONE
            fabAdd.text = if (fabMenuOpen) "×" else "+"
        }

        btnMenu.setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }

        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            when (item.itemId) {
                R.id.nav_payload -> showPayload3dDialog()
                R.id.nav_sni -> showSni3dDialog()
                R.id.nav_battery -> openBatterySaver()
                R.id.nav_about -> showAboutDialog()
            }
            true
        }

        tabSsh.setOnClickListener { showSshTab() }
        tabLog.setOnClickListener { showLogTab() }

        btnConnect.setOnClickListener {
            if (!connected) {
                val raw = etAccount.text.toString().trim()
                val parsed = parseAccount(raw)
                if (parsed == null) {
                    Toast.makeText(this, "Format harus ip:port@user:pass", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                pendingHost = parsed.first
                pendingPort = parsed.second
                pendingUser = parsed.third
                pendingPass = parsed.fourth

                showLogTab()
                val vpnIntent = VpnService.prepare(this)
                if (vpnIntent != null) {
                    vpnPermissionLauncher.launch(vpnIntent)
                } else {
                    startVpnService()
                }
            } else {
                val stopIntent = Intent(this, SanggarVpnService::class.java).apply {
                    action = SanggarVpnService.ACTION_DISCONNECT
                }
                startService(stopIntent)
            }
        }

        fabAdd.setOnClickListener { toggleFabMenu() }

        btnSaveConfig.setOnClickListener {
            toggleFabMenu()
            showSaveConfig3dDialog()
        }

        btnOpenConfig.setOnClickListener {
            toggleFabMenu()
            Toast.makeText(this, "Open Config .sgr (segera)", Toast.LENGTH_SHORT).show()
        }

        btnCloudConfig.setOnClickListener {
            toggleFabMenu()
            Toast.makeText(this, "Cloud Config (segera)", Toast.LENGTH_SHORT).show()
        }

        val filter = IntentFilter(SanggarVpnService.ACTION_LOG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(logReceiver, filter)
        }
    }

    private fun startVpnService() {
        val intent = Intent(this, SanggarVpnService::class.java).apply {
            action = SanggarVpnService.ACTION_CONNECT
            putExtra("host", pendingHost)
            putExtra("port", pendingPort)
            putExtra("user", pendingUser)
            putExtra("pass", pendingPass)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    private data class Quad<A, B, C, D>(val first: A, val second: B, val third: C, val fourth: D)

    private fun parseAccount(raw: String): Quad<String, Int, String, String>? {
        val parts = raw.split("@")
        if (parts.size != 2) return null
        val hostPort = parts[0].split(":")
        val userPass = parts[1].split(":")
        if (hostPort.size != 2 || userPass.size != 2) return null
        val port = hostPort[1].toIntOrNull() ?: return null
        return Quad(hostPort[0], port, userPass[0], userPass[1])
    }

    private fun showPayload3dDialog() {
        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_payload_3d, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val btnClose = view.findViewById<TextView>(R.id.btnCloseDialog)
        val etPayload = view.findViewById<EditText>(R.id.etPayloadInput)
        val etProxy = view.findViewById<EditText>(R.id.etRemoteProxy)
        val btnApply = view.findViewById<TextView>(R.id.btnApplyDialog)

        tvTitle.text = "Payload"
        etPayload.setText(prefs.getString("payload_key", ""))
        etProxy.setText(prefs.getString("proxy_key", ""))

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnClose.setOnClickListener { dialog.dismiss() }
        btnApply.setOnClickListener {
            prefs.edit()
                .putString("payload_key", etPayload.text.toString())
                .putString("proxy_key", etProxy.text.toString())
                .apply()
            tvLog.append("\n[CONFIG] Payload & Remote Proxy diperbarui.")
            Toast.makeText(this, "Payload diterapkan", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun showSni3dDialog() {
        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_payload_3d, null)
        val tvTitle = view.findViewById<TextView>(R.id.tvDialogTitle)
        val btnClose = view.findViewById<TextView>(R.id.btnCloseDialog)
        val etSni = view.findViewById<EditText>(R.id.etPayloadInput)
        val etProxy = view.findViewById<EditText>(R.id.etRemoteProxy)
        val btnApply = view.findViewById<TextView>(R.id.btnApplyDialog)

        tvTitle.text = "SNI / Bug Host"
        etSni.hint = "contoh: cdn.example.com"
        etSni.minLines = 1
        etSni.setText(prefs.getString("sni_key", ""))
        etProxy.visibility = View.GONE

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnClose.setOnClickListener { dialog.dismiss() }
        btnApply.setOnClickListener {
            prefs.edit().putString("sni_key", etSni.text.toString()).apply()
            tvLog.append("\n[CONFIG] SNI diperbarui.")
            Toast.makeText(this, "SNI diterapkan", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun showSaveConfig3dDialog() {
        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
        val view = LayoutInflater.from(this).inflate(R.layout.dialog_save_config_3d, null)
        val btnClose = view.findViewById<TextView>(R.id.btnCloseSave)
        val etFilename = view.findViewById<EditText>(R.id.etFilename)
        val btnSave = view.findViewById<TextView>(R.id.btnDoSaveConfig)

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))

        btnClose.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            val name = etFilename.text.toString().trim().ifBlank { "sanggar_config" }
            prefs.edit().putString("last_saved_filename", name).apply()
            tvLog.append("\n[CONFIG] Disimpan sebagai $name.sgr")
            Toast.makeText(this, "Config $name.sgr disimpan", Toast.LENGTH_SHORT).show()
            dialog.dismiss()
        }
        dialog.show()
    }

    private fun openBatterySaver() {
        try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
                Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            } else {
                Intent(Settings.ACTION_SETTINGS)
            }
            startActivity(intent)
        } catch (_: Exception) {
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

    override fun onDestroy() {
        try { unregisterReceiver(logReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }
}
