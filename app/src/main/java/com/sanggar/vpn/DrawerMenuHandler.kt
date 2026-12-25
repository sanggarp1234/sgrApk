package com.sanggar.vpn

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.text.InputType
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.view.GravityCompat
import androidx.drawerlayout.widget.DrawerLayout
import com.google.android.material.navigation.NavigationView
import java.net.HttpURLConnection
import java.net.URL

object DrawerMenuHandler {

    fun attach(
        activity: AppCompatActivity,
        drawerLayout: DrawerLayout,
        navView: NavigationView,
        onConfigUpdated: () -> Unit,
        onAppendLog: (String) -> Unit
    ) {
        navView.setNavigationItemSelectedListener { item ->
            drawerLayout.closeDrawer(GravityCompat.START)
            when (item.itemId) {
                R.id.nav_simple_maker -> showSimpleMakerDialog(activity, onConfigUpdated, onAppendLog)
                R.id.nav_payload -> showSingleInputDialog(
                    activity = activity,
                    title = "Payload",
                    hint = "GET / HTTP/1.1[crlf]Host: [host_port][crlf][crlf]",
                    prefKey = "payload_template",
                    multiline = true,
                    onSaved = {
                        onConfigUpdated()
                        onAppendLog("[DRAWER] Payload diperbarui.")
                    }
                )
                R.id.nav_sni -> showSingleInputDialog(
                    activity = activity,
                    title = "SNI / Bug Host",
                    hint = "contoh: cdn.example.com",
                    prefKey = "sni_host",
                    multiline = false,
                    onSaved = {
                        onConfigUpdated()
                        onAppendLog("[DRAWER] SNI diperbarui.")
                    }
                )
                R.id.nav_ssh_settings -> showSshSettingsDialog(activity, onConfigUpdated, onAppendLog)
                R.id.nav_vpn_settings -> showVpnSettingsDialog(activity, onConfigUpdated, onAppendLog)
                R.id.nav_dns_custom -> showDnsCustomDialog(activity, onConfigUpdated, onAppendLog)
                R.id.nav_udpgw -> showSingleInputDialog(
                    activity = activity,
                    title = "UDPGW SSH",
                    hint = "127.0.0.1:7300",
                    prefKey = "udpgw_port",
                    multiline = false,
                    onSaved = {
                        onConfigUpdated()
                        onAppendLog("[DRAWER] UDPGW diperbarui.")
                    }
                )
                R.id.nav_response_checker -> showResponseCheckerDialog(activity, onAppendLog)
                R.id.nav_hwid -> showHwidDialog(activity, onAppendLog)
                R.id.nav_battery -> requestBatteryIgnore(activity, onAppendLog)
                R.id.nav_about -> showAboutDialog(activity)
            }
            true
        }
    }

    private fun prefs(activity: AppCompatActivity) =
        activity.getSharedPreferences("sanggar_vpn_prefs", Context.MODE_PRIVATE)

