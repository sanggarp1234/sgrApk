package com.sanggar.vpn

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Color
import android.net.Uri
import android.net.VpnService
import android.os.Build
import android.os.Bundle
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.ImageButton
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.button.MaterialButton
import com.google.android.material.floatingactionbutton.FloatingActionButton
import com.google.android.material.navigation.NavigationView
import com.google.android.material.tabs.TabLayout
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ParsedAccount(
    val host: String,
    val port: Int,
    val username: String,
    val password: String
)

class MainActivity : AppCompatActivity() {

    private lateinit var drawerLayout: DrawerLayout
    private lateinit var navView: NavigationView
    private lateinit var tabLayout: TabLayout
    private lateinit var panelSsh: ScrollView
    private lateinit var panelLog: ScrollView
    private lateinit var tvLogOutput: TextView
    private lateinit var etAccount: EditText

    private lateinit var cbPayload: CheckBox
    private lateinit var cbSsl: CheckBox
    private lateinit var cbEnhanced: CheckBox
    private lateinit var cbSlowDns: CheckBox
    private lateinit var cbDns: CheckBox
    private lateinit var cbUdpCustom: CheckBox
    private lateinit var cbPsiphon: CheckBox
    private lateinit var cbV2ray: CheckBox

    private lateinit var btnConnect: MaterialButton
    private lateinit var btnMenu: ImageButton
    private lateinit var btnClearLog: ImageButton
    private lateinit var btnImportSgr: ImageButton
    private lateinit var btnTools: ImageButton
    private lateinit var fabConfig: FloatingActionButton

    private var isConnected = false
    private val logBuffer = StringBuilder()

    private val prefs by lazy {
        getSharedPreferences("sanggar_vpn_prefs", Context.MODE_PRIVATE)
    }

