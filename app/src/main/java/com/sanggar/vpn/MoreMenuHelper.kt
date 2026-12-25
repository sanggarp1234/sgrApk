package com.sanggar.vpn

import android.app.Activity
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.CheckBox
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AlertDialog

object MoreMenuHelper {

    fun showMainMenu(
        activity: Activity,
        onClearConfig: () -> Unit,
        onAppendLog: (String) -> Unit
    ) {
        val items = listOf(
            "ShareNet  ▸" to { showShareNetDialog(activity, onAppendLog) },
            "SSH/VPN Settings  ▸" to { showSshVpnSettingsDialog(activity, onAppendLog) },
            "Utility  ▸" to { showUtilityDialog(activity, onAppendLog) },
            "Proxified Apps" to {
                Toast.makeText(activity, "Proxified Apps (segera)", Toast.LENGTH_SHORT).show()
                onAppendLog("[MENU] Proxified Apps dibuka.")
            },
            "Clear/Reset Config" to {
                onClearConfig()
                Toast.makeText(activity, "Config berhasil direset", Toast.LENGTH_SHORT).show()
            },
            "Destination Ping" to { showDestinationPingDialog(activity, onAppendLog) },
            "Timeout" to { showTimeoutDialog(activity, onAppendLog) },
            "Exit" to { activity.finish() }
        )

        show3dListDialog(activity, "Menu Sanggar Premium", items)
    }

    private fun show3dListDialog(
        activity: Activity,
        title: String,
        items: List<Pair<String, () -> Unit>>
    ) {
        val root = create3dContainer(activity)
        var dialogRef: AlertDialog? = null

        root.addView(createHeader(activity, title) { dialogRef?.dismiss() })
        root.addView(createDivider(activity))

        items.forEach { (label, action) ->
            val tv = TextView(activity).apply {
                text = label
                setTextColor(Color.WHITE)
                textSize = 15f
                setPadding(dp(activity, 8), dp(activity, 12), dp(activity, 8), dp(activity, 12))
                setOnClickListener {
                    dialogRef?.dismiss()
                    action()
                }
            }
            root.addView(tv)
        }

        val dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialogRef = dialog
        dialog.show()
    }

    private fun showShareNetDialog(activity: Activity, onAppendLog: (String) -> Unit) {
        show3dCheckboxDialog(
            activity,
            "ShareNet",
            listOf(
                Triple("Tether/Hotspot (Root)", "pref_tether_root", false),
                Triple("Proxy Socket Server", "pref_proxy_socket", false),
                Triple("Enable Log (PSS)", "pref_log_pss", false)
            ),
            onAppendLog
        )
    }

    private fun showSshVpnSettingsDialog(activity: Activity, onAppendLog: (String) -> Unit) {
        show3dCheckboxDialog(
            activity,
            "SSH/VPN Settings",
            listOf(
                Triple("Keep VPNService", "pref_keep_vpn", true),
                Triple("SSH Compress", "pref_ssh_compress", false)
            ),
            onAppendLog
        )
    }

    private fun showUtilityDialog(activity: Activity, onAppendLog: (String) -> Unit) {
        show3dCheckboxDialog(
            activity,
            "Utility",
            listOf(
                Triple("Data Ping", "pref_data_ping", false),
                Triple("Auto Ping", "pref_auto_ping", true),
                Triple("Auto IP Hunter", "pref_ip_hunter", false),
                Triple("Direct Proxy", "pref_direct_proxy", false),
                Triple("Enable Log (DP)", "pref_log_dp", false),
                Triple("Force TLSv1.1", "pref_tls_11", false),
                Triple("Force TLSv1.2", "pref_tls_12", false),
                Triple("WakeLock", "pref_wakelock", true),
                Triple("Auto Replace", "pref_auto_replace", true)
            ),
            onAppendLog
        )
    }

    private fun show3dCheckboxDialog(
        activity: Activity,
        title: String,
        options: List<Triple<String, String, Boolean>>,
        onAppendLog: (String) -> Unit
    ) {
        val prefs = activity.getSharedPreferences("sanggar_prefs", Context.MODE_PRIVATE)
        val root = create3dContainer(activity)
        var dialogRef: AlertDialog? = null

        root.addView(createHeader(activity, title) { dialogRef?.dismiss() })
        root.addView(createDivider(activity))

        val scroll = ScrollView(activity)
        val listLayout = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        val checkBoxes = mutableListOf<Pair<String, CheckBox>>()

        options.forEach { (label, key, defaultVal) ->
            val cb = CheckBox(activity).apply {
                text = label
                setTextColor(Color.WHITE)
                buttonTintList = android.content.res.ColorStateList.valueOf(Color.parseColor("#00E676"))
                isChecked = prefs.getBoolean(key, defaultVal)
            }
            listLayout.addView(cb)
            checkBoxes.add(key to cb)
        }
        scroll.addView(listLayout)
        root.addView(scroll)

        val btnApply = createApplyButton(activity, "Apply") {
            val editor = prefs.edit()
            checkBoxes.forEach { (key, cb) -> editor.putBoolean(key, cb.isChecked) }
            editor.apply()
            onAppendLog("[CONFIG] $title disimpan.")
            Toast.makeText(activity, "$title disimpan", Toast.LENGTH_SHORT).show()
            dialogRef?.dismiss()
        }
        root.addView(btnApply)

        val dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialogRef = dialog
        dialog.show()
    }