    private fun showSingleInputDialog(
        activity: AppCompatActivity,
        title: String,
        hint: String,
        prefKey: String,
        multiline: Boolean,
        onSaved: () -> Unit
    ) {
        val sp = prefs(activity)
        val input = EditText(activity).apply {
            this.hint = hint
            setText(sp.getString(prefKey, ""))
            if (multiline) {
                minLines = 4
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_MULTI_LINE
            } else {
                setSingleLine(true)
            }
        }
        val wrapper = LinearLayout(activity).apply {
            val pad = (16 * activity.resources.displayMetrics.density).toInt()
            setPadding(pad, pad / 2, pad, 0)
            addView(input)
        }

        AlertDialog.Builder(activity)
            .setTitle(title)
            .setView(wrapper)
            .setPositiveButton("Apply") { _, _ ->
                sp.edit().putString(prefKey, input.text.toString().trim()).apply()
                Toast.makeText(activity, "$title disimpan", Toast.LENGTH_SHORT).show()
                onSaved()
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showDnsCustomDialog(
        activity: AppCompatActivity,
        onConfigUpdated: () -> Unit,
        onAppendLog: (String) -> Unit
    ) {
        val sp = prefs(activity)
        val pad = (16 * activity.resources.displayMetrics.density).toInt()

        val etDns1 = EditText(activity).apply {
            hint = "Preferred DNS (1.1.1.1)"
            setText(sp.getString("dns_primary", "1.1.1.1"))
            setSingleLine(true)
        }
        val etDns2 = EditText(activity).apply {
            hint = "Alternate DNS (8.8.8.8)"
            setText(sp.getString("dns_secondary", "8.8.8.8"))
            setSingleLine(true)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(etDns1)
            addView(etDns2)
        }

        AlertDialog.Builder(activity)
            .setTitle("DNS Custom")
            .setView(box)
            .setPositiveButton("Apply") { _, _ ->
                val p = etDns1.text.toString().trim().ifBlank { "1.1.1.1" }
                val s = etDns2.text.toString().trim().ifBlank { "8.8.8.8" }
                sp.edit().putString("dns_primary", p).putString("dns_secondary", s).apply()
                onConfigUpdated()
                onAppendLog("[DNS] Preferred=$p, Alternate=$s")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showSshSettingsDialog(
        activity: AppCompatActivity,
        onConfigUpdated: () -> Unit,
        onAppendLog: (String) -> Unit
    ) {
        val sp = prefs(activity)
        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        val etProxy = EditText(activity).apply {
            hint = "Remote Proxy (ip:port)"
            setText(sp.getString("proxy_host_port", ""))
            setSingleLine(true)
        }
        val etSocks = EditText(activity).apply {
            hint = "Local SOCKS Port (1080)"
            setText(sp.getString("socks_port", "1080"))
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(etProxy)
            addView(etSocks)
        }

        AlertDialog.Builder(activity)
            .setTitle("SSH Settings")
            .setView(box)
            .setPositiveButton("Apply") { _, _ ->
                sp.edit()
                    .putString("proxy_host_port", etProxy.text.toString().trim())
                    .putString("socks_port", etSocks.text.toString().trim().ifBlank { "1080" })
                    .apply()
                onConfigUpdated()
                onAppendLog("[SSH] Settings disimpan.")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showVpnSettingsDialog(
        activity: AppCompatActivity,
        onConfigUpdated: () -> Unit,
        onAppendLog: (String) -> Unit
    ) {
        val sp = prefs(activity)
        val pad = (16 * activity.resources.displayMetrics.density).toInt()
        val etMtu = EditText(activity).apply {
            hint = "MTU (1400)"
            setText(sp.getString("vpn_mtu", "1400"))
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
        }
        val box = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(pad, pad / 2, pad, 0)
            addView(etMtu)
        }

        AlertDialog.Builder(activity)
            .setTitle("VPN Settings")
            .setView(box)
            .setPositiveButton("Apply") { _, _ ->
                val mtu = etMtu.text.toString().trim().toIntOrNull()?.coerceIn(1200, 1500) ?: 1400
                sp.edit().putString("vpn_mtu", mtu.toString()).apply()
                onConfigUpdated()
                onAppendLog("[VPN] MTU=$mtu")
            }
            .setNegativeButton("Batal", null)
            .show()
    }

    private fun showSimpleMakerDialog(
        activity: AppCompatActivity,
        onConfigUpdated: () -> Unit,
        onAppendLog: (String) -> Unit
    ) {
        val modes = arrayOf("HTTP Direct Payload", "SSL/TLS SNI", "Proxy + Payload")
        AlertDialog.Builder(activity)
            .setTitle("Simple Maker")
            .setItems(modes) { _, which ->
                val sp = prefs(activity)
                when (which) {
                    0 -> sp.edit().putString(
                        "payload_template",
                        "GET / HTTP/1.1[crlf]Host: [host_port][crlf]Upgrade: websocket[crlf][crlf]"
                    ).apply()
                    1 -> sp.edit().putString("sni_host", "[host]").apply()
                    2 -> sp.edit().putString(
                        "payload_template",
                        "CONNECT [host_port] HTTP/1.1[crlf]Host: [sni][crlf]Connection: Keep-Alive[crlf][crlf]"
                    ).apply()
                }
                onConfigUpdated()
                onAppendLog("[MAKER] Template '${modes[which]}' diterapkan.")
            }
            .show()
    }

    private fun showResponseCheckerDialog(
        activity: AppCompatActivity,
        onAppendLog: (String) -> Unit
    ) {
        val etUrl = EditText(activity).apply {
            hint = "https://1.1.1.1 atau https://example.com"
            setText("https://www.google.com")
            setSingleLine(true)
        }
        AlertDialog.Builder(activity)
            .setTitle("Response Checker")
            .setView(etUrl)
            .setPositiveButton("Check") { _, _ ->
                val target = etUrl.text.toString().trim().ifBlank { "https://www.google.com" }
                Thread {
                    val result = runCatching {
                        val conn = (URL(target).openConnection() as HttpURLConnection).apply {
                            requestMethod = "HEAD"
                            connectTimeout = 7000
                            readTimeout = 7000
                        }
                        val code = conn.responseCode
                        val msg = conn.responseMessage.orEmpty()
                        conn.disconnect()
                        "HTTP $code $msg"
                    }.getOrElse { "ERR: ${it.message}" }

                    activity.runOnUiThread {
                        onAppendLog("[CHECK] $target -> $result")
                        Toast.makeText(activity, result, Toast.LENGTH_SHORT).show()
                    }
                }.start()
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun showHwidDialog(activity: AppCompatActivity, onAppendLog: (String) -> Unit) {
        val hwid = Settings.Secure.getString(activity.contentResolver, Settings.Secure.ANDROID_ID)
            .orEmpty()
            .uppercase()
        AlertDialog.Builder(activity)
            .setTitle("HWID")
            .setMessage(hwid)
            .setPositiveButton("Copy") { _, _ ->
                val cm = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                cm.setPrimaryClip(ClipData.newPlainText("HWID", hwid))
                onAppendLog("[HWID] Disalin ke clipboard.")
            }
            .setNegativeButton("Tutup", null)
            .show()
    }

    private fun requestBatteryIgnore(activity: AppCompatActivity, onAppendLog: (String) -> Unit) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            runCatching {
                val intent = Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS).apply {
                    data = Uri.parse("package:${activity.packageName}")
                }
                activity.startActivity(intent)
                onAppendLog("[BATT] Membuka pengaturan Battery Optimization.")
            }.onFailure {
                onAppendLog("[WARN] Gagal membuka Battery Optimization.")
            }
        }
    }

    private fun showAboutDialog(activity: AppCompatActivity) {
        val tv = TextView(activity).apply {
            text = "SANGGAR VPN\nSanggar Dev Team\nPaket: com.sanggar.vpn"
            setPadding(48, 24, 48, 12)
        }
        AlertDialog.Builder(activity)
            .setTitle("About")
            .setView(tv)
            .setPositiveButton("OK", null)
            .show()
    }
}
