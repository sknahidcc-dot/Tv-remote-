package com.example.transport

import android.content.Context
import android.net.nsd.NsdManager
import android.net.nsd.NsdServiceInfo
import android.net.wifi.WifiManager
import com.example.data.ConnectionMode
import com.example.data.RemoteKey
import com.example.data.TvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.HttpURLConnection
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.net.Socket
import java.net.URL
import java.security.cert.X509Certificate
import java.util.concurrent.atomic.AtomicInteger
import javax.net.ssl.SSLSocket

class WifiTvRemoteManager(
    private val context: Context,
    private val onConnectionEvent: (WifiEvent) -> Unit
) {
    sealed interface WifiEvent {
        data class Connecting(val device: TvDevice) : WifiEvent
        data class PairingRequired(val device: TvDevice, val errorMessage: String? = null) : WifiEvent
        data class Connected(val device: TvDevice, val detail: String) : WifiEvent
        data class Disconnected(val deviceName: String?) : WifiEvent
        data class Error(val message: String) : WifiEvent
        data class Diagnostic(val message: String) : WifiEvent
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _scanProgress = MutableStateFlow(0f)
    val scanProgress: StateFlow<Float> = _scanProgress.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<TvDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<TvDevice>> = _discoveredDevices.asStateFlow()

    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    private val _lastDiagnostic = MutableStateFlow<String?>(null)
    val lastDiagnostic: StateFlow<String?> = _lastDiagnostic.asStateFlow()

    private val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var multicastLock: WifiManager.MulticastLock? = null
    private var scanJob: Job? = null

    private var remoteSocket: SSLSocket? = null
    private var remoteOut: OutputStream? = null
    private var remoteIn: InputStream? = null
    private var readerJob: Job? = null

    private var pairingSocket: SSLSocket? = null
    private var pairingOut: OutputStream? = null
    private var pairingIn: InputStream? = null
    private var pairingServerCert: X509Certificate? = null
    private var pairingDevice: TvDevice? = null
    private var connectedDevice: TvDevice? = null

    private val tlsCredentials by lazy { AndroidTvRemoteProtocol.loadOrCreateTlsCredentials(context) }

    fun refreshLocalIp() {
        _localIp.value = findLocalIpv4()
    }

    fun clearDiagnostic() {
        _lastDiagnostic.value = null
    }

    /**
     * Triple-layer real TV discovery:
     * 1. Android NSD (mDNS) for _androidtvremote2._tcp., _androidtvremote._tcp., _googlecast._tcp.
     * 2. SSDP UPnP multicast (239.255.255.250:1900) for DLNA/Smart TVs
     * 3. Fast parallel /24 subnet port scan checking 6466, 6467, 8008, 5555, 8121, 25123
     */
    fun startScan() {
        refreshLocalIp()
        stopScan()
        _discoveredDevices.value = emptyList()
        _lastDiagnostic.value = null
        _scanProgress.value = 0.02f
        _isScanning.value = true

        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("minister_remote_nsd")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.acquire()
        }

        // Layer 1: NSD (mDNS)
        startNsdDiscovery()

        // Layer 2 & 3: SSDP + Fast parallel /24 subnet scanner
        scanJob = scope.launch {
            val ssdpJob = launch { runSsdpDiscovery() }
            val subnetJob = launch { runSubnetScan() }
            ssdpJob.join()
            subnetJob.join()

            // Stop NSD after subnet + SSDP wrap up
            stopNsdOnly()
            _scanProgress.value = 1f
            _isScanning.value = false

            if (_discoveredDevices.value.isEmpty()) {
                val msg = if (_localIp.value == null) {
                    "ফোন Wi-Fi নেটওয়ার্কে কানেক্ট করা নেই। ফোন ও টিভি একই Wi-Fi-তে কানেক্ট করুন।"
                } else {
                    "কোনো Smart TV পাওয়া যায়নি। ফোন ও টিভি একই Wi-Fi-তে (Guest Wi-Fi ছাড়া) চালু আছে কি না দেখুন, অথবা টিভির IP ম্যানুয়ালি টেস্ট করুন।"
                }
                _lastDiagnostic.value = msg
            }
        }
    }

    private fun startNsdDiscovery() {
        val manager = nsdManager ?: return
        val serviceTypes = listOf(
            "_androidtvremote2._tcp.",
            "_androidtvremote._tcp.",
            "_googlecast._tcp."
        )

        serviceTypes.forEach { serviceType ->
            val listener = object : NsdManager.DiscoveryListener {
                override fun onDiscoveryStarted(regType: String) = Unit
                override fun onDiscoveryStopped(serviceType: String) = Unit
                override fun onStartDiscoveryFailed(serviceType: String, errorCode: Int) {
                    runCatching { manager.stopServiceDiscovery(this) }
                }
                override fun onStopDiscoveryFailed(serviceType: String, errorCode: Int) = Unit

                override fun onServiceFound(service: NsdServiceInfo) {
                    @Suppress("DEPRECATION")
                    runCatching {
                        manager.resolveService(service, object : NsdManager.ResolveListener {
                            override fun onResolveFailed(serviceInfo: NsdServiceInfo, errorCode: Int) = Unit
                            override fun onServiceResolved(resolved: NsdServiceInfo) {
                                @Suppress("DEPRECATION")
                                val hostIp = resolved.host?.hostAddress ?: return
                                val friendlyName = resolved.serviceName
                                    .replace("\\032", " ")
                                    .replace(Regex("-[a-f0-9]{16,}"), "")
                                    .trim()
                                    .ifEmpty { "Smart Android TV" }
                                val isV2 = resolved.serviceType.contains("androidtvremote2")
                                val badge = when {
                                    isV2 -> "Android TV v2"
                                    resolved.serviceType.contains("androidtvremote") -> "Android TV"
                                    else -> "Google Cast TV"
                                }
                                upsertDiscoveredDevice(
                                    TvDevice(
                                        id = "wifi_$hostIp",
                                        name = friendlyName,
                                        mode = ConnectionMode.WIFI,
                                        address = hostIp,
                                        port = AndroidTvRemoteProtocol.REMOTE_PORT,
                                        serviceType = badge,
                                        openPorts = if (isV2) listOf(6466, 6467) else listOf(8008),
                                        isTvLikely = true,
                                        supportsRemoteV2 = isV2
                                    )
                                )
                            }
                        })
                    }
                }

                override fun onServiceLost(service: NsdServiceInfo) = Unit
            }

            runCatching {
                manager.discoverServices(serviceType, NsdManager.PROTOCOL_DNS_SD, listener)
                activeListeners.add(listener)
            }
        }
    }

    private suspend fun runSsdpDiscovery() = withContext(Dispatchers.IO) {
        val searchTargets = listOf(
            "urn:dial-multiscreen-org:service:dial:1",
            "ssdp:all"
        )
        runCatching {
            DatagramSocket().use { socket ->
                socket.soTimeout = 1800
                socket.broadcast = true
                val multicastAddr = InetAddress.getByName("239.255.255.250")
                searchTargets.forEach { st ->
                    val query = (
                        "M-SEARCH * HTTP/1.1\r\n" +
                            "HOST: 239.255.255.250:1900\r\n" +
                            "MAN: \"ssdp:discover\"\r\n" +
                            "MX: 1\r\n" +
                            "ST: $st\r\n\r\n"
                        ).toByteArray(Charsets.US_ASCII)
                    socket.send(DatagramPacket(query, query.size, multicastAddr, 1900))
                }
                val buf = ByteArray(2048)
                val endTime = System.currentTimeMillis() + 2600L
                val seenIps = mutableSetOf<String>()
                while (isActive && System.currentTimeMillis() < endTime) {
                    val packet = DatagramPacket(buf, buf.size)
                    try {
                        socket.receive(packet)
                        val ip = packet.address.hostAddress ?: continue
                        if (!seenIps.add(ip) || ip == _localIp.value) continue
                        val text = String(packet.data, 0, packet.length, Charsets.UTF_8).lowercase()
                        if ("tv" in text || "dial" in text || "cast" in text ||
                            "android" in text || "eshare" in text || "minister" in text ||
                            "mediarenderer" in text || "sony" in text || "lg" in text || "samsung" in text
                        ) {
                            launch { probeSingleHost(ip, fromSsdp = true) }
                        }
                    } catch (_: Exception) {
                        break
                    }
                }
            }
        }
    }

    private suspend fun runSubnetScan() = withContext(Dispatchers.IO) {
        val local = _localIp.value ?: return@withContext
        val prefix = local.substringBeforeLast('.', "")
        if (prefix.isBlank()) return@withContext

        val semaphore = Semaphore(32)
        val completed = AtomicInteger(0)
        val total = 254

        val jobs = (1..total).map { host ->
            val ip = "$prefix.$host"
            async {
                if (!isActive || ip == local) {
                    completed.incrementAndGet()
                    return@async
                }
                semaphore.withPermit {
                    if (!isActive) return@withPermit
                    // Ultra-fast primary probe on Android TV / Cast / EShare / ADB ports
                    val hasRemote = isPortOpen(ip, 6466, 260) || isPortOpen(ip, 6467, 260)
                    if (hasRemote) {
                        probeSingleHost(ip, fromSsdp = false)
                    } else if (isPortOpen(ip, 8008, 220)) {
                        probeSingleHost(ip, fromSsdp = false)
                    } else if (isPortOpen(ip, 8121, 200) || isPortOpen(ip, 25123, 200)) {
                        probeSingleHost(ip, fromSsdp = false)
                    } else if (isPortOpen(ip, 5555, 180)) {
                        probeSingleHost(ip, fromSsdp = false)
                    }
                    val done = completed.incrementAndGet()
                    if (done % 6 == 0 || done == total) {
                        _scanProgress.value = (done.toFloat() / total.toFloat()).coerceIn(0.05f, 0.99f)
                    }
                }
            }
        }
        jobs.awaitAll()
    }

    fun probeIpAddress(ip: String) {
        val cleanIp = ip.trim()
        val ipRegex = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
        if (!ipRegex.matches(cleanIp)) {
            _lastDiagnostic.value = "সঠিক IP অ্যাড্রেস লিখুন (যেমন 192.168.0.105)।"
            return
        }
        scope.launch {
            _lastDiagnostic.value = "$cleanIp পরীক্ষা করা হচ্ছে..."
            val device = probeSingleHost(cleanIp, fromSsdp = true)
            if (device == null) {
                val msg = "$cleanIp-তে কোনো Smart TV পাওয়া যায়নি। নিশ্চিত করুন ফোন ও টিভি একই Wi-Fi-তে আছে এবং IP ঠিক আছে।"
                _lastDiagnostic.value = msg
                onConnectionEvent(WifiEvent.Diagnostic(msg))
            } else {
                val msg = if (device.supportsRemoteV2) {
                    "${device.name} পাওয়া গেছে! Android TV Remote v2 (পোর্ট 6466/6467) চালু আছে — এখন Connect চাপুন।"
                } else {
                    "${device.name} পাওয়া গেছে (খোলা পোর্ট: ${device.openPorts.joinToString()})। তবে Google Android TV Remote v2 (পোর্ট 6466/6467) বন্ধ আছে — Bluetooth মোড অথবা টিভির নিজস্ব Remote সার্ভিস চেক করুন।"
                }
                _lastDiagnostic.value = msg
                onConnectionEvent(WifiEvent.Diagnostic(msg))
            }
        }
    }

    private suspend fun probeSingleHost(ip: String, fromSsdp: Boolean): TvDevice? = withContext(Dispatchers.IO) {
        val openPorts = mutableListOf<Int>()
        val candidatePorts = listOf(6466, 6467, 8008, 8009, 5555, 8121, 25123)
        candidatePorts.forEach { port ->
            if (isPortOpen(ip, port, 320)) openPorts.add(port)
        }
        if (openPorts.isEmpty() && !fromSsdp) return@withContext null

        val supportsRemote = 6466 in openPorts || 6467 in openPorts
        val castName = if (8008 in openPorts) fetchEurekaFriendlyName(ip) else null
        val friendlyName = castName?.takeIf { it.isNotBlank() }
            ?: if (supportsRemote) "Smart Android TV ($ip)"
            else if (8121 in openPorts || 25123 in openPorts) "Smart TV • EShare ($ip)"
            else if (5555 in openPorts) "Android TV • ADB ($ip)"
            else "Smart TV ($ip)"

        val badge = when {
            supportsRemote -> "Android TV v2"
            8008 in openPorts || 8009 in openPorts -> "Cast Only"
            8121 in openPorts || 25123 in openPorts -> "EShare TV"
            5555 in openPorts -> "ADB 5555"
            else -> "Smart TV"
        }

        val device = TvDevice(
            id = "wifi_$ip",
            name = friendlyName,
            mode = ConnectionMode.WIFI,
            address = ip,
            port = if (supportsRemote) AndroidTvRemoteProtocol.REMOTE_PORT else (openPorts.firstOrNull() ?: 6466),
            serviceType = badge,
            openPorts = openPorts,
            isTvLikely = true,
            supportsRemoteV2 = supportsRemote
        )
        upsertDiscoveredDevice(device)
        device
    }

    private fun fetchEurekaFriendlyName(ip: String): String? {
        return runCatching {
            val conn = (URL("http://$ip:8008/setup/eureka_info").openConnection() as HttpURLConnection).apply {
                connectTimeout = 900
                readTimeout = 900
                requestMethod = "GET"
            }
            if (conn.responseCode in 200..299) {
                val body = BufferedReader(InputStreamReader(conn.inputStream)).use { it.readText() }
                conn.disconnect()
                val json = JSONObject(body)
                json.optString("name").takeIf { it.isNotBlank() }
            } else {
                conn.disconnect()
                null
            }
        }.getOrNull()
    }

    private fun isPortOpen(ip: String, port: Int, timeoutMs: Int): Boolean {
        return try {
            Socket().use { socket ->
                socket.connect(InetSocketAddress(ip, port), timeoutMs)
                true
            }
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    private fun upsertDiscoveredDevice(device: TvDevice) {
        val current = _discoveredDevices.value.toMutableList()
        val idx = current.indexOfFirst { it.address == device.address }
        if (idx >= 0) {
            val old = current[idx]
            val mergedPorts = (old.openPorts + device.openPorts).distinct().sorted()
            val betterName = when {
                !device.name.startsWith("Smart") && old.name.startsWith("Smart") -> device.name
                old.name.isBlank() -> device.name
                else -> old.name
            }
            val supportsV2 = old.supportsRemoteV2 || device.supportsRemoteV2
            val betterBadge = if (supportsV2) "Android TV v2" else device.serviceType.ifBlank { old.serviceType }
            current[idx] = old.copy(
                name = betterName,
                serviceType = betterBadge,
                openPorts = mergedPorts,
                supportsRemoteV2 = supportsV2,
                port = if (supportsV2) AndroidTvRemoteProtocol.REMOTE_PORT else old.port
            )
        } else {
            current.add(device)
        }
        _discoveredDevices.value = current.sortedWith(
            compareByDescending<TvDevice> {
                val n = it.name.lowercase()
                when {
                    "minister" in n -> 200
                    it.supportsRemoteV2 -> 120
                    8008 in it.openPorts -> 70
                    else -> 20
                }
            }.thenBy { it.name.lowercase() }
        )
    }

    fun stopScan() {
        scanJob?.cancel()
        scanJob = null
        stopNsdOnly()
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        _isScanning.value = false
        _scanProgress.value = 0f
    }

    private fun stopNsdOnly() {
        val manager = nsdManager
        activeListeners.forEach { listener ->
            runCatching { manager?.stopServiceDiscovery(listener) }
        }
        activeListeners.clear()
    }

    fun connect(device: TvDevice) {
        stopScan()
        disconnectInternal()
        _lastDiagnostic.value = null
        onConnectionEvent(WifiEvent.Connecting(device))

        scope.launch {
            // Fast check if Android TV Remote v2 ports are actually reachable
            val has6466 = isPortOpen(device.address, device.port, 1200)
            val has6467 = isPortOpen(device.address, AndroidTvRemoteProtocol.PAIRING_PORT, 1200)

            if (!has6466 && !has6467) {
                val probed = probeSingleHost(device.address, fromSsdp = false)
                val msg = when {
                    probed != null && (8121 in probed.openPorts || 25123 in probed.openPorts) ->
                        "এই টিভিতে Google Android TV Remote (পোর্ট 6466/6467) নেই — এটি EShare/সাধারণ AOSP Smart TV (পোর্ট ${probed.openPorts.joinToString()})। Bluetooth মোড দিয়ে কানেক্ট করুন।"
                    probed != null && 8008 in probed.openPorts ->
                        "টিভিটি Wi-Fi-তে পাওয়া গেছে (Cast চালু), কিন্তু Android TV Remote Service (পোর্ট 6466/6467) বন্ধ আছে। টিভির Settings → Apps → Android TV Remote Service চালু/আপডেট করুন অথবা Bluetooth ব্যবহার করুন।"
                    else ->
                        "${device.address}-এ টিভির সাথে সংযোগ হয়নি। নিশ্চিত করুন ফোন ও টিভি একই Wi-Fi নেটওয়ার্কে আছে এবং IP ঠিক আছে।"
                }
                _lastDiagnostic.value = msg
                onConnectionEvent(WifiEvent.Error(msg))
                return@launch
            }

            // 1. Try connecting directly to the control port (succeeds if already paired!)
            if (has6466) {
                val directOk = tryOpenRemoteSession(device)
                if (directOk) return@launch
            }

            // 2. Otherwise initiate Android TV Remote v2 TLS pairing on port 6467
            if (has6467) {
                startPairingSession(device)
            } else {
                val msg = "${device.address}-এর পেয়ারিং পোর্ট (6467) বন্ধ আছে। টিভির Settings → Apps → Android TV Remote Service রিস্টার্ট করুন।"
                _lastDiagnostic.value = msg
                onConnectionEvent(WifiEvent.Error(msg))
            }
        }
    }

    private fun tryOpenRemoteSession(device: TvDevice): Boolean {
        return runCatching {
            val ssl = tlsCredentials.sslContext.socketFactory.createSocket() as SSLSocket
            ssl.connect(InetSocketAddress(device.address, device.port), 3000)
            ssl.soTimeout = 10000
            ssl.startHandshake()

            val out = ssl.outputStream
            val input = ssl.inputStream

            val firstMsg = AndroidTvRemoteProtocol.readFramedMessage(input)
                ?: throw IllegalStateException("Closed before configure")
            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildRemoteConfigure())
            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildRemoteSetActive())

            val secondMsg = runCatching { AndroidTvRemoteProtocol.readFramedMessage(input) }.getOrNull()
            if (secondMsg == null && firstMsg.isEmpty()) {
                ssl.close()
                return false
            }

            remoteSocket = ssl
            remoteOut = out
            remoteIn = input
            connectedDevice = device

            onConnectionEvent(WifiEvent.Connected(device, "Wi-Fi • ${device.address}:${device.port}"))
            startHeartbeatLoop(ssl, input, out, device.name)
            true
        }.getOrElse {
            false
        }
    }

    private fun startPairingSession(device: TvDevice) {
        runCatching {
            val ssl = tlsCredentials.sslContext.socketFactory.createSocket() as SSLSocket
            ssl.connect(InetSocketAddress(device.address, AndroidTvRemoteProtocol.PAIRING_PORT), 4000)
            ssl.soTimeout = 15000
            ssl.startHandshake()

            val serverCert = ssl.session.peerCertificates.firstOrNull() as? X509Certificate
                ?: throw IllegalStateException("Missing TV certificate")
            val out = ssl.outputStream
            val input = ssl.inputStream

            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildPairingRequest())
            AndroidTvRemoteProtocol.readFramedMessage(input) ?: error("টিভি পেয়ারিং রিকোয়েস্ট গ্রহণ করেনি।")

            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildPairingOptions())
            AndroidTvRemoteProtocol.readFramedMessage(input) ?: error("টিভি পেয়ারিং অপশন গ্রহণ করেনি।")

            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildPairingConfiguration())
            AndroidTvRemoteProtocol.readFramedMessage(input) ?: error("টিভি পেয়ারিং কনফিগারেশন গ্রহণ করেনি।")

            pairingSocket = ssl
            pairingOut = out
            pairingIn = input
            pairingServerCert = serverCert
            pairingDevice = device

            onConnectionEvent(WifiEvent.PairingRequired(device))
        }.onFailure { e ->
            closePairingSocket()
            val msg = e.message?.takeIf { it.isNotBlank() }
                ?: "${device.address}-এ পেয়ারিং শুরু করা যায়নি।"
            _lastDiagnostic.value = msg
            onConnectionEvent(WifiEvent.Error(msg))
        }
    }

    fun submitPairingPin(pin: String) {
        val device = pairingDevice ?: return
        val out = pairingOut ?: return
        val input = pairingIn ?: return
        val serverCert = pairingServerCert ?: return

        val cleaned = pin.trim().uppercase()
        if (!cleaned.matches(Regex("^[0-9A-F]{6}$"))) {
            onConnectionEvent(WifiEvent.PairingRequired(device, "টিভির স্ক্রিনের ৬ অক্ষরের কোড দিন (0-9, A-F)"))
            return
        }

        scope.launch {
            runCatching {
                val secretMsg = AndroidTvRemoteProtocol.buildPairingSecret(
                    clientCert = tlsCredentials.clientCertificate,
                    serverCert = serverCert,
                    hexPin = cleaned
                )
                AndroidTvRemoteProtocol.writeFramedMessage(out, secretMsg)
                val ack = AndroidTvRemoteProtocol.readFramedMessage(input)
                    ?: error("টিভি কোডটি গ্রহণ করেনি")
                val fields = AndroidTvRemoteProtocol.decodeFields(ack)
                val status = fields.firstOrNull { it.fieldNumber == 2 }?.varint ?: 0
                if (status != 200L) {
                    error("ভুল পেয়ারিং কোড (status $status)")
                }
                closePairingSocket()

                val remoteOk = tryOpenRemoteSession(device)
                if (!remoteOk) {
                    val msg = "পেয়ারিং সফল, তবে পোর্ট ${device.port}-এ কানেক্ট হয়নি। আরেকবার Connect চাপুন।"
                    _lastDiagnostic.value = msg
                    onConnectionEvent(WifiEvent.Error(msg))
                }
            }.onFailure { e ->
                onConnectionEvent(
                    WifiEvent.PairingRequired(
                        device = device,
                        errorMessage = e.message ?: "পেয়ারিং ব্যর্থ হয়েছে"
                    )
                )
            }
        }
    }

    fun cancelPairing() {
        closePairingSocket()
        onConnectionEvent(WifiEvent.Disconnected(null))
    }

    private fun startHeartbeatLoop(
        ssl: SSLSocket,
        input: InputStream,
        out: OutputStream,
        deviceName: String
    ) {
        readerJob?.cancel()
        readerJob = scope.launch {
            try {
                ssl.soTimeout = 0
                while (isActive && !ssl.isClosed) {
                    val frame = AndroidTvRemoteProtocol.readFramedMessage(input) ?: break
                    val fields = AndroidTvRemoteProtocol.decodeFields(frame)
                    val pingField = fields.firstOrNull { it.fieldNumber == 8 }
                    if (pingField != null) {
                        val pingSub = AndroidTvRemoteProtocol.decodeFields(pingField.bytes)
                        val pingVal = pingSub.firstOrNull { it.fieldNumber == 1 }?.varint?.toInt() ?: 0
                        AndroidTvRemoteProtocol.writeFramedMessage(
                            out,
                            AndroidTvRemoteProtocol.buildRemotePingResponse(pingVal)
                        )
                    }
                }
            } catch (_: Exception) {
                // Socket closed
            } finally {
                if (remoteSocket === ssl) {
                    disconnectInternal()
                    onConnectionEvent(WifiEvent.Disconnected(deviceName))
                }
            }
        }
    }

    suspend fun sendKey(key: RemoteKey): Boolean = withContext(Dispatchers.IO) {
        val out = remoteOut ?: return@withContext false
        runCatching {
            val payload = AndroidTvRemoteProtocol.buildRemoteKeyInject(key.androidKeyCode, direction = 3)
            AndroidTvRemoteProtocol.writeFramedMessage(out, payload)
            true
        }.getOrDefault(false)
    }

    suspend fun sendAppLaunch(deepLink: String): Boolean = withContext(Dispatchers.IO) {
        val out = remoteOut ?: return@withContext false
        runCatching {
            val payload = AndroidTvRemoteProtocol.buildRemoteAppLaunch(deepLink)
            AndroidTvRemoteProtocol.writeFramedMessage(out, payload)
            true
        }.getOrDefault(false)
    }

    suspend fun sendText(text: String): Boolean = withContext(Dispatchers.IO) {
        val out = remoteOut ?: return@withContext false
        runCatching {
            val payload = AndroidTvRemoteProtocol.buildRemoteImeBatchEdit(text)
            AndroidTvRemoteProtocol.writeFramedMessage(out, payload)
            true
        }.getOrDefault(false)
    }

    suspend fun sendWakeOnLan(macAddress: String): Boolean = withContext(Dispatchers.IO) {
        val cleanHex = macAddress.replace(Regex("[^0-9A-Fa-f]"), "")
        if (cleanHex.length != 12) return@withContext false
        runCatching {
            val macBytes = ByteArray(6) { i ->
                cleanHex.substring(i * 2, i * 2 + 2).toInt(16).toByte()
            }
            val packetBytes = ByteArray(6 + 16 * 6)
            for (i in 0 until 6) packetBytes[i] = 0xFF.toByte()
            for (i in 1..16) System.arraycopy(macBytes, 0, packetBytes, i * 6, 6)

            val address = InetAddress.getByName("255.255.255.255")
            DatagramSocket().use { socket ->
                socket.broadcast = true
                socket.send(DatagramPacket(packetBytes, packetBytes.size, address, 9))
            }
            true
        }.getOrDefault(false)
    }

    fun disconnect() {
        val name = connectedDevice?.name
        disconnectInternal()
        onConnectionEvent(WifiEvent.Disconnected(name))
    }

    private fun disconnectInternal() {
        readerJob?.cancel()
        readerJob = null
        closePairingSocket()
        runCatching { remoteSocket?.close() }
        remoteSocket = null
        remoteOut = null
        remoteIn = null
        connectedDevice = null
    }

    private fun closePairingSocket() {
        runCatching { pairingSocket?.close() }
        pairingSocket = null
        pairingOut = null
        pairingIn = null
        pairingServerCert = null
        pairingDevice = null
    }

    fun release() {
        stopScan()
        disconnectInternal()
    }

    private fun findLocalIpv4(): String? {
        return runCatching {
            NetworkInterface.getNetworkInterfaces()?.toList()
                ?.flatMap { it.inetAddresses.toList() }
                ?.firstOrNull { addr ->
                    !addr.isLoopbackAddress && addr is Inet4Address && addr.isSiteLocalAddress
                }
                ?.hostAddress
        }.getOrNull()
    }
}