    private fun showDestinationPingDialog(activity: Activity, onAppendLog: (String) -> Unit) {
        val prefs = activity.getSharedPreferences("sanggar_prefs", Context.MODE_PRIVATE)
        val root = create3dContainer(activity)
        var dialogRef: AlertDialog? = null

        root.addView(createHeader(activity, "Destination Ping") { dialogRef?.dismiss() })
        root.addView(createDivider(activity))

        val label = TextView(activity).apply {
            text = "Destination"
            setTextColor(Color.parseColor("#B9F6CA"))
            textSize = 12f
            setPadding(0, 0, 0, dp(activity, 6))
        }
        root.addView(label)

        val et = EditText(activity).apply {
            hint = "clients3.google.com"
            setText(prefs.getString("dest_ping", "clients3.google.com"))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#80CBC4"))
            setBackgroundResource(R.drawable.bg_input_neon)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
        }
        root.addView(et)

        val btnApply = createApplyButton(activity, "APPLY") {
            val value = et.text.toString().trim().ifBlank { "clients3.google.com" }
            prefs.edit().putString("dest_ping", value).apply()
            onAppendLog("[CONFIG] Destination Ping: $value")
            Toast.makeText(activity, "Destination Ping disimpan", Toast.LENGTH_SHORT).show()
            dialogRef?.dismiss()
        }
        root.addView(btnApply)

        val dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialogRef = dialog
        dialog.show()
    }

    private fun showTimeoutDialog(activity: Activity, onAppendLog: (String) -> Unit) {
        val prefs = activity.getSharedPreferences("sanggar_prefs", Context.MODE_PRIVATE)
        val root = create3dContainer(activity)
        var dialogRef: AlertDialog? = null

        root.addView(createHeader(activity, "Timeout") { dialogRef?.dismiss() })
        root.addView(createDivider(activity))

        val et = EditText(activity).apply {
            hint = "Detik (contoh: 10)"
            setText(prefs.getString("conn_timeout", "10"))
            setTextColor(Color.WHITE)
            setHintTextColor(Color.parseColor("#80CBC4"))
            setBackgroundResource(R.drawable.bg_input_neon)
            setPadding(dp(activity, 12), dp(activity, 10), dp(activity, 12), dp(activity, 10))
        }
        root.addView(et)

        val btnApply = createApplyButton(activity, "APPLY") {
            val value = et.text.toString().trim().ifBlank { "10" }
            prefs.edit().putString("conn_timeout", value).apply()
            onAppendLog("[CONFIG] Timeout: ${value}s")
            Toast.makeText(activity, "Timeout disimpan: ${value}s", Toast.LENGTH_SHORT).show()
            dialogRef?.dismiss()
        }
        root.addView(btnApply)

        val dialog = AlertDialog.Builder(activity).setView(root).create()
        dialog.window?.setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
        dialogRef = dialog
        dialog.show()
    }

    private fun create3dContainer(activity: Activity): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundResource(R.drawable.bg_dialog_3d)
            setPadding(dp(activity, 18), dp(activity, 16), dp(activity, 18), dp(activity, 18))
        }
    }

    private fun createHeader(activity: Activity, title: String, onClose: () -> Unit): LinearLayout {
        return LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = android.view.Gravity.CENTER_VERTICAL
            setPadding(0, 0, 0, dp(activity, 8))

            val tvTitle = TextView(activity).apply {
                text = title
                setTextColor(Color.WHITE)
                textSize = 18f
                setTypeface(null, android.graphics.Typeface.BOLD)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            val btnClose = TextView(activity).apply {
                text = "✕"
                setTextColor(Color.parseColor("#B9F6CA"))
                textSize = 18f
                gravity = android.view.Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(dp(activity, 32), dp(activity, 32))
                setOnClickListener { onClose() }
            }
            addView(tvTitle)
            addView(btnClose)
        }
    }

    private fun createDivider(activity: Activity): View {
        return View(activity).apply {
            setBackgroundColor(Color.parseColor("#1B5E20"))
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 1)
            ).apply { bottomMargin = dp(activity, 12) }
        }
    }

    private fun createApplyButton(activity: Activity, text: String, onClick: () -> Unit): TextView {
        return TextView(activity).apply {
            this.text = text
            setTextColor(Color.parseColor("#021409"))
            textSize = 15f
            setTypeface(null, android.graphics.Typeface.BOLD)
            gravity = android.view.Gravity.CENTER
            setBackgroundResource(R.drawable.bg_btn_connect)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, dp(activity, 46)
            ).apply { topMargin = dp(activity, 14) }
            setOnClickListener { onClick() }
        }
    }

    private fun dp(activity: Activity, value: Int): Int =
        (value * activity.resources.displayMetrics.density).toInt()
}