    private val logReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val msg = intent?.getStringExtra("msg").orEmpty()
            if (msg.isNotBlank()) {
                appendLog(msg)
            }
        }
    }

    private val vpnPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
            if (result.resultCode == Activity.RESULT_OK) {
                appendLog("[INFO] Izin VPN diberikan.")
                startSanggarVpn()
            } else {
                appendLog("[ERR] Izin VPN ditolak.")
                Toast.makeText(this, "Izin VPN diperlukan", Toast.LENGTH_SHORT).show()
            }
        }

    private val importSgrLauncher =
        registerForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri == null) return@registerForActivityResult
            runCatching {
                val content = contentResolver.openInputStream(uri)
                    ?.bufferedReader()
                    ?.use { it.readText() }
                    .orEmpty()
                applySgrContent(content)
            }.onFailure {
                appendLog("[ERR] Gagal import .sgr: ${it.message}")
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        initViews()
        loadSavedConfig()
        bindUi()
        setDisconnectedUi()
        appendLog("[READY] Sanggar VPN siap. Format: ip:port@user:pass")
    }

    override fun onStart() {
        super.onStart()
        val filter = IntentFilter("com.sanggar.vpn.LOG")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            registerReceiver(logReceiver, filter)
        }
    }

    override fun onStop() {
        runCatching { unregisterReceiver(logReceiver) }
        super.onStop()
    }

    private fun initViews() {
        drawerLayout = findViewById(R.id.drawerLayout)
        navView = findViewById(R.id.navView)
        tabLayout = findViewById(R.id.tabLayout)
        panelSsh = findViewById(R.id.panelSsh)
        panelLog = findViewById(R.id.panelLog)
        tvLogOutput = findViewById(R.id.tvLogOutput)
        etAccount = findViewById(R.id.etAccount)

        cbPayload = findViewById(R.id.cbPayload)
        cbSsl = findViewById(R.id.cbSsl)
        cbEnhanced = findViewById(R.id.cbEnhanced)
        cbSlowDns = findViewById(R.id.cbSlowDns)
        cbDns = findViewById(R.id.cbDns)
        cbUdpCustom = findViewById(R.id.cbUdpCustom)
        cbPsiphon = findViewById(R.id.cbPsiphon)
        cbV2ray = findViewById(R.id.cbV2ray)

        btnConnect = findViewById(R.id.btnConnect)
        btnMenu = findViewById(R.id.btnMenu)
        btnClearLog = findViewById(R.id.btnClearLog)
        btnImportSgr = findViewById(R.id.btnImportSgr)
        btnTools = findViewById(R.id.btnTools)
        fabConfig = findViewById(R.id.fabConfig)
    }

    private fun loadSavedConfig() {
        val savedAccount = prefs.getString("account_raw", "sg5vip.sanggarr.biz.id:443@user:pass")
        if (etAccount.text.isNullOrBlank()) {
            etAccount.setText(savedAccount)
        }
        cbPayload.isChecked = prefs.getBoolean("cb_payload", false)
        cbSsl.isChecked = prefs.getBoolean("cb_ssl", false)
        cbEnhanced.isChecked = prefs.getBoolean("cb_enhanced", false)
        cbDns.isChecked = prefs.getBoolean("cb_dns", false)
        cbSlowDns.isChecked = prefs.getBoolean("cb_slowdns", false)
        cbUdpCustom.isChecked = prefs.getBoolean("cb_udpc", false)
        cbPsiphon.isChecked = prefs.getBoolean("cb_psiphon", false)
        cbV2ray.isChecked = prefs.getBoolean("cb_v2ray", false)
    }

    private fun bindUi() {
        if (tabLayout.tabCount == 0) {
            tabLayout.addTab(tabLayout.newTab().setText("SSH"))
            tabLayout.addTab(tabLayout.newTab().setText("LOG"))
        }

        tabLayout.addOnTabSelectedListener(object : TabLayout.OnTabSelectedListener {
            override fun onTabSelected(tab: TabLayout.Tab) {
                val isLog = tab.position == 1
                panelSsh.visibility = if (isLog) View.GONE else View.VISIBLE
                panelLog.visibility = if (isLog) View.VISIBLE else View.GONE
            }

            override fun onTabUnselected(tab: TabLayout.Tab) {}
            override fun onTabReselected(tab: TabLayout.Tab) {}
        })

        DrawerMenuHandler.attach(
            activity = this,
            drawerLayout = drawerLayout,
            navView = navView,
            onConfigUpdated = {
                appendLog("[CFG] Pengaturan drawer tersimpan.")
            },
            onAppendLog = { msg -> appendLog(msg) }
        )

        btnMenu.setOnClickListener {
            drawerLayout.openDrawer(GravityCompat.START)
        }

        btnClearLog.setOnClickListener {
            logBuffer.clear()
            tvLogOutput.text = ""
            appendLog("[INFO] Log dibersihkan.")
        }

        btnImportSgr.setOnClickListener {
            importSgrLauncher.launch(arrayOf("*/*"))
        }

        btnTools.setOnClickListener {
            val options = arrayOf("Export .sgr", "Copy Account", "Copy Log")
            AlertDialog.Builder(this)
                .setTitle("Sanggar Tools")
                .setItems(options) { _, which ->
                    when (which) {
                        0 -> exportSgrToFile()
                        1 -> copyToClipboard("Akun", etAccount.text.toString().trim())
                        2 -> copyToClipboard("Log", logBuffer.toString())
                    }
                }
                .show()
        }

        cbPayload.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_payload", checked).apply()
            appendLog("Use Payload=${if (checked) "ON" else "OFF"}")
        }
        cbSsl.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_ssl", checked).apply()
            appendLog("SSL=${if (checked) "ON" else "OFF"}")
        }
        cbEnhanced.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_enhanced", checked).apply()
            appendLog("Enhanced=${if (checked) "ON" else "OFF"}")
        }
        cbDns.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_dns", checked).apply()
            appendLog("Enable DNS=${if (checked) "ON" else "OFF"}")
        }
        cbSlowDns.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_slowdns", checked).apply()
            if (checked) cbV2ray.isChecked = false
            appendLog("SlowDns=${if (checked) "ON" else "OFF"}")
        }
        cbUdpCustom.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_udpc", checked).apply()
            appendLog("UDP Custom=${if (checked) "ON" else "OFF"}")
        }
        cbPsiphon.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_psiphon", checked).apply()
            appendLog("Psiphon=${if (checked) "ON" else "OFF"}")
        }
        cbV2ray.setOnCheckedChangeListener { _, checked ->
            prefs.edit().putBoolean("cb_v2ray", checked).apply()
            if (checked) cbSlowDns.isChecked = false
            appendLog("V2ray=${if (checked) "ON" else "OFF"}")
        }

        btnConnect.setOnClickListener {
            if (!isConnected) startSanggarVpn() else stopSanggarVpn()
        }

        fabConfig.setOnClickListener {
            val draft = buildSgrDraft()
            AlertDialog.Builder(this)
                .setTitle("Config .sgr")
                .setMessage(draft)
                .setPositiveButton("Export File") { _, _ -> exportSgrToFile() }
                .setNeutralButton("Import File") { _, _ -> importSgrLauncher.launch(arrayOf("*/*")) }
                .setNegativeButton("Tutup", null)
                .show()
        }
    }

    private fun startSanggarVpn() {
        val raw = etAccount.text.toString().trim()
        val parsed = parseAccount(raw)
        if (parsed == null) {
            appendLog("[ERR] Format harus ip:port@user:pass")
            Toast.makeText(this, "Format harus ip:port@user:pass", Toast.LENGTH_SHORT).show()
            return
        }

        prefs.edit().putString("account_raw", raw).apply()

        val prepareIntent = VpnService.prepare(this)
        if (prepareIntent != null) {
            appendLog("[INFO] Meminta izin VpnService...")
            vpnPermissionLauncher.launch(prepareIntent)
            return
        }

        isConnected = true
        setConnectedUi()
        Toast.makeText(this, "Sanggar VPN ready to use", Toast.LENGTH_SHORT).show()

        val payloadText = prefs.getString("payload_template", "").orEmpty()
        val sniText = prefs.getString("sni_host", "").orEmpty()
        val proxyText = prefs.getString("proxy_host_port", "").orEmpty()
        val dnsText = prefs.getString("dns_primary", "1.1.1.1").orEmpty()

        appendLog("[CONNECT] ${parsed.host}:${parsed.port} user=${parsed.username}")

        val serviceIntent = Intent(this, SanggarVpnService::class.java).apply {
            action = "ACTION_START"
            putExtra("host", parsed.host)
            putExtra("port", parsed.port)
            putExtra("username", parsed.username)
            putExtra("password", parsed.password)
            putExtra("sni", sniText)
            putExtra("payloadText", payloadText)
            putExtra("proxy", proxyText)
            putExtra("dns", dnsText)
            putExtra("payload", cbPayload.isChecked)
            putExtra("ssl", cbSsl.isChecked)
            putExtra("enhanced", cbEnhanced.isChecked)
            putExtra("dnsEnabled", cbDns.isChecked)
            putExtra("slowdns", cbSlowDns.isChecked)
            putExtra("udpc", cbUdpCustom.isChecked)
            putExtra("psiphon", cbPsiphon.isChecked)
            putExtra("v2ray", cbV2ray.isChecked)
        }
        runCatching { startService(serviceIntent) }
            .onFailure { appendLog("[WARN] SanggarVpnService gagal jalan: ${it.message}") }
    }

    private fun stopSanggarVpn() {
        isConnected = false
        setDisconnectedUi()
        appendLog("[DISCONNECT] Tunnel dihentikan.")

        val serviceIntent = Intent(this, SanggarVpnService::class.java).apply {
            action = "ACTION_STOP"
        }
        runCatching { startService(serviceIntent) }
    }

    private fun setConnectedUi() {
        btnConnect.text = "DISCONNECT"
        btnConnect.setTextColor(Color.parseColor("#EF4444"))
        etAccount.isEnabled = false
    }

    private fun setDisconnectedUi() {
        btnConnect.text = "CONNECT"
        btnConnect.setTextColor(Color.parseColor("#22C55E"))
        etAccount.isEnabled = true
    }

    private fun exportSgrToFile() {
        val dir = getExternalFilesDir(null) ?: filesDir
        val outFile = File(dir, "sanggar_config.sgr")
        outFile.writeText(buildSgrDraft())
        appendLog("[EXPORT] Tersimpan: ${outFile.absolutePath}")
        Toast.makeText(this, "Exported: ${outFile.name}", Toast.LENGTH_SHORT).show()
    }

    private fun applySgrContent(raw: String) {
        val accMatch = Regex("\"account\"\\s*:\\s*\"([^\"]*)\"").find(raw)
        if (accMatch != null) {
            val acc = accMatch.groupValues[1]
            etAccount.setText(acc)
            prefs.edit().putString("account_raw", acc).apply()
        }
        val sniMatch = Regex("\"sni\"\\s*:\\s*\"([^\"]*)\"").find(raw)
        if (sniMatch != null) prefs.edit().putString("sni_host", sniMatch.groupValues[1]).apply()
        val payloadMatch = Regex("\"payload_text\"\\s*:\\s*\"([^\"]*)\"").find(raw)
        if (payloadMatch != null) {
            val decoded = payloadMatch.groupValues[1].replace("\\n", "\n")
            prefs.edit().putString("payload_template", decoded).apply()
        }
        cbPayload.isChecked = raw.contains("\"payload\": true")
        cbSsl.isChecked = raw.contains("\"ssl\": true")
        cbEnhanced.isChecked = raw.contains("\"enhanced\": true")
        cbDns.isChecked = raw.contains("\"dns\": true")
        cbSlowDns.isChecked = raw.contains("\"slowdns\": true")
        cbUdpCustom.isChecked = raw.contains("\"udpc\": true")
        cbPsiphon.isChecked = raw.contains("\"psiphon\": true")
        cbV2ray.isChecked = raw.contains("\"v2ray\": true")
        appendLog("[IMPORT] Config .sgr dimuat.")
    }

    private fun parseAccount(raw: String): ParsedAccount? {
        val atIndex = raw.lastIndexOf('@')
        if (atIndex <= 0 || atIndex >= raw.length - 1) return null
        val hostPort = raw.substring(0, atIndex)
        val userPass = raw.substring(atIndex + 1)
        val colonHost = hostPort.lastIndexOf(':')
        val colonAuth = userPass.indexOf(':')
        if (colonHost <= 0 || colonAuth <= 0) return null
        val host = hostPort.substring(0, colonHost).trim()
        val port = hostPort.substring(colonHost + 1).trim().toIntOrNull() ?: return null
        if (port !in 1..65535) return null
        val username = userPass.substring(0, colonAuth).trim()
        val password = userPass.substring(colonAuth + 1)
        if (host.isEmpty() || username.isEmpty() || password.isEmpty()) return null
        return ParsedAccount(host, port, username, password)
    }

    private fun buildSgrDraft(): String {
        val account = etAccount.text.toString().trim().replace("\"", "\\\"")
        val sni = prefs.getString("sni_host", "").orEmpty().replace("\"", "\\\"")
        val payload = prefs.getString("payload_template", "").orEmpty()
            .replace("\"", "\\\"")
            .replace("\n", "\\n")
        return """
            {
              "app": "com.sanggar.vpn",
              "account": "$account",
              "sni": "$sni",
              "payload_text": "$payload",
              "payload": ${cbPayload.isChecked},
              "ssl": ${cbSsl.isChecked},
              "enhanced": ${cbEnhanced.isChecked},
              "dns": ${cbDns.isChecked},
              "slowdns": ${cbSlowDns.isChecked},
              "udpc": ${cbUdpCustom.isChecked},
              "psiphon": ${cbPsiphon.isChecked},
              "v2ray": ${cbV2ray.isChecked}
            }
        """.trimIndent()
    }

    private fun appendLog(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        logBuffer.append("[$time] $message\n")
        tvLogOutput.text = logBuffer.toString()
        panelLog.post { panelLog.fullScroll(View.FOCUS_DOWN) }
    }

    private fun copyToClipboard(label: String, text: String) {
        if (text.isBlank()) {
            Toast.makeText(this, "Tidak ada teks untuk disalin", Toast.LENGTH_SHORT).show()
            return
        }
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        clipboard.setPrimaryClip(ClipData.newPlainText(label, text))
        Toast.makeText(this, "$label disalin", Toast.LENGTH_SHORT).show()
    }
}
