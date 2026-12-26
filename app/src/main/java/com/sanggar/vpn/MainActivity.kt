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
import android.text.SpannableString
import android.text.Spanned
import android.text.style.ForegroundColorSpan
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
    private var isUpdatingChecks = false
    private var isTunnelActive = false
    private var isConfigLocked = false

    private lateinit var tvLog: TextView
    private lateinit var btnConnect: TextView
    private lateinit var etAccount: EditText
    private lateinit var tvNoteTitle: TextView
    private lateinit var tvNote: TextView
    private lateinit var cbPayload: CheckBox
    private lateinit var cbEnhanced: CheckBox
    private lateinit var cbDns: CheckBox
    private lateinit var cbSsl: CheckBox
    private lateinit var cbSlowDns: CheckBox
    private lateinit var cbV2ray: CheckBox
    private lateinit var fabAdd: TextView
    private lateinit var fabMenuContainer: LinearLayout

    private var swipeGestureDetector: GestureDetector? = null
    private var touchStartX = 0f
    private var touchStartY = 0f
    private var onShowSshTab: (() -> Unit)? = null
    private var onShowLogTab: (() -> Unit)? = null
    private var pendingHost = ""
    private var pendingPort = 22
    private var pendingUser = ""
    private var pendingPass = ""

    private val openFileLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            val uri = result.data?.data ?: return@registerForActivityResult
            loadConfigFromUri(uri)
        }
    }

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
            val line = "\n$msg"
            if (line.contains("ready to use", ignoreCase = true)) {
                val sp = SpannableString(line)
                sp.setSpan(ForegroundColorSpan(Color.parseColor("#FFD600")), 0, line.length, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE)
                tvLog.append(sp)
            } else {
                tvLog.append(line)
            }
            connected = state
            btnConnect.text = if (connected) "■  PUTUSKAN" else "⚡  HUBUNGKAN"
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        ensureSampleConfigFile()

        val drawerLayout = findViewById<DrawerLayout>(R.id.drawerLayout)
        val navView = findViewById<NavigationView>(R.id.navView)
        val btnMenu = findViewById<TextView>(R.id.btnMenu)
        val btnMore = findViewById<TextView>(R.id.btnMore)
        val btnV2ray = findViewById<ImageView>(R.id.btnSettings)

        btnV2ray.setOnClickListener {
            if (isConfigLocked) {
                showLocked3dDialog()
            } else {
                startActivity(Intent(this, V2raySettingsActivity::class.java))
            }
        }

        val tabSsh = findViewById<TextView>(R.id.tabSsh)
        val tabLog = findViewById<TextView>(R.id.tabLog)
        val panelSsh = findViewById<LinearLayout>(R.id.panelSsh)
        val panelLog = findViewById<android.view.View>(R.id.panelLog)
        val swipeContainer = findViewById<FrameLayout>(R.id.swipeContainer)

        etAccount = findViewById(R.id.etAccount)
        btnConnect = findViewById(R.id.btnConnect)
        tvLog = findViewById(R.id.tvLogOutput)
        findViewById<android.widget.ImageButton>(R.id.btnClearLog)?.setOnClickListener {
            tvLog.text = "[SIAP] Log dibersihkan.\n"
        }
        tvNoteTitle = findViewById(R.id.tvConfigNoteTitle)
        tvNote = findViewById(R.id.tvConfigNote)

        fabAdd = findViewById(R.id.fabAdd)
        fabMenuContainer = findViewById(R.id.fabMenuContainer)
        val btnSaveConfig = findViewById<TextView>(R.id.btnSaveConfig)
        val btnOpenConfig = findViewById<TextView>(R.id.btnOpenConfig)
        val btnCloudConfig = findViewById<TextView>(R.id.btnCloudConfig)

        cbPayload = findViewById(R.id.cbPayload)
        cbEnhanced = findViewById(R.id.cbEnhanced)
        cbDns = findViewById(R.id.cbDns)
        cbSsl = findViewById(R.id.cbSsl)
        cbSlowDns = findViewById(R.id.cbSlowDns)

        cbSlowDns.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked) {
                buttonView.isChecked = false
                Toast.makeText(this, "Mohon maaf cuy fitur slowds belum tersedia...", Toast.LENGTH_SHORT).show()
            }
        }
        cbV2ray = findViewById(R.id.cbV2ray)

        cbPayload.isChecked = true
        cbEnhanced.isChecked = true
        cbDns.isChecked = true

        // Aturan ceklis otomatis V2Ray (seperti HTTP Custom)
        cbV2ray.setOnCheckedChangeListener { cb, isChecked ->
            if (isTunnelActive && !isUpdatingChecks) { isUpdatingChecks = true; cb.isChecked = !isChecked; isUpdatingChecks = false; return@setOnCheckedChangeListener }
            if (isUpdatingChecks) return@setOnCheckedChangeListener
            if (isChecked) {
                isUpdatingChecks = true
                cbPayload.isChecked = false
                cbEnhanced.isChecked = false
                cbSsl.isChecked = false
                cbSlowDns.isChecked = false
                isUpdatingChecks = false
            }
        }

        val disableV2rayListener = { cb: CheckBox, checked: Boolean ->
            if (!isUpdatingChecks && checked && cbV2ray.isChecked) {
                isUpdatingChecks = true
                cbV2ray.isChecked = false
                isUpdatingChecks = false
            }
            if (!isUpdatingChecks && cb == cbPayload && checked) {
                if (isConfigLocked) showLocked3dDialog() else showPayload3dDialog()
            }
        }

        cbPayload.setOnCheckedChangeListener { _, c -> disableV2rayListener(cbPayload, c) }
        cbEnhanced.setOnCheckedChangeListener { _, c -> disableV2rayListener(cbEnhanced, c) }
        cbSsl.setOnCheckedChangeListener { _, c -> disableV2rayListener(cbSsl, c) }
        cbSlowDns.setOnCheckedChangeListener { buttonView, isChecked ->
            if (isChecked && !isUpdatingChecks) {
                isUpdatingChecks = true
                buttonView.isChecked = false
                isUpdatingChecks = false
                Toast.makeText(this, "Mohon maaf cuy fitur slowds belum tersedia...", Toast.LENGTH_SHORT).show()
            }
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

        swipeGestureDetector = GestureDetector(this, object : GestureDetector.SimpleOnGestureListener() {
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
        swipeContainer.setOnTouchListener { _, event ->
            if (fabMenuOpen && event.action == MotionEvent.ACTION_DOWN) closeFabMenu()
            swipeGestureDetector?.onTouchEvent(event) ?: false
        }
        panelSsh.setOnTouchListener { _, event ->
            if (fabMenuOpen && event.action == MotionEvent.ACTION_DOWN) closeFabMenu()
            swipeGestureDetector?.onTouchEvent(event) ?: false
        }
        panelLog.setOnTouchListener { _, event ->
            if (fabMenuOpen && event.action == MotionEvent.ACTION_DOWN) closeFabMenu()
            swipeGestureDetector?.onTouchEvent(event) ?: false
            false
        }

        btnMenu.setOnClickListener {
            closeFabMenu()
            drawerLayout.openDrawer(GravityCompat.START)
        }

        btnMore.setOnClickListener {
            closeFabMenu()
            MoreMenuHelper.showMainMenu(
                activity = this,
                onClearConfig = {
                    etAccount.setText("")
                    isConfigLocked = false
                    tvNoteTitle.visibility = View.GONE
                    tvNote.visibility = View.GONE
                    getSharedPreferences("sanggar_prefs", MODE_PRIVATE).edit().clear().apply()
                    tvLog.append("\n[KONFIG] Semua pengaturan direset.")
                },
                onAppendLog = { msg -> tvLog.append("\n$msg") }
            )
        }

        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            when (item.itemId) {
                R.id.nav_payload -> if (isConfigLocked) showLocked3dDialog() else showPayload3dDialog()
                R.id.nav_sni -> if (isConfigLocked) showLocked3dDialog() else showSni3dDialog()
                R.id.nav_battery -> openBatterySaver()
                R.id.nav_lock_4g -> openLock4gSettings()
                R.id.nav_update -> checkAppUpdate()
                R.id.nav_about -> showAboutDialog()
            }
            true
        }

        onShowSshTab = { showSshTab() }
        onShowLogTab = { showLogTab() }
        tabSsh.setOnClickListener { showSshTab() }
        tabLog.setOnClickListener { showLogTab() }

        btnConnect.setOnClickListener {
            closeFabMenu()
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
            closeFabMenu()
            if (checkAndAskStorage()) showSaveConfig3dDialog()
        }

        btnOpenConfig.setOnClickListener {
            closeFabMenu()
            openSystemFilePicker()
        }

        btnCloudConfig.setOnClickListener {
            closeFabMenu()
            Toast.makeText(this, "Konfig Cloud (segera hadir)", Toast.LENGTH_SHORT).show()
        }

        val filter = IntentFilter(SanggarVpnService.ACTION_LOG)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(logReceiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            registerReceiver(logReceiver, filter)
        }
    }

    private fun toggleFabMenu() {
        fabMenuOpen = !fabMenuOpen
        fabMenuContainer.visibility = if (fabMenuOpen) View.VISIBLE else View.GONE
        fabAdd.text = if (fabMenuOpen) "×" else "+"
    }

    private fun closeFabMenu() {
        if (fabMenuOpen) {
            fabMenuOpen = false
            fabMenuContainer.visibility = View.GONE
            fabAdd.text = "+"
        }
    }

    private fun openSystemFilePicker() {
        try {
            val intent = Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
            }
            openFileLauncher.launch(intent)
        } catch (_: Exception) {
            Toast.makeText(this, "Tidak dapat membuka file picker", Toast.LENGTH_SHORT).show()
        }
    }

    private fun loadConfigFromUri(uri: Uri) {
        try {
            val text = contentResolver.openInputStream(uri)?.bufferedReader()?.use { it.readText() } ?: return
            applyConfigJson(text, uri.lastPathSegment ?: "konfig.sg")
        } catch (e: Exception) {
            Toast.makeText(this, "Gagal membaca file: ${e.message}", Toast.LENGTH_SHORT).show()
        }
    }

    private fun applyConfigJson(rawText: String, displayName: String) {
        val json = JSONObject(rawText)
        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
        isConfigLocked = json.optBoolean("lock_all", false)

        etAccount.setText(json.optString("account", ""))
        prefs.edit()
            .putString("payload_key", json.optString("payload", ""))
            .putString("proxy_key", json.optString("proxy", ""))
            .putString("sni_key", json.optString("sni", ""))
            .apply()

        isUpdatingChecks = true
        cbPayload.isChecked = json.optBoolean("use_payload", true)
        cbEnhanced.isChecked = json.optBoolean("enhanced", true)
        cbDns.isChecked = json.optBoolean("dns", true)
        cbSsl.isChecked = json.optBoolean("ssl", false)
        cbSlowDns.isChecked = json.optBoolean("slowdns", false)
        cbV2ray.isChecked = json.optBoolean("v2ray", false)
        isUpdatingChecks = false

        val noteText = json.optString("note", "").trim()
        val noteNick = json.optString("note_nick", "").trim()
        if (noteText.isNotEmpty() || noteNick.isNotEmpty()) {
            tvNoteTitle.visibility = View.VISIBLE
            tvNote.visibility = View.VISIBLE
            tvNote.text = buildString {
                if (noteNick.isNotEmpty()) append("Powered by $noteNick\n")
                append(noteText)
            }
        } else {
            tvNoteTitle.visibility = View.GONE
            tvNote.visibility = View.GONE
        }

        tvLog.append("\n[BUKA] File Selected: $displayName")
        Toast.makeText(this, "File Selected: $displayName", Toast.LENGTH_LONG).show()
    }

    private fun showLocked3dDialog() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_dialog_3d)
            setPadding(48, 42, 48, 48)
        }
        val title = TextView(this).apply {
            text = "Terkunci"
            setTextColor(Color.WHITE)
            textSize = 18f
            setTypeface(null, android.graphics.Typeface.BOLD)
        }
        val msg = TextView(this).apply {
            text = "Konfig dikunci oleh pembuat (Locked by Creator)"
            setTextColor(Color.parseColor("#B9F6CA"))
            textSize = 14f
            setPadding(0, 20, 0, 32)
        }
        var dialogRef: AlertDialog? = null
        val btnOk = TextView(this).apply {
            text = "Ok, Saya Mengerti"
            setTextColor(Color.parseColor("#021409"))
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_connect)
            setPadding(32, 24, 32, 24)
            setOnClickListener { dialogRef?.dismiss() }
        }
        root.addView(title)
        root.addView(msg)
        root.addView(btnOk)

        val dialog = AlertDialog.Builder(this).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCanceledOnTouchOutside(true)
        dialogRef = dialog
        dialog.show()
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
                    put("lock_all", false)
                    put("note_nick", "SanggarVPN")
                    put("note", "Contoh konfig siap pakai.")
                }
                sample.writeText(json.toString(2))
            }
        } catch (_: Exception) {}
    }

    private fun startVpnService() {
        val prefs = getSharedPreferences("sanggar_prefs", MODE_PRIVATE)
        val intent = Intent(this, SanggarVpnService::class.java).apply {
            action = SanggarVpnService.ACTION_CONNECT
            putExtra("host", pendingHost)
            putExtra("port", pendingPort)
            putExtra("user", pendingUser)
            putExtra("pass", pendingPass)
            putExtra("use_payload", cbPayload.isChecked)
            putExtra("payload", prefs.getString("payload_key", "") ?: "")
            putExtra("remote_proxy", prefs.getString("proxy_key", "") ?: "")
            putExtra("enhanced", cbEnhanced.isChecked)
            putExtra("dns", cbDns.isChecked)
            putExtra("ssl", cbSsl.isChecked)
            putExtra("sni", prefs.getString("sni_key", "") ?: "")
            putExtra("v2ray", cbV2ray.isChecked)
            putExtra("v2ray_raw", prefs.getString("v2ray_raw", "") ?: "")
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            lockAllControls(true)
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
        dialog.setCanceledOnTouchOutside(true)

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
        dialog.setCanceledOnTouchOutside(true)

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
        val cbLockAll = view.findViewById<CheckBox>(R.id.cbLockAll)
        val cbEnableNote = view.findViewById<CheckBox>(R.id.cbEnableNote)
        val layoutNoteInputs = view.findViewById<LinearLayout>(R.id.layoutNoteInputs)
        val etNoteNick = view.findViewById<EditText>(R.id.etNoteNick)
        val etNoteContent = view.findViewById<EditText>(R.id.etNoteContent)
        val btnSave = view.findViewById<TextView>(R.id.btnDoSaveConfig)

        cbEnableNote.setOnCheckedChangeListener { _, isChecked ->
            layoutNoteInputs.visibility = if (isChecked) View.VISIBLE else View.GONE
        }

        val dialog = AlertDialog.Builder(this).setView(view).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCanceledOnTouchOutside(true)

        btnClose.setOnClickListener { dialog.dismiss() }
        btnSave.setOnClickListener {
            try {
                val rawName = etFilename.text.toString().trim().ifBlank { "contoh" }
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
                    put("lock_all", cbLockAll.isChecked)
                    if (cbEnableNote.isChecked) {
                        put("note_nick", etNoteNick.text.toString().trim())
                        put("note", etNoteContent.text.toString().trim())
                    }
                }
                outFile.writeText(json.toString(2))
                tvLog.append("\n[SIMPAN] Berhasil menyimpan ${outFile.absolutePath}")
                Toast.makeText(this, "Saving config success ${outFile.absolutePath}", Toast.LENGTH_LONG).show()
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
        val items = listOf(
            "Website" to "https://config.sanggarz.web.id/",
            "Saluran Telegram" to "https://t.me/configsanggar2016",
            "Grup Telegram" to "https://t.me/configsanggar",
            "Saluran WhatsApp" to "https://whatsapp.com/channel/0029VaxefPcChq6R42ukO725",
            "Kontak Kami (WhatsApp)" to "https://wa.me/+6283100661823"
        )

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_dialog_3d)
            setPadding(48, 44, 48, 40)
            gravity = android.view.Gravity.CENTER_HORIZONTAL
        }

        val logo = ImageView(this).apply {
            setImageResource(R.mipmap.ic_launcher)
            val size = (72 * resources.displayMetrics.density).toInt()
            layoutParams = LinearLayout.LayoutParams(size, size).apply {
                bottomMargin = (12 * resources.displayMetrics.density).toInt()
            }
        }

        val title = TextView(this).apply {
            text = "SanggarVPN"
            setTextColor(Color.parseColor("#00E676"))
            textSize = 20f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "CONFIG SANGGAR INDONESIA • Grup Resmi"
            setTextColor(Color.parseColor("#B9F6CA"))
            textSize = 12f
            gravity = android.view.Gravity.CENTER
            setPadding(0, 6, 0, 28)
        }

        root.addView(logo)
        root.addView(title)
        root.addView(subtitle)

        var dialogRef: AlertDialog? = null

        items.forEach { (label, url) ->
            val btn = TextView(this).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 14f
                setTypeface(null, android.graphics.Typeface.BOLD)
                gravity = android.view.Gravity.CENTER
                setBackgroundResource(R.drawable.bg_input_neon)
                setPadding(24, 24, 24, 24)
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT
                ).apply {
                    bottomMargin = (10 * resources.displayMetrics.density).toInt()
                }
                setOnClickListener {
                    startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                }
            }
            root.addView(btn)
        }

        val btnClose = TextView(this).apply {
            text = "Tutup"
            setTextColor(Color.parseColor("#021409"))
            textSize = 14f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_connect)
            setPadding(24, 24, 24, 24)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT
            ).apply {
                topMargin = (8 * resources.displayMetrics.density).toInt()
            }
            setOnClickListener { dialogRef?.dismiss() }
        }
        root.addView(btnClose)

        val dialog = AlertDialog.Builder(this).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialog.setCanceledOnTouchOutside(true)
        dialogRef = dialog
        dialog.show()
    }

    override fun onDestroy() {
        try { unregisterReceiver(logReceiver) } catch (_: Exception) {}
        super.onDestroy()
    }

    private fun openLock4gSettings() {
        try {
            val intent = Intent(Intent.ACTION_MAIN).apply {
                setClassName("com.android.phone", "com.android.phone.settings.RadioInfo")
            }
            startActivity(intent)
        } catch (e: Exception) {
            try {
                val intent = Intent(Intent.ACTION_MAIN).apply {
                    setClassName("com.android.settings", "com.android.settings.RadioInfo")
                }
                startActivity(intent)
            } catch (e2: Exception) {
                try {
                    startActivity(Intent(android.provider.Settings.ACTION_DATA_ROAMING_SETTINGS))
                    Toast.makeText(this, "HP ini memblokir menu Lock 4G otomatis", Toast.LENGTH_SHORT).show()
                } catch (e3: Exception) {
                    Toast.makeText(this, "Tidak dapat membuka pengaturan 4G", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    private fun checkAppUpdate() {
        Toast.makeText(this, "Mengecek update dari Sanggar...", Toast.LENGTH_SHORT).show()
        Thread {
            try {
                val url = java.net.URL("https://raw.githubusercontent.com/sanggarp1234/sgrApk/main/update.json")
                val conn = url.openConnection() as java.net.HttpURLConnection
                conn.connectTimeout = 8000
                conn.readTimeout = 8000
                val text = conn.inputStream.bufferedReader().use { it.readText() }
                conn.disconnect()

                val json = org.json.JSONObject(text)
                val latestCode = json.optInt("version_code", 0)
                val latestName = json.optString("version_name", "")
                val apkUrl = json.optString("apk_url", "").trim()
                val changelog = json.optString("changelog", "Perbaikan dan peningkatan performa.")

                val pInfo = packageManager.getPackageInfo(packageName, 0)
                val currentCode = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.P) {
                    pInfo.longVersionCode.toInt()
                } else {
                    @Suppress("DEPRECATION")
                    pInfo.versionCode
                }

                runOnUiThread {
                    if (latestCode > currentCode && apkUrl.isNotEmpty()) {
                        AlertDialog.Builder(this)
                            .setTitle("Update Tersedia v$latestName")
                            .setMessage("Ada versi terbaru dari SanggarVPN:\n\n$changelog\n\nMau download sekarang?")
                            .setPositiveButton("Download") { _, _ ->
                                startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(apkUrl)))
                            }
                            .setNegativeButton("Nanti", null)
                            .show()
                    } else {
                        Toast.makeText(this, "Belum ada update dari Sanggar", Toast.LENGTH_SHORT).show()
                    }
                }
            } catch (e: Exception) {
                runOnUiThread {
                    Toast.makeText(this, "Gagal mengecek update, periksa koneksi internet", Toast.LENGTH_SHORT).show()
                }
            }
        }.start()
    }

    override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
        swipeGestureDetector?.onTouchEvent(ev)
        when (ev.action) {
            MotionEvent.ACTION_DOWN -> {
                touchStartX = ev.rawX
                touchStartY = ev.rawY
            }
            MotionEvent.ACTION_UP -> {
                val dx = ev.rawX - touchStartX
                val dy = ev.rawY - touchStartY
                // Jarak geser minimal 120px mendatar dan lebih dominan dari vertikal
                if (abs(dx) > 120 && abs(dx) > abs(dy) * 1.5f) {
                    if (dx < 0) onShowLogTab?.invoke() else onShowSshTab?.invoke()
                }
            }
        }
        return super.dispatchTouchEvent(ev)
    }

    
    private fun lockAllControls(locked: Boolean) {
        isTunnelActive = locked
        val allow = !locked
        listOf(cbPayload, cbEnhanced, cbDns, cbSsl, cbSlowDns, cbV2ray).forEach { cb ->
            cb.isEnabled = allow
            cb.isClickable = allow
            cb.isFocusable = allow
            cb.alpha = if (allow) 1.0f else 0.45f
        }
    }

    private fun setCheckboxesEnabled(enabled: Boolean) {
        isTunnelActive = !enabled
        val allow = enabled
        listOf(cbPayload, cbEnhanced, cbDns, cbSsl, cbSlowDns, cbV2ray).forEach { cb ->
            cb.isEnabled = allow
            cb.isClickable = allow
            cb.alpha = if (allow) 1.0f else 0.55f
        }
    }

}