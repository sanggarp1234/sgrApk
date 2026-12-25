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
import android.os.Environment
import android.provider.Settings
import android.view.GestureDetector
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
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
import org.json.JSONObject
import java.io.File
import kotlin.math.abs

class MainActivity : AppCompatActivity() {

    private var connected = false
    private var fabMenuOpen = false
    private lateinit var tvLog: TextView
    private lateinit var btnConnect: TextView
    private lateinit var etAccount: EditText
    private lateinit var cbPayload: CheckBox
    private lateinit var cbEnhanced: CheckBox
    private lateinit var cbDns: CheckBox
    private lateinit var cbSsl: CheckBox
    private lateinit var cbSlowDns: CheckBox
    private lateinit var cbV2ray: CheckBox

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
            tvLog.append("\n[PERINGATAN] Izin VPN ditolak.")
        }
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra(SanggarVpnService.EXTRA_MSG) ?: return
            val state = intent.getBooleanExtra(SanggarVpnService.EXTRA_STATE, false)
            tvLog.append("\n$msg")
            connected = state
            btnConnect.text = if (connected) "■  PUTUSKAN" else "⚡  HUBUNGKAN"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        requestStoragePermissionIfNeeded()
        ensureSampleConfigFile()

        val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout)
        val navView = findViewById<NavigationView>(R.id.navView)
        val btnMenu = findViewById<TextView>(R.id.btnMenu)
        val btnMore = findViewById<TextView>(R.id.btnMore)
        val btnV2ray = findViewById<ImageView>(R.id.btnSettings)

        btnV2ray.setOnClickListener {
            startActivity(Intent(this, V2raySettingsActivity::class.java))
        }

        val tabSsh = findViewById<TextView>(R.id.tabSsh)
        val tabLog = findViewById<TextView>(R.id.tabLog)
        val panelSsh = findViewById<LinearLayout>(R.id.panelSsh)
        val panelLog = findViewById<ScrollView>(R.id.panelLog)
        val swipeContainer = findViewById<FrameLayout>(R.id.swipeContainer)

        etAccount = findViewById(R.id.etAccount)
        btnConnect = findViewById(R.id.btnConnect)
        tvLog = findViewById(R.id.tvLogOutput)

        val fabAdd = findViewById<TextView>(R.id.fabAdd)
        val fabMenuContainer = findViewById<LinearLayout>(R.id.fabMenuContainer)
        val btnSaveConfig = findViewById<TextView>(R.id.btnSaveConfig)
        val btnOpenConfig = findViewById<TextView>(R.id.btnOpenConfig)
        val btnCloudConfig = findViewById<TextView>(R.id.btnCloudConfig)

        cbPayload = findViewById(R.id.cbPayload)
        cbEnhanced = findViewById(R.id.cbEnhanced)
        cbDns = findViewById(R.id.cbDns)
        cbSsl = findViewById(R.id.cbSsl)
        cbSlowDns = findViewById(R.id.cbSlowDns)
        cbV2ray = findViewById(R.id.cbV2ray)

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

        val gestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
            override fun onFling(
                e1: MotionEvent?,
                e2: MotionEvent,
                velocityX: Float,
                velocityY: Float
            ): Boolean {
                if (e1 == null) return false
                val diffX = e2.x - e1.x
                val diffY = e2.y - e1.y
                if (abs(diffX) > abs(diffY) && abs(diffX) > 100 && abs(velocityX) > 100) {
                    if (diffX < 0) showLogTab() else showSshTab()
                    return true
                }
                return false
            }
        })
        swipeContainer.setOnTouchListener { _, event -> gestureDetector.onTouchEvent(event) }
        panelSsh.setOnTouchListener { _, event -> gestureDetector.onTouchEvent(event) }
        panelLog.setOnTouchListener { _, event -> gestureDetector.onTouchEvent(event); false }

        fun toggleFabMenu() {
            fabMenuOpen = !fabMenuOpen
            fabMenuContainer.visibility = if (fabMenuOpen) View.VISIBLE else View.GONE
            fabAdd.text = if (fabMenuOpen) "×" else "+"
        }

        btnMenu.setOnClickListener { drawerLayout.openDrawer(GravityCompat.START) }

        btnMore.setOnClickListener {
            MoreMenuHelper.showMainMenu(
                activity = this,
                onClearConfig = {
                    etAccount.setText("")
                    getSharedPreferences("sanggar_prefs", MODE_PRIVATE).edit().clear().apply()
                    tvLog.append("\n[KONFIG] Semua pengaturan direset.")
                },
                onAppendLog = { msg -> tvLog.append("\n$msg") }
            )
        }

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
            if (checkAndAskStorage()) showSaveConfig3dDialog()
        }

        btnOpenConfig.setOnClickListener {
            toggleFabMenu()
            if (checkAndAskStorage()) showOpenConfig3dDialog()
        }

        btnCloudConfig.setOnClickListener {
            toggleFabMenu()
            Toast.makeText(this, "Konfig Cloud (segera hadir)", Toast.LENGTH_SHORT).show()
        }

        val filter = IntentFilter(SanggarVpnService.ACTION_LOG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(logReceiver, filter)
        }
    }

    private fun checkAndAskStorage(): Boolean {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                Toast.makeText(this, "Aktifkan izin Akses Semua File untuk folder ConfigSanggar", Toast.LENGTH_LONG).show()
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION)
                    intent.data = Uri.parse("package:$packageName")
                    startActivity(intent)
                } catch (_: Exception) {
                    startActivity(Intent(Settings.ACTION_MANAGE_ALL_FILES_ACCESS_PERMISSION))
                }
                return false
            }
        }
        return true
    }

    private fun requestStoragePermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (!Environment.isExternalStorageManager()) {
                tvLogOrIgnore("[INFO] Izinkan akses file agar ConfigSanggar muncul di penyimpanan telepon.")
            }
        }
    }

    private fun tvLogOrIgnore(msg: String) {
        if (::tvLog.isInitialized) tvLog.append("\n$msg")
    }

    private fun getConfigDir(): File {
        val dir = File(Environment.getExternalStorageDirectory(), "ConfigSanggar")
        if (!dir.exists()) dir.mkdirs()
        return dir
    }

    private fun ensureSampleConfigFile() {
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) return
            val sample = File(getConfigDir(), "Tester.sg")
            if (!sample.exists()) {
                val json = JSONObject().apply {
                    put("account", "127.0.0.1:22@user:pass")
                    put("payload", "GET / HTTP/1.1[crlf]Host: [host_port][crlf][crlf]")
                    put("proxy", "")
                    put("sni", "cdn.example.com")
                    put("use_payload", true)
                    put("enhanced", true)
                    put("dns", true)
                    put("ssl", false)
                    put("slowdns", false)
                    put("v2ray", false)
                }
                sample.writeText(json.toString(2))
            }
        } catch (_: Exception) {}
    }

    private fun showOpenConfig3dDialog() {
        ensureSampleConfigFile()
        val dir = getConfigDir()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".sg") }
            ?.sortedBy { it.name }
            ?: emptyList()

        if (files.isEmpty()) {
            Toast.makeText(this, "Folder ConfigSanggar di penyimpanan telepon masih kosong", Toast.LENGTH_SHORT).show()
            return
        }

        val names = files.map { it.name }.toTypedArray()
        AlertDialog.Builder(this)
            .setTitle("Buka dari ConfigSanggar")
            .setItems(names) { _, which ->
                loadConfigFile(files[which])
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun loadConfigFile(file: File) {
        try {
            val json = JSONObject(file.readText())
            val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
            etAccount.setText(json.optString("account", ""))
            prefs.edit()
                .putString("payload_key", json.optString("payload", ""))
                .putString("proxy_key", json.optString("proxy", ""))
                .putString("sni_key", json.optString("sni", ""))
                .apply()

            cbPayload.isChecked = json.optBoolean("use_payload", true)
            cbEnhanced.isChecked = json.optBoolean("enhanced", true)
            cbDns.isChecked = json.optBoolean("dns", true)
            cbSsl.isChecked = json.optBoolean("ssl", false)
            cbSlowDns.isChecked = json.optBoolean("slowdns", false)
            cbV2ray.isChecked = json.optBoolean("v2ray", false)

            tvLog.append("\n[BUKA] /ConfigSanggar/${file.name} berhasil dimuat.")
            Toast.makeText(this, "Dimuat: ${file.name}", Toast.LENGTH_SHORT).show()
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membaca ${file.name}: ${e.message}", Toast.LENGTH_SHORT).show()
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
            tvLog.append("\n[KONFIG] Payload & Proksi diperbarui.")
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
            tvLog.append("\n[KONFIG] SNI diperbarui.")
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
            try {
                val rawName = etFilename.text.toString().trim().ifBlank { "Tester" }
                val fileName = if (rawName.endsWith(".sg")) rawName else "$rawName.sg"
                val outFile = File(getConfigDir(), fileName)

                val json = JSONObject().apply {
                    put("account", etAccount.text.toString().trim())
                    put("payload", prefs.getString("payload_key", ""))
                    put("proxy", prefs.getString("proxy_key", ""))
                    put("sni", prefs.getString("sni_key", ""))
                    put("use_payload", cbPayload.isChecked)
                    put("enhanced", cbEnhanced.isChecked)
                    put("dns", cbDns.isChecked)
                    put("ssl", cbSsl.isChecked)
                    put("slowdns", cbSlowDns.isChecked)
                    put("v2ray", cbV2ray.isChecked)
                }
                outFile.writeText(json.toString(2))
                tvLog.append("\n[SIMPAN] Tersimpan di /ConfigSanggar/$fileName")
                Toast.makeText(this, "Tersimpan di Penyimpanan Telepon/ConfigSanggar/$fileName", Toast.LENGTH_LONG).show()
                dialog.dismiss()
            } catch (e: Exception) {
                Toast.makeText(this, "Gagal menyimpan: ${e.message}", Toast.LENGTH_SHORT).show()
            }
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
            "Grup Telegram",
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
            .setTitle("SanggarVPN\nCONFIG SANGGAR INDONESIA • Grup Resmi")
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
