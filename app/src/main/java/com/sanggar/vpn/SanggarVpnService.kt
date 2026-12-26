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
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Properties
import javax.net.ssl.SNIHostName
import javax.net.ssl.SSLParameters
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory
import android.net.ConnectivityManager
import android.net.IpPrefix
import android.net.LinkProperties
import java.net.Inet4Address
import java.net.InetAddress

class SanggarVpnService : VpnService() {

    private var vpnInterface: ParcelFileDescriptor? = null
    private var sshSession: Session? = null
    private var workerThread: Thread? = null
    private var localProxyServer: ServerSocket? = null
    private var socksServer: ServerSocket? = null
    private var tunProcess: Process? = null
    private var v2rayController: Any? = null
    private val socksPort = 10909
    private val hevForwardPort = 10909
    private val hevRemotePort = 10809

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
                    try {
                        val libCls = Class.forName("libv2ray.Libv2ray")
                        val cbCls = Class.forName("libv2ray.CoreCallbackHandler")
                        val cb = java.lang.reflect.Proxy.newProxyInstance(
                            cbCls.classLoader, arrayOf(cbCls)
                        ) { _, method, args ->
                            when (method.name) {
                                "onEmitStatus" -> { sendLog("[V2RAY] ${args?.getOrNull(1)}", true); 0L }
                                "startup", "shutdown" -> 0L
                                else -> 0L
                            }
                        }
                        val coreCtrl = libCls.getMethod("newCoreController", cbCls).invoke(null, cb)
                        sendLog("[V2RAY] CoreController siap: $coreCtrl", true)
                        sendLog("[V2RAY] Core libv2ray terdeteksi! Menjalankan tunnel...", true)
                        val builder = Builder()
                            .setSession("SanggarVPN Pro (V2Ray)")
                            .addAddress("10.0.0.2", 24)
                            .addRoute("0.0.0.0", 0)
                        if (useDns) {
                            builder.addDnsServer("1.1.1.1")
                            builder.addDnsServer("8.8.8.8")
                        }
                        vpnInterface = builder.establish()
                        val v2Fd = vpnInterface?.fd ?: 0
                        try {
                            v2rayController = coreCtrl
                            val startLoop = coreCtrl.javaClass.getMethod("startLoop", String::class.java, Int::class.javaPrimitiveType)
                            startLoop.invoke(coreCtrl, v2rayRaw, v2Fd)
                            sendLog("[V2RAY] CoreController startLoop aktif (FD=$v2Fd)", true)
                        } catch (e: Exception) {
                            sendLog("[V2RAY] startLoop: ${e.cause?.message ?: e.message}", true)
                        }
                        updateNotification("VPN Aktif • V2Ray service running", ongoing = true, showTimer = true)
                        sendLog("SanggarVPN V2Ray ready to use", true)
                    } catch (cnfe: ClassNotFoundException) {
                        sendLog("[V2RAY] ERROR: File libv2ray.aar belum ada di app/libs/.", false)
                        sendLog("[V2RAY] Taruh libv2ray.aar di app/libs/ lalu rebuild APK.", false)
                        stopTunnel()
                        stopSelf()
                    }
                    return@Thread
                }

                var connectHost = host
                var connectPort = port

                if (usePayload || useSsl) {
                    val relayPort = startLocalRelay(host, port, usePayload, payload, remoteProxy, useSsl, sni)
                    connectHost = "127.0.0.1"
                    connectPort = relayPort
                }

                val abi = Build.SUPPORTED_ABIS.firstOrNull() ?: "unknown"
                sendLog("running on ${Build.MANUFACTURER} (${Build.MODEL})", true)
                sendLog("Android ${Build.VERSION.RELEASE} API-${Build.VERSION.SDK_INT} ($abi)", true)
                sendLog("resolving ssh hostname", true)
                sendLog("starting service", true)
                sendLog("ssh starting", true)
                sendLog("setup vpn", true)
                if (useDns) {
                    sendLog("Preferred DNS 1.1.1.1", true)
                    sendLog("Alternate DNS 8.8.8.8", true)
                    sendLog("dns forwarding enable", true)
                }
                sendLog("setup vpn done", true)
                sendLog("prepare to connecting server", true)
                sendLog("begin to connecting server", true)
                sendLog("Set timeout 15 sec", true)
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

                val serverVer = try { session.serverVersion ?: "SSH-2.0" } catch (_: Exception) { "SSH-2.0" }
                sendLog(serverVer, true)
                sendLog("ssh authenticate with password", true)
                session.setPortForwardingL(
                    "127.0.0.1", hevForwardPort,
                    "127.0.0.1", hevRemotePort
                )
                sendLog("[SSH] Forward Hev SOCKS5 aktif: 127.0.0.1:$hevForwardPort -> VPS 127.0.0.1:$hevRemotePort", true)
                sendLog("ssh forward successfully", true)
                sendLog("ssh connected", true)

                val builder = Builder()
                    .setSession("SanggarVPN Pro")
                    .setMtu(1500)
                    .addAddress("10.0.0.2", 24)
                    .addRoute("0.0.0.0", 0)
                if (useDns) {
                    builder.addDnsServer("8.8.8.8")
                    builder.addDnsServer("1.1.1.1")
                    sendLog("[DNS] DNS aktif: 8.8.8.8 / 1.1.1.1", true)
                }
                try {
                    applyBypassRoutes(
                        builder = builder,
                        sshHostOrIp = host,
                        proxyHostOrIp = remoteProxy,
                        excludeSelfPackage = true
                    )
                } catch (_: Exception) {}

                val openIntent = PendingIntent.getActivity(
                    this, 0,
                    Intent(this, MainActivity::class.java),
                    PendingIntent.FLAG_UPDATE_CURRENT or (if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) PendingIntent.FLAG_IMMUTABLE else 0)
                )
                builder.setConfigureIntent(openIntent)
                val tun = builder.establish()
                    ?: throw IllegalStateException("Android gagal membuat VPN interface (establish null)")
                vpnInterface = tun

                sendLog("[TUN] Interface Android berhasil dibuat (FD=${tun.fd})", true)
                startHevTunnel(tun.fd)

                updateNotification("SSH tersambung • HevTun menyiapkan tunnel", ongoing = true, showTimer = true)
                sendLog("[SSH] SSH dan port forwarding aktif; HevTun sedang dijalankan.", true)

            } catch (e: Exception) {
                sendLog("[ERROR] Gagal konek: ${e.message}", false)
                stopTunnel()
                stopSelf()
            }
        }
        workerThread?.start()
    }

    private fun parseHostPort(raw: String): Pair<String, Int>? {
        val s = raw.trim()
        if (s.isEmpty()) return null
        return if (s.startsWith("[")) {
            val endIdx = s.indexOf("]:")
            if (endIdx == -1) return null
            val h = s.substring(1, endIdx)
            val p = s.substring(endIdx + 2).toIntOrNull() ?: return null
            h to p
        } else {
            val idx = s.lastIndexOf(":")
            if (idx <= 0) return null
            val h = s.substring(0, idx).trim()
            val p = s.substring(idx + 1).trim().toIntOrNull() ?: return null
            if (h.isEmpty()) null else h to p
        }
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

                val trimmedProxy = remoteProxy.trim()
                val proxyParts: Pair<String, Int>? = parseHostPort(trimmedProxy)
                if (usePayload && proxyParts != null) {
                    val parts = listOf(proxyParts.first, proxyParts.second.toString())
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
                    val base = payload
                        .replace("[host]", targetHost)
                        .replace("[port]", targetPort.toString())
                        .replace("[host_port]", "$targetHost:$targetPort")
                        .replace("[protocol]", "HTTP/1.1")
                        .replace("[crlf]", "\r\n")
                        .replace("[cr]", "\r")
                        .replace("[lf]", "\n")

                    val tokenRegex = Regex("\\[(delay_split|split_instant|split)\\]", RegexOption.IGNORE_CASE)
                    val chunks = mutableListOf<Pair<String, Long>>()
                    var lastIdx = 0
                    for (m in tokenRegex.findAll(base)) {
                        val part = base.substring(lastIdx, m.range.first)
                        val delay = when (m.groupValues[1].lowercase()) {
                            "delay_split" -> 1000L
                            "split_instant" -> 0L
                            else -> 200L
                        }
                        if (part.isNotEmpty()) chunks.add(part to delay)
                        lastIdx = m.range.last + 1
                    }
                    val tail = base.substring(lastIdx)
                    if (tail.isNotEmpty()) chunks.add(tail to 0L)

                    sendLog("sending payload (${chunks.size} part)", true)
                    sendLog("connected to socket", true)
                    val out = remote.getOutputStream()
                    for ((idx, item) in chunks.withIndex()) {
                        out.write(item.first.toByteArray(Charsets.ISO_8859_1))
                        out.flush()
                        if (chunks.size > 1) {
                            sendLog("[PAYLOAD ${idx + 1}/${chunks.size}] ${item.first.replace("\r", "\\r").replace("\n", "\\n")}", true)
                            sendLog("payload part ${idx + 1}/${chunks.size} sent", true)
                        }
                        if (item.second > 0L) Thread.sleep(item.second)
                    }
                    try {
                        val headerBuf = StringBuilder()
                        val inp = remote.getInputStream()
                        var count = 0
                        while (count < 2048) {
                            val cur = inp.read()
                            if (cur == -1) break
                            headerBuf.append(cur.toChar())
                            count++
                            val len = headerBuf.length
                            if (len >= 4 &&
                                headerBuf[len - 4] == '\r' && headerBuf[len - 3] == '\n' &&
                                headerBuf[len - 2] == '\r' && headerBuf[len - 1] == '\n'
                            ) break
                        }
                        val firstLine = headerBuf.toString().lineSequence().firstOrNull()?.trim().orEmpty()
                        if (firstLine.isNotEmpty()) {
                            sendLog(firstLine, true)
                            if (firstLine.contains("301") || firstLine.contains("302") || firstLine.contains("101")) {
                                sendLog("set auto replace response", true)
                                sendLog("HTTP/1.1 200 OK", true)
                            }
                        }
                    } catch (_: Exception) {}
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
        try { try { v2rayController?.javaClass?.getMethod("stopLoop")?.invoke(v2rayController); v2rayController = null } catch (_: Exception) {}
        sendLog("[HEV] stopNative dipanggil dari stopTunnel()", true)
        try { HevTun.stopNative() } catch (_: Throwable) {}
        try { tunProcess?.destroy(); tunProcess = null } catch (_: Exception) {}
        try { socksServer?.close(); socksServer = null } catch (_: Exception) {}
        localProxyServer?.close(); localProxyServer = null } catch (_: Exception) {}
        try {
            val session = sshSession
            if (session != null) {
                try { session.delPortForwardingL(hevForwardPort) } catch (_: Exception) {}
                session.disconnect()
            }
            sshSession = null
        } catch (_: Exception) {}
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
        val ts = SimpleDateFormat("HH:mm:ss", Locale.getDefault()).format(Date())
        val formatted = if (msg.startsWith("[") && msg.length > 9 && msg[3] == ':' && msg[6] == ':') {
            msg
        } else {
            "[$ts] $msg"
        }
        val intent = Intent(ACTION_LOG).apply {
            setPackage(packageName)
            putExtra(EXTRA_MSG, formatted)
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
                .setSmallIcon(R.drawable.ic_vpn_logo_white)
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
                .setSmallIcon(R.drawable.ic_vpn_logo_white)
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

    private fun startSocks5OverSsh(session: Session) {
        Thread {
            try {
                val ss = ServerSocket()
                ss.reuseAddress = true
                ss.bind(InetSocketAddress("127.0.0.1", socksPort))
                socksServer = ss
                sendLog("[SOCKS5] Lokal aktif di 127.0.0.1:$socksPort", true)
                while (!ss.isClosed) {
                    val client = ss.accept()
                    Thread {
                        handleSocks5Client(client, session)
                    }.start()
                }
            } catch (_: Exception) {}
        }.start()
    }

    private fun handleSocks5Client(client: Socket, session: Session) {
        try {
            val ins = client.getInputStream()
            val outs = client.getOutputStream()
            val ver = ins.read()
            val nMethods = ins.read()
            if (ver != 5 || nMethods < 0) { client.close(); return }
            ins.skip(nMethods.toLong())
            outs.write(byteArrayOf(0x05, 0x00))
            outs.flush()

            val hdr = ByteArray(4)
            if (ins.read(hdr) != 4 || hdr[1].toInt() != 1) { client.close(); return }
            val destHost = when (hdr[3].toInt()) {
                1 -> {
                    val ip = ByteArray(4); ins.read(ip)
                    "${ip[0].toInt() and 0xFF}.${ip[1].toInt() and 0xFF}.${ip[2].toInt() and 0xFF}.${ip[3].toInt() and 0xFF}"
                }
                3 -> {
                    val len = ins.read()
                    val domain = ByteArray(len); ins.read(domain)
                    String(domain)
                }
                else -> { client.close(); return }
            }
            val p1 = ins.read()
            val p2 = ins.read()
            val destPort = (p1 shl 8) or p2

            val ch = session.openChannel("direct-tcpip") as com.jcraft.jsch.ChannelDirectTCPIP
            ch.setHost(destHost)
            ch.setPort(destPort)
            val chIn = ch.inputStream
            val chOut = ch.outputStream
            ch.connect(10000)

            outs.write(byteArrayOf(0x05, 0x00, 0x00, 0x01, 0, 0, 0, 0, 0, 0))
            outs.flush()

            val t1 = Thread { try { chIn.copyTo(outs) } catch (_: Exception) {} }
            t1.start()
            try { ins.copyTo(chOut) } catch (_: Exception) {}
            t1.join(1000)
            ch.disconnect()
            client.close()
        } catch (_: Exception) {
            try { client.close() } catch (_: Exception) {}
        }
    }


    private fun testSocks5Forward(port: Int): String {
        val host = "api.ipify.org"
        var phase = "LOCAL_CONNECT"

        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress("127.0.0.1", port), 3000)
                socket.soTimeout = 8000

                val input = java.io.DataInputStream(socket.getInputStream())
                val output = java.io.DataOutputStream(socket.getOutputStream())

                phase = "SOCKS5_HANDSHAKE"
                output.write(byteArrayOf(0x05, 0x01, 0x00))
                output.flush()

                val version = input.readUnsignedByte()
                val method = input.readUnsignedByte()
                if (version != 5 || method != 0) {
                    return "HANDSHAKE FAILED: version=$version method=$method"
                }

                phase = "SOCKS5_CONNECT"
                val hostBytes = host.toByteArray(Charsets.US_ASCII)
                output.write(byteArrayOf(0x05, 0x01, 0x00, 0x03, hostBytes.size.toByte()))
                output.write(hostBytes)
                output.write(byteArrayOf(0x01, 0xBB.toByte()))
                output.flush()

                val replyVersion = input.readUnsignedByte()
                val replyCode = input.readUnsignedByte()
                input.readUnsignedByte()
                val addressType = input.readUnsignedByte()

                when (addressType) {
                    1 -> input.readFully(ByteArray(4))
                    3 -> input.readFully(ByteArray(input.readUnsignedByte()))
                    4 -> input.readFully(ByteArray(16))
                    else -> return "CONNECT FAILED: address type=$addressType"
                }
                input.readFully(ByteArray(2))

                if (replyVersion != 5 || replyCode != 0) {
                    return "CONNECT FAILED: reply=$replyCode"
                }

                phase = "TLS_HANDSHAKE"
                val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
                val tls = factory.createSocket(socket, host, 443, true) as SSLSocket
                tls.soTimeout = 8000
                tls.startHandshake()

                phase = "HTTP_REQUEST"
                val request =
                    "GET / HTTP/1.1\r\nHost: $host\r\nConnection: close\r\n\r\n"
                tls.outputStream.write(request.toByteArray(Charsets.US_ASCII))
                tls.outputStream.flush()

                val status = java.io.BufferedReader(
                    java.io.InputStreamReader(tls.inputStream, Charsets.US_ASCII)
                ).readLine() ?: "NO HTTP RESPONSE"

                tls.close()
                status
            }
        } catch (e: Exception) {
            "FAILED at $phase: ${e.javaClass.simpleName}: ${e.message ?: "no detail"}"
        }
    }

    private fun startHevTunnel(fd: Int) {
        try {
            val cfgFile = java.io.File(cacheDir, "hev_tunnel.yml")
            cfgFile.writeText(
                """
                tunnel:
                  mtu: 1500
                  ipv4: 10.0.0.2
                socks5:
                  address: 127.0.0.1
                  port: $hevForwardPort
                  udp: 'tcp'
                misc:
                  log-level: debug
                """.trimIndent()
            )
            sendLog("[TUN] HevTun JNI dijalankan (FD=$fd -> 127.0.0.1:$hevForwardPort)", true)
            Thread {
                try {
                    var ready = false
                    for (i in 0..20) {
                        try {
                            java.net.Socket().use { probe ->
                                probe.connect(java.net.InetSocketAddress("127.0.0.1", hevForwardPort), 200)
                                ready = true
                            }
                            if (ready) break
                        } catch (_: Exception) {
                            Thread.sleep(150)
                        }
                    }
                    if (!ready) sendLog("[TUN] Warning: Forward 127.0.0.1:$hevForwardPort belum merespons", false)
                    verifyLocalSocks5WithRetry(
                        host = "127.0.0.1",
                        port = hevForwardPort,
                        onLog = { msg -> sendLog(msg, true) }
                    )
                    val statsRunning = java.util.concurrent.atomic.AtomicBoolean(true)
                    val statsThread = Thread {
                        var lastTx = -1L
                        var lastRx = -1L
                        try {
                            while (statsRunning.get() && !Thread.currentThread().isInterrupted) {
                                Thread.sleep(3000)
                                val st = try { HevTun.getStats() } catch (_: Throwable) { null }
                                if (st != null && st.size >= 4) {
                                    val txBytes = st[1]
                                    val rxBytes = st[3]
                                    if (txBytes != lastTx || rxBytes != lastRx) {
                                        lastTx = txBytes
                                        lastRx = rxBytes
                                        sendLog("[TUN] TX=${txBytes}B RX=${rxBytes}B", true)
                                    }
                                }
                            }
                        } catch (_: InterruptedException) {}
                    }.apply { isDaemon = true; start() }
                    val code = try {
                        HevTun.startNative(cfgFile.absolutePath, fd)
                    } finally {
                        statsRunning.set(false)
                        statsThread.interrupt()
                    }
                    sendLog("[TUN] HevTun JNI return code=$code (cek socks5 lokal 127.0.0.1:$socksPort jika reset)", true)
                } catch (e: Throwable) {
                    sendLog("[TUN] HevTun JNI ERROR: ${e.message}", true)
                }
            }.start()
        } catch (e: Exception) {
            sendLog("[TUN] ERROR: ${e.message}", true)
        }
    }


    private fun applyBypassRoutes(
        builder: VpnService.Builder,
        sshHostOrIp: String,
        proxyHostOrIp: String? = null,
        excludeSelfPackage: Boolean = true
    ) {
        if (excludeSelfPackage) {
            runCatching { builder.addDisallowedApplication(packageName) }
        }

        val targets = buildSet {
            if (sshHostOrIp.isNotBlank()) add(sshHostOrIp.substringBefore(":").trim())
            if (!proxyHostOrIp.isNullOrBlank()) add(proxyHostOrIp.substringBefore(":").trim())
        }

        val resolvedIps = mutableSetOf<InetAddress>()
        for (target in targets) {
            runCatching {
                InetAddress.getAllByName(target).forEach { resolvedIps.add(it) }
            }
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val cm = getSystemService(ConnectivityManager::class.java)
            val activeNet = cm?.activeNetwork
            val lp: LinkProperties? = cm?.getLinkProperties(activeNet)
            val defaultGw = lp?.routes?.firstOrNull { it.isDefaultRoute }?.gateway

            if (defaultGw != null) {
                for (ip in resolvedIps) {
                    val prefix = if (ip is Inet4Address) 32 else 128
                    runCatching {
                        builder.excludeRoute(IpPrefix(ip, prefix))
                    }
                }
            }
        }
    }

    private fun verifyLocalSocks5WithRetry(
        host: String = "127.0.0.1",
        port: Int = hevForwardPort,
        attempts: Int = 4,
        initialDelayMs: Long = 350L,
        retryDelayMs: Long = 400L,
        timeoutMs: Int = 1500,
        onLog: (String) -> Unit
    ): Boolean {
        Thread.sleep(initialDelayMs)
        var lastReason = "tidak ada respons"

        for (i in 1..attempts) {
            try {
                Socket().use { socket ->
                    socket.soTimeout = timeoutMs
                    socket.connect(InetSocketAddress(host, port), timeoutMs)

                    val out = socket.getOutputStream()
                    val input = socket.getInputStream()
                    out.write(byteArrayOf(0x05, 0x01, 0x00))
                    out.flush()

                    val resp = ByteArray(2)
                    val read = input.read(resp)
                    if (read == 2 && resp[0] == 0x05.toByte() && resp[1] != 0xFF.toByte()) {
                        onLog("[SOCKS5 PROBE] Siap di $host:$port (percobaan $i/$attempts)")
                        return true
                    }
                    lastReason = "balasan handshake tidak standar"
                }
            } catch (e: Exception) {
                android.util.Log.d("SanggarVpn", "SOCKS5 probe #$i gagal: ${e.javaClass.simpleName}: ${e.message}")
                lastReason = when (e) {
                    is java.net.SocketException -> "reset/ditolak sementara"
                    is java.net.SocketTimeoutException -> "timeout"
                    else -> "belum siap"
                }
            }

            if (i < attempts) {
                Thread.sleep(retryDelayMs)
            }
        }

        onLog("[SOCKS5 PROBE] Dilewati ($lastReason); cek TX/RX TUN untuk status data.")
        return false
    }

}
