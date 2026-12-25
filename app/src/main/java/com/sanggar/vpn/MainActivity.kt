package com.sanggar.vpn

import android.os.Bundle
import android.widget.EditText
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import com.google.android.material.button.MaterialButton

class MainActivity : AppCompatActivity() {

    private var connected = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        val etAccount = findViewById<EditText>(R.id.etAccount)
        val btnConnect = findViewById<MaterialButton>(R.id.btnConnect)
        val tvLog = findViewById<TextView>(R.id.tvLogOutput)

        btnConnect.setOnClickListener {
            connected = !connected
            if (connected) {
                val acc = etAccount.text.toString().ifBlank { "default" }
                btnConnect.text = "DISCONNECT"
                tvLog.append("\n[INFO] Menghubungkan ke: $acc")
            } else {
                btnConnect.text = "CONNECT"
                tvLog.append("\n[INFO] Koneksi diputus.")
            }
        }
    }
}
