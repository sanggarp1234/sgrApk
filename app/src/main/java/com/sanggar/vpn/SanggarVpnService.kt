package com.sanggar.vpn

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Intent
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import com.jcraft.jsch.JSch
import com.jcraft.jsch.Session
import java.io.InputStream
import java.io.OutputStream
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.util.Properties
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

class SanggarVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var sshSession: Session? = null
    private var workerThread: Thread? = null
    private var localProxyServer: ServerSocket? = null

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
                val usePayload = intent.getBooleanExtra("use_payload", false)
                val payload = intent.getStringExtra("payload") ?: ""
                val remoteProxy = intent.getStringExtra("remote_proxy") ?: ""
                val enhanced = intent.getBooleanExtra("enhanced", false)
                val useDns = intent.getBooleanExtra("dns", true)
                val useSsl = intent.getBooleanExtra("ssl", false)
                val sni = intent.getStringExtra("sni") ?: ""
                val useV2ray = intent.getBooleanExtra("v2ray", false)
                val v2rayRaw = intent.getStringExtra("v2ray_raw") ?: ""

                startForeground(1, createNotification("Menghubungkan ke $host:$port..."))
                startTunnel(
                    host, port, user, pass,
                    usePayload, payload, remoteProxy,
                    enhanced, useDns, useSsl, sni,
                    useV2ray, v2rayRaw
                )
            }
        }
        return START_NOT_STICKY
    }

    private fun startTunnel(
        host: String, port: Int, user: String, pass: String,
        usePayload: Boolean, payload: String, remoteProxy: String,
        enhanced: Boolean, useDns: Boolean, useSsl: Boolean, sni: String,
        useV2ray: Boolean, v2rayRaw: String
    ) {
        stopTunnel()
        workerThread = Thread {
            try {
                if (useV2ray) {
                    sendLog("[V2RAY] Membaca konfigurasi V2Ray...", true)
                    if (v2rayRaw.isBlank()) {
                        sendLog("[V2RAY] ERROR: Akun V2Ray belum diisi di menu V2ray Settings.", false)
                        stopTunnel()
                        stopSelf()
                        return@Thread
                    }
                    sendLog("[V2RAY] Config siap, tetapi core libv2ray/xray (.aar) belum terpasang di APK.", false)
                    sendLog("[V2RAY] Tambahkan libv2ray.aar di app/libs/ untuk mengaktifkan koneksi V2Ray asli.", false)
                    stopTunnel()
                    stopSelf()
                    return@Thread
                }

                var connectHost = host
                var connectPort = port

                if (usePayload || useSsl) {
                    val relayPort = startLocalRelay(host, port, usePayload, payload, remoteProxy, useSsl, sni)
                    connectHost = "127.0.0.1"
                    connectPort = relayPort
                }

                sendLog("[SSH] Menghubungkan ke $host:$port sebagai $user...", true)
                val jsch = JSch()
                val session = jsch.getSession(user, connectHost, connectPort)
                session.setPassword(pass)

                val config = Properties()
                config["StrictHostKeyChecking"] = "no"
                if (enhanced) {
                    session.setServerAliveInterval(10000)
                    session.setServerAliveCountMax(5)
                    session.setConfig("TCPNoDelay", "yes")
                    sendLog("[SSH] Mode Ditingkatkan (Enhanced) aktif (Keep-Alive + NoDelay).", true)
                }
                session.setConfig(config)
                session.timeout = 15000
                session.connect()
                sshSession = session

                sendLog("[SSH] Autentikasi BERHASIL!", true)

                val builder = Builder()
                    .setSession("SanggarVPN Pro")
                    .addAddress("10.0.0.2", 24)
                    .addRoute("0.0.0.0", 0)
                if (useDns) {
                    builder.addDnsServer("8.8.8.8")
                    builder.addDnsServer("1.1.1.1")
                    sendLog("[DNS] DNS aktif: 8.8.8.8 / 1.1.1.1", true)
                }

                val openIntent = PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
                )
                builder.setConfigureIntent(openIntent)
                vpnInterface = builder.establish()
                updateNotification("VPN Aktif • SSH service running", ongoing = true, showTimer = true)
                sendLog("[VPN] Tunnel aktif! (Ikon VPN muncul di bar atas)", true)

            } catch (e: Exception) {
                sendLog("[ERROR] Gagal konek: ${e.message}", false)
                stopTunnel()
                stopSelf()
            }
        }
        workerThread?.start()
    }

    private fun startLocalRelay(
        targetHost: String, targetPort: Int,
        usePayload: Boolean, payload: String, remoteProxy: String,
        useSsl: Boolean, sni: String
    ): Int {
        val server = ServerSocket(0)
        localProxyServer = server
        val localPort = server.localPort

        Thread {
            try {
                val client = server.accept()
                var remoteHost = targetHost
                var remotePort = targetPort

                if (usePayload && remoteProxy.contains(":")) {
                    val parts = remoteProxy.trim().split(":")
                    remoteHost = parts[0].trim()
                    remotePort = parts[1].trim().toIntOrNull() ?: targetPort
                }

                val remote: Socket = if (useSsl) {
                    val sniHost = sni.trim().ifBlank { targetHost }
                    sendLog("[SSL] Membuka koneksi TLS dengan SNI: $sniHost", true)
                    val raw = Socket()
                    protect(raw)
                    raw.connect(InetSocketAddress(remoteHost, remotePort), 10000)
                    val sf = SSLSocketFactory.getDefault() as SSLSocketFactory
                    val sslSocket = sf.createSocket(raw, sniHost, remotePort, true) as SSLSocket
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        val params = SSLParameters()
                        params.serverNames = listOf(SNIHostName(sniHost))
                        sslSocket.sslParameters = params
                    }
                    sslSocket.startHandshake()
                    sendLog("[SSL] Handshake TLS berhasil!", true)
                    sslSocket
                } else {
                    val s = Socket()
                    protect(s)
                    s.connect(InetSocketAddress(remoteHost, remotePort), 10000)
                    s
                }

                if (usePayload && payload.isNotBlank()) {
                    val formatted = payload
                        .replace("[host]", targetHost)
                        .replace("[port]", targetPort.toString())
                        .replace("[host_port]", "$targetHost:$targetPort")
                        .replace("[protocol]", "HTTP/1.1")
                        .replace("[crlf]", "\r\n")
                        .replace("[cr]", "\r")
                        .replace("[lf]", "\n")
                        .replace("[split]", "")
                    sendLog("[PAYLOAD] Mengirim payload ke $remoteHost:$remotePort...", true)
                    remote.getOutputStream().write(formatted.toByteArray(Charsets.ISO_8859_1))
                    remote.getOutputStream().flush()
                }

                Thread { pipe(client.getInputStream(), remote.getOutputStream()) }.start()
                pipe(remote.getInputStream(), client.getOutputStream())
            } catch (e: Exception) {
                sendLog("[RELAY] Error: ${e.message}", false)
            }
        }.start()

        return localPort
    }

    private fun pipe(input: InputStream, output: OutputStream) {
        try {
            val buf = ByteArray(8192)
            while (true) {
                val n = input.read(buf)
                if (n <= 0) break
                output.write(buf, 0, n)
                output.flush()
            }
        } catch (_: Exception) {}
    }

    private fun stopTunnel() {
        try { localProxyServer?.close(); localProxyServer = null } catch (_: Exception) {}
        try { sshSession?.disconnect(); sshSession = null } catch (_: Exception) {}
        try { vpnInterface?.close(); vpnInterface = null } catch (_: Exception) {}
        workerThread?.interrupt()
        workerThread = null
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.cancel(1)
        } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            stopForeground(STOP_FOREGROUND_REMOVE)
        } else {
            @Suppress("DEPRECATION")
            stopForeground(true)
        }
        sendLog("[INFO] Tunnel dihentikan.", false)
    }

    private fun sendLog(msg: String, isConnected: Boolean) {
        val intent = Intent(ACTION_LOG).apply {
            setPackage(packageName)
            putExtra(EXTRA_MSG, msg)
            putExtra(EXTRA_STATE, isConnected)
        }
        sendBroadcast(intent)
    }

    private fun updateNotification(text: String, ongoing: Boolean = true, showTimer: Boolean = false) {
        val nm = getSystemService(NotificationManager::class.java)
        nm.notify(1, createNotification(text, ongoing, showTimer))
    }

    private fun createNotification(text: String, ongoing: Boolean = true, showTimer: Boolean = false): Notification {
        val channelId = "sanggar_vpn_channel"
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val ch = NotificationChannel(channelId, "Sanggar VPN", NotificationManager.IMPORTANCE_LOW)
            getSystemService(NotificationManager::class.java).createNotificationChannel(ch)
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, channelId)
                .setContentTitle("SanggarVPN Pro")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_spider)
                .setOngoing(ongoing)
                .setUsesChronometer(showTimer)
                .setWhen(System.currentTimeMillis())
                .setContentIntent(
                    PendingIntent.getActivity(
                        this, 0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
                    )
                )
                .build()
        } else {
            @Suppress("DEPRECATION")
            Notification.Builder(this)
                .setContentTitle("SanggarVPN Pro")
                .setContentText(text)
                .setSmallIcon(R.drawable.ic_stat_spider)
                .setOngoing(ongoing)
                .setUsesChronometer(showTimer)
                .setWhen(System.currentTimeMillis())
                .setContentIntent(
                    PendingIntent.getActivity(
                        this, 0,
                        Intent(this, MainActivity::class.java),
                        PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
                    )
                )
                .build()
        }
    }

    override fun onDestroy() {
        stopTunnel()
        super.onDestroy()
    }
}
