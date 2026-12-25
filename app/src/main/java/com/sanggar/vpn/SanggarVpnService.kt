package com.sanggar.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.util.Properties

class SanggarVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var sshSession: Session? = null
    private var workerThread: Thread? = null

    companion object {
        const val ACTION_CONNECT = "com.sanggar.vpn.CONNECT"
        const val ACTION_DISCONNECT = "com.sanggar.vpn.DISCONNECT"
        const val ACTION_LOG = "com.sanggar.vpn.LOG"
        const val EXTRA_MSG = "msg"
        const val EXTRA_STATE = "connected"
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_DISCONNECT -> {
                stopTunnel()
                stopSelf()
            }
            ACTION_CONNECT -> {
                val host = intent.getStringExtra("host") ?: return START_NOT_STICKY
                val port = intent.getIntExtra("port", 22)
                val user = intent.getStringExtra("user") ?: ""
                val pass = intent.getStringExtra("pass") ?: ""
                startForeground(1, createNotification("Menghubungkan ke $host:$port..."))
                startTunnel(host, port, user, pass)
            }
        }
        return START_NOT_STICKY
    }

    private fun startTunnel(host: String, port: Int, user: String, pass: String) {
        stopTunnel()
        workerThread = Thread {
            try {
                sendLog("[SSH] Menghubungkan ke $host:$port sebagai $user...", true)

                val jsch = JSch()
                val session = jsch.getSession(user, host, port)
                session.setPassword(pass)

                val config = Properties()
                config["StrictHostKeyChecking"] = "no"
                session.setConfig(config)
                session.timeout = 10000
                session.connect()
                sshSession = session

                sendLog("[SSH] Autentikasi BERHASIL!", true)

                // Bangun antarmuka TUN (VPN) Android
                val builder = Builder()
                    .setSession("Sanggar Premium")
                    .addAddress("10.0.0.2", 24)
                    .addDnsServer("8.8.8.8")
                    .addRoute("0.0.0.0", 0)

                vpnInterface = builder.establish()
                sendLog("[VPN] Tunnel aktif! (Ikon kunci muncul)", true)

            } catch (e: Exception) {
                sendLog("[ERROR] Gagal konek: ${e.message}", false)
                stopTunnel()
                stopSelf()
            }
        }
        workerThread?.start()
    }

    private fun stopTunnel() {
        try {
            sshSession?.disconnect()
            sshSession = null
        } catch (_: Exception) {}
        try {
            vpnInterface?.close()
            vpnInterface = null
        } catch (_: Exception) {}
        workerThread?.interrupt()
        workerThread = null
        sendLog("[INFO] Tunnel dihentikan.", false)
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    private fun sendLog(msg: String, isConnected: Boolean) {
        val intent = Intent(ACTION_LOG).apply {
            setPackage(packageName)
            putExtra(EXTRA_MSG, msg)
            putExtra(EXTRA_STATE, isConnected)
        }
        sendBroadcast(intent)
    }

    private fun createNotification(text: String): Notification {
        val channelId = "sanggar_vpn_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Sanggar VPN", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("Sanggar Premium")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("Sanggar Premium")
                .setContentText(text)
                .setSmallIcon(android.R.drawable.ic_lock_lock)
                .build()
        }
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }
}
