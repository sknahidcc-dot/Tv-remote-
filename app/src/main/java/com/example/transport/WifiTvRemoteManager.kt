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
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream
import java.io.OutputStream
import java.net.DatagramPacket
import java.net.DatagramSocket
import java.net.Inet4Address
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.NetworkInterface
import java.security.cert.X509Certificate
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
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val nsdManager = context.getSystemService(Context.NSD_SERVICE) as? NsdManager
    private val wifiManager = context.applicationContext.getSystemService(Context.WIFI_SERVICE) as? WifiManager

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<TvDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<TvDevice>> = _discoveredDevices.asStateFlow()

    private val _localIp = MutableStateFlow<String?>(null)
    val localIp: StateFlow<String?> = _localIp.asStateFlow()

    private val activeListeners = mutableListOf<NsdManager.DiscoveryListener>()
    private var multicastLock: WifiManager.MulticastLock? = null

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

    fun startScan() {
        refreshLocalIp()
        val manager = nsdManager ?: run {
            onConnectionEvent(WifiEvent.Error("Network discovery unavailable"))
            return
        }
        stopScan()
        _discoveredDevices.value = emptyList()
        _isScanning.value = true

        runCatching {
            if (multicastLock == null) {
                multicastLock = wifiManager?.createMulticastLock("minister_remote_nsd")?.apply {
                    setReferenceCounted(false)
                }
            }
            multicastLock?.acquire()
        }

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
                                val port = if (resolved.serviceType.contains("androidtvremote2")) {
                                    AndroidTvRemoteProtocol.REMOTE_PORT
                                } else {
                                    AndroidTvRemoteProtocol.REMOTE_PORT
                                }
                                val friendlyName = resolved.serviceName
                                    .replace("\\032", " ")
                                    .replace(Regex("-[a-f0-9]{16,}"), "")
                                    .trim()
                                    .ifEmpty { "Smart Android TV" }
                                val badge = when {
                                    resolved.serviceType.contains("androidtvremote2") -> "Android TV v2"
                                    resolved.serviceType.contains("androidtvremote") -> "Android TV"
                                    else -> "Google Cast TV"
                                }
                                val device = TvDevice(
                                    id = "wifi_$hostIp",
                                    name = friendlyName,
                                    mode = ConnectionMode.WIFI,
                                    address = hostIp,
                                    port = port,
                                    serviceType = badge
                                )
                                val current = _discoveredDevices.value.toMutableList()
                                val existingIdx = current.indexOfFirst { it.address == hostIp }
                                if (existingIdx >= 0) {
                                    // Prefer androidtvremote2 label over googlecast
                                    if (badge == "Android TV v2") current[existingIdx] = device
                                } else {
                                    current.add(device)
                                }
                                _discoveredDevices.value = current.sortedByDescending {
                                    val n = it.name.lowercase()
                                    when {
                                        "minister" in n -> 100
                                        it.serviceType == "Android TV v2" -> 80
                                        else -> 40
                                    }
                                }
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

    fun stopScan() {
        val manager = nsdManager
        activeListeners.forEach { listener ->
            runCatching { manager?.stopServiceDiscovery(listener) }
        }
        activeListeners.clear()
        runCatching {
            if (multicastLock?.isHeld == true) multicastLock?.release()
        }
        _isScanning.value = false
    }

    fun connect(device: TvDevice) {
        stopScan()
        disconnectInternal()
        onConnectionEvent(WifiEvent.Connecting(device))

        scope.launch {
            // 1. Try connecting directly to the control port (succeeds if already paired!)
            val directOk = tryOpenRemoteSession(device)
            if (directOk) return@launch

            // 2. Otherwise initiate Android TV Remote v2 TLS pairing on port 6467
            startPairingSession(device)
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

            // Wait for server configure or send ours immediately
            val firstMsg = AndroidTvRemoteProtocol.readFramedMessage(input)
                ?: throw IllegalStateException("Closed before configure")
            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildRemoteConfigure())
            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildRemoteSetActive())

            // Verify connection stays open after setActive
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

            // Handshake: PairingRequest -> Ack -> Options -> OptionsAck -> Configuration -> Ack
            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildPairingRequest())
            AndroidTvRemoteProtocol.readFramedMessage(input) ?: error("TV rejected pairing request")

            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildPairingOptions())
            AndroidTvRemoteProtocol.readFramedMessage(input) ?: error("TV rejected pairing options")

            AndroidTvRemoteProtocol.writeFramedMessage(out, AndroidTvRemoteProtocol.buildPairingConfiguration())
            AndroidTvRemoteProtocol.readFramedMessage(input) ?: error("TV rejected pairing configuration")

            pairingSocket = ssl
            pairingOut = out
            pairingIn = input
            pairingServerCert = serverCert
            pairingDevice = device

            onConnectionEvent(WifiEvent.PairingRequired(device))
        }.onFailure { e ->
            closePairingSocket()
            val msg = e.message?.takeIf { it.isNotBlank() }
                ?: "Could not reach TV at ${device.address}. Ensure TV is on the same Wi-Fi."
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
            onConnectionEvent(WifiEvent.PairingRequired(device, "Enter 6 hex characters (0-9, A-F)"))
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
                    ?: error("Pairing code rejected by TV")
                val fields = AndroidTvRemoteProtocol.decodeFields(ack)
                val status = fields.firstOrNull { it.fieldNumber == 2 }?.varint ?: 0
                if (status != 200L) {
                    error("Incorrect pairing code (status $status)")
                }
                closePairingSocket()

                // Now open the real remote control session on port 6466!
                val remoteOk = tryOpenRemoteSession(device)
                if (!remoteOk) {
                    onConnectionEvent(WifiEvent.Error("Paired, but remote port ${device.port} did not respond"))
                }
            }.onFailure { e ->
                onConnectionEvent(
                    WifiEvent.PairingRequired(
                        device = device,
                        errorMessage = e.message ?: "Pairing failed"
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
