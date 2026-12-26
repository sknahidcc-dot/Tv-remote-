package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothDevice
import android.bluetooth.BluetoothHidDevice
import android.bluetooth.BluetoothHidDeviceAppSdpSettings
import android.bluetooth.BluetoothManager
import android.bluetooth.BluetoothProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.ContextCompat
import com.example.data.ConnectionMode
import com.example.data.RemoteKey
import com.example.data.TvDevice
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.Executors

enum class HidProfileStatus {
    INITIALIZING,
    READY,
    UNAVAILABLE
}

class BluetoothHidManager(
    private val context: Context,
    private val onConnectionEvent: (BluetoothEvent) -> Unit
) {
    sealed interface BluetoothEvent {
        data class Connecting(val device: TvDevice) : BluetoothEvent
        data class Connected(val device: TvDevice) : BluetoothEvent
        data class Disconnected(val deviceName: String?) : BluetoothEvent
        data class Error(val message: String) : BluetoothEvent
    }

    private val bluetoothManager = context.getSystemService(Context.BLUETOOTH_SERVICE) as? BluetoothManager
    private val bluetoothAdapter: BluetoothAdapter? = bluetoothManager?.adapter

    private val _isBluetoothEnabled = MutableStateFlow(false)
    val isBluetoothEnabled: StateFlow<Boolean> = _isBluetoothEnabled.asStateFlow()

    private val _hasPermissions = MutableStateFlow(false)
    val hasPermissions: StateFlow<Boolean> = _hasPermissions.asStateFlow()

    private val _hidStatus = MutableStateFlow(HidProfileStatus.INITIALIZING)
    val hidStatus: StateFlow<HidProfileStatus> = _hidStatus.asStateFlow()

    private val _isScanning = MutableStateFlow(false)
    val isScanning: StateFlow<Boolean> = _isScanning.asStateFlow()

    private val _pairedDevices = MutableStateFlow<List<TvDevice>>(emptyList())
    val pairedDevices: StateFlow<List<TvDevice>> = _pairedDevices.asStateFlow()

    private val _discoveredDevices = MutableStateFlow<List<TvDevice>>(emptyList())
    val discoveredDevices: StateFlow<List<TvDevice>> = _discoveredDevices.asStateFlow()

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedBtDevice: BluetoothDevice? = null
    private var isAppRegistered = false
    private var receiverRegistered = false
    private val executor = Executors.newSingleThreadExecutor()

    private val hidReceiver = object : BroadcastReceiver() {
        @SuppressLint("MissingPermission")
        override fun onReceive(ctx: Context, intent: Intent) {
            when (intent.action) {
                BluetoothAdapter.ACTION_STATE_CHANGED -> {
                    val state = intent.getIntExtra(BluetoothAdapter.EXTRA_STATE, BluetoothAdapter.ERROR)
                    _isBluetoothEnabled.value = (state == BluetoothAdapter.STATE_ON)
                    if (state == BluetoothAdapter.STATE_ON) {
                        refreshPermissionsAndState()
                        initHidProfile()
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        _isScanning.value = false
                        connectedBtDevice = null
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isScanning.value = true
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
                BluetoothDevice.ACTION_FOUND -> {
                    if (!hasConnectPermission()) return
                    val device: BluetoothDevice? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
                    } else {
                        @Suppress("DEPRECATION")
                        intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
                    }
                    if (device != null) {
                        val tv = device.toTvDevice(isPaired = device.bondState == BluetoothDevice.BOND_BONDED)
                        val existing = _discoveredDevices.value.toMutableList()
                        if (existing.none { it.address == tv.address }) {
                            existing.add(tv)
                            // Prioritize TV-like names (Minister, Android, Smart, TV) at the top
                            _discoveredDevices.value = existing.sortedByDescending { scoreTvLikelihood(it.name) }
                        }
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    refreshPairedDevices()
                }
            }
        }
    }

    private val hidCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        object : BluetoothHidDevice.Callback() {
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                isAppRegistered = registered
                _hidStatus.value = if (registered) HidProfileStatus.READY else HidProfileStatus.INITIALIZING
            }

            @SuppressLint("MissingPermission")
            override fun onConnectionStateChanged(device: BluetoothDevice, state: Int) {
                val tvDevice = if (hasConnectPermission()) {
                    device.toTvDevice(isPaired = true)
                } else {
                    TvDevice(
                        id = "bt_${device.address}",
                        name = "Minister TV",
                        mode = ConnectionMode.BLUETOOTH,
                        address = device.address,
                        isPaired = true
                    )
                }
                when (state) {
                    BluetoothProfile.STATE_CONNECTING -> {
                        onConnectionEvent(BluetoothEvent.Connecting(tvDevice))
                    }
                    BluetoothProfile.STATE_CONNECTED -> {
                        connectedBtDevice = device
                        onConnectionEvent(BluetoothEvent.Connected(tvDevice))
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        if (connectedBtDevice?.address == device.address) {
                            connectedBtDevice = null
                        }
                        onConnectionEvent(BluetoothEvent.Disconnected(tvDevice.name))
                    }
                }
            }
        }
    } else null

    private val profileListener = object : BluetoothProfile.ServiceListener {
        @SuppressLint("MissingPermission")
        override fun onServiceConnected(profile: Int, proxy: BluetoothProfile) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                profile == BluetoothProfile.HID_DEVICE &&
                proxy is BluetoothHidDevice
            ) {
                hidDevice = proxy
                registerHidApp()
            }
        }

        override fun onServiceDisconnected(profile: Int) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P &&
                profile == BluetoothProfile.HID_DEVICE
            ) {
                hidDevice = null
                isAppRegistered = false
                _hidStatus.value = HidProfileStatus.INITIALIZING
            }
        }
    }

    fun start() {
        registerReceiverIfNeeded()
        refreshPermissionsAndState()
        if (_hasPermissions.value && _isBluetoothEnabled.value) {
            initHidProfile()
        } else if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P || bluetoothAdapter == null) {
            _hidStatus.value = HidProfileStatus.UNAVAILABLE
        }
    }

    fun refreshPermissionsAndState() {
        val granted = hasConnectPermission() && hasScanPermission()
        _hasPermissions.value = granted
        _isBluetoothEnabled.value = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)
        if (granted) {
            refreshPairedDevices()
            if (_isBluetoothEnabled.value && hidDevice == null) {
                initHidProfile()
            }
        }
    }

    fun requiredPermissions(): Array<String> {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            arrayOf(
                Manifest.permission.BLUETOOTH_CONNECT,
                Manifest.permission.BLUETOOTH_SCAN,
                Manifest.permission.BLUETOOTH_ADVERTISE
            )
        } else {
            arrayOf(Manifest.permission.ACCESS_FINE_LOCATION)
        }
    }

    fun hasConnectPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_CONNECT) ==
                PackageManager.PERMISSION_GRANTED
        } else true
    }

    fun hasScanPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            ContextCompat.checkSelfPermission(context, Manifest.permission.BLUETOOTH_SCAN) ==
                PackageManager.PERMISSION_GRANTED
        } else {
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) ==
                PackageManager.PERMISSION_GRANTED
        }
    }

    fun isAdapterSupported(): Boolean = bluetoothAdapter != null

    fun createEnableBluetoothIntent(): Intent = Intent(BluetoothAdapter.ACTION_REQUEST_ENABLE)

    fun createDiscoverableIntent(): Intent {
        return Intent(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE).apply {
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 180)
        }
    }

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) return
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        _pairedDevices.value = bonded
            .map { it.toTvDevice(isPaired = true) }
            .sortedByDescending { scoreTvLikelihood(it.name) }
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val adapter = bluetoothAdapter ?: return
        if (!hasScanPermission() || !hasConnectPermission()) return
        if (!adapter.isEnabled) return
        _discoveredDevices.value = emptyList()
        runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
            adapter.startDiscovery()
        }.onFailure {
            _isScanning.value = false
        }
    }

    @SuppressLint("MissingPermission")
    fun stopDiscovery() {
        val adapter = bluetoothAdapter ?: return
        if (!hasScanPermission()) return
        runCatching {
            if (adapter.isDiscovering) adapter.cancelDiscovery()
        }
        _isScanning.value = false
    }

    private fun initHidProfile() {
        val adapter = bluetoothAdapter ?: run {
            _hidStatus.value = HidProfileStatus.UNAVAILABLE
            return
        }
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            _hidStatus.value = HidProfileStatus.UNAVAILABLE
            return
        }
        if (hidDevice != null) {
            registerHidApp()
            return
        }
        runCatching {
            val ok = adapter.getProfileProxy(context, profileListener, BluetoothProfile.HID_DEVICE)
            if (!ok) _hidStatus.value = HidProfileStatus.UNAVAILABLE
        }.onFailure {
            _hidStatus.value = HidProfileStatus.UNAVAILABLE
        }
    }

    @SuppressLint("MissingPermission")
    private fun registerHidApp() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        if (isAppRegistered) {
            _hidStatus.value = HidProfileStatus.READY
            return
        }
        val hid = hidDevice ?: return
        val callback = hidCallback ?: return
        if (!hasConnectPermission()) return
        val sdp = BluetoothHidDeviceAppSdpSettings(
            "Minister TV Remote",
            "Smart Android TV Keyboard, Touchpad & Remote",
            "Minister",
            BluetoothHidDevice.SUBCLASS1_COMBO,
            HID_REPORT_DESCRIPTOR
        )
        runCatching {
            val submitted = hid.registerApp(sdp, null, null, executor, callback)
            if (!submitted) _hidStatus.value = HidProfileStatus.INITIALIZING
        }.onFailure {
            _hidStatus.value = HidProfileStatus.UNAVAILABLE
        }
    }

    @SuppressLint("MissingPermission")
    fun connect(device: TvDevice) {
        val adapter = bluetoothAdapter ?: run {
            onConnectionEvent(BluetoothEvent.Error("Bluetooth unavailable on this device"))
            return
        }
        if (!hasConnectPermission()) {
            onConnectionEvent(BluetoothEvent.Error("Bluetooth permission missing"))
            return
        }
        if (!adapter.isEnabled) {
            onConnectionEvent(BluetoothEvent.Error("Please enable Bluetooth first"))
            return
        }
        stopDiscovery()

        val btDevice = runCatching { adapter.getRemoteDevice(device.address) }.getOrNull() ?: run {
            onConnectionEvent(BluetoothEvent.Error("Invalid Bluetooth address"))
            return
        }

        if (btDevice.bondState != BluetoothDevice.BOND_BONDED) {
            runCatching { btDevice.createBond() }
            onConnectionEvent(BluetoothEvent.Connecting(device))
            return
        }

        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            onConnectionEvent(BluetoothEvent.Error("Bluetooth HID requires Android 9+"))
            return
        }

        val hid = hidDevice ?: run {
            initHidProfile()
            onConnectionEvent(BluetoothEvent.Error("HID profile initializing, try again in a moment"))
            return
        }

        if (!isAppRegistered) {
            registerHidApp()
        }
        onConnectionEvent(BluetoothEvent.Connecting(device))
        runCatching {
            val started = hid.connect(btDevice)
            if (!started) {
                onConnectionEvent(BluetoothEvent.Error("Could not initiate HID connection"))
            }
        }.onFailure { e ->
            onConnectionEvent(BluetoothEvent.Error(e.message ?: "Bluetooth connection failed"))
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        val device = connectedBtDevice
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P && device != null && hasConnectPermission()) {
            runCatching { hidDevice?.disconnect(device) }
        }
        connectedBtDevice = null
        onConnectionEvent(BluetoothEvent.Disconnected(null))
    }

    @SuppressLint("MissingPermission")
    suspend fun sendKey(key: RemoteKey): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val hid = hidDevice ?: return false
        val device = connectedBtDevice ?: return false
        if (!hasConnectPermission()) return false

        return runCatching {
            if (key.hidUsagePage == 0x0C) {
                val lo = (key.hidUsageId and 0xFF).toByte()
                val hi = ((key.hidUsageId shr 8) and 0xFF).toByte()
                hid.sendReport(device, REPORT_ID_CONSUMER, byteArrayOf(lo, hi))
                delay(45)
                hid.sendReport(device, REPORT_ID_CONSUMER, byteArrayOf(0, 0))
            } else {
                val usage = (key.hidUsageId and 0xFF).toByte()
                hid.sendReport(device, REPORT_ID_KEYBOARD, byteArrayOf(0, 0, usage, 0, 0, 0, 0, 0))
                delay(35)
                hid.sendReport(device, REPORT_ID_KEYBOARD, byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0))
            }
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun sendShortcut(modifier: Byte, keyUsage: Byte): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val hid = hidDevice ?: return false
        val device = connectedBtDevice ?: return false
        if (!hasConnectPermission()) return false
        return runCatching {
            hid.sendReport(device, REPORT_ID_KEYBOARD, byteArrayOf(modifier, 0, keyUsage, 0, 0, 0, 0, 0))
            delay(40)
            hid.sendReport(device, REPORT_ID_KEYBOARD, byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0))
            true
        }.getOrDefault(false)
    }

    @SuppressLint("MissingPermission")
    suspend fun sendText(text: String): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val hid = hidDevice ?: return false
        val device = connectedBtDevice ?: return false
        if (!hasConnectPermission()) return false

        var sentAny = false
        for (ch in text) {
            val mapping = charToHid(ch) ?: continue
            val (modifier, keyCode) = mapping
            runCatching {
                hid.sendReport(device, REPORT_ID_KEYBOARD, byteArrayOf(modifier, 0, keyCode, 0, 0, 0, 0, 0))
                delay(18)
                hid.sendReport(device, REPORT_ID_KEYBOARD, byteArrayOf(0, 0, 0, 0, 0, 0, 0, 0))
                delay(18)
                sentAny = true
            }
        }
        return sentAny
    }

    @SuppressLint("MissingPermission")
    fun sendMouseReport(buttons: Byte, dx: Int, dy: Int, wheel: Int = 0): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return false
        val hid = hidDevice ?: return false
        val device = connectedBtDevice ?: return false
        if (!hasConnectPermission()) return false

        val clampedX = dx.coerceIn(-127, 127).toByte()
        val clampedY = dy.coerceIn(-127, 127).toByte()
        val clampedWheel = wheel.coerceIn(-127, 127).toByte()
        return runCatching {
            hid.sendReport(device, REPORT_ID_MOUSE, byteArrayOf(buttons, clampedX, clampedY, clampedWheel))
        }.getOrDefault(false)
    }

    suspend fun sendMouseClick(rightClick: Boolean = false): Boolean {
        val buttonBit: Byte = if (rightClick) 0x02 else 0x01
        val down = sendMouseReport(buttonBit, 0, 0, 0)
        delay(35)
        sendMouseReport(0, 0, 0, 0)
        return down
    }

    fun release() {
        stopDiscovery()
        if (receiverRegistered) {
            runCatching { context.unregisterReceiver(hidReceiver) }
            receiverRegistered = false
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            runCatching {
                if (isAppRegistered) hidDevice?.unregisterApp()
                hidDevice?.let { bluetoothAdapter?.closeProfileProxy(BluetoothProfile.HID_DEVICE, it) }
            }
        }
        executor.shutdownNow()
    }

    private fun registerReceiverIfNeeded() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction(BluetoothAdapter.ACTION_STATE_CHANGED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_STARTED)
            addAction(BluetoothAdapter.ACTION_DISCOVERY_FINISHED)
            addAction(BluetoothDevice.ACTION_FOUND)
            addAction(BluetoothDevice.ACTION_BOND_STATE_CHANGED)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(hidReceiver, filter, Context.RECEIVER_EXPORTED)
        } else {
            context.registerReceiver(hidReceiver, filter)
        }
        receiverRegistered = true
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.toTvDevice(isPaired: Boolean): TvDevice {
        val safeName = runCatching { name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Bluetooth Device ($address)"
        return TvDevice(
            id = "bt_$address",
            name = safeName,
            mode = ConnectionMode.BLUETOOTH,
            address = address,
            port = 0,
            serviceType = "Bluetooth HID",
            isPaired = isPaired,
            macAddress = address
        )
    }

    private fun scoreTvLikelihood(name: String): Int {
        val lower = name.lowercase()
        return when {
            "minister" in lower -> 100
            "android tv" in lower || "google tv" in lower -> 80
            "smart tv" in lower || " tv" in lower || lower.startsWith("tv") -> 60
            else -> 10
        }
    }

    private fun charToHid(ch: Char): Pair<Byte, Byte>? {
        val shift: Byte = 0x02
        val none: Byte = 0x00
        return when (ch) {
            in 'a'..'z' -> none to (0x04 + (ch - 'a')).toByte()
            in 'A'..'Z' -> shift to (0x04 + (ch - 'A')).toByte()
            in '1'..'9' -> none to (0x1E + (ch - '1')).toByte()
            '0' -> none to 0x27
            ' ' -> none to 0x2C
            '\n' -> none to 0x28
            '\t' -> none to 0x2B
            '-' -> none to 0x2D
            '_' -> shift to 0x2D
            '=' -> none to 0x2E
            '+' -> shift to 0x2E
            '[' -> none to 0x2F
            '{' -> shift to 0x2F
            ']' -> none to 0x30
            '}' -> shift to 0x30
            '\\' -> none to 0x31
            '|' -> shift to 0x31
            ';' -> none to 0x33
            ':' -> shift to 0x33
            '\'' -> none to 0x34
            '"' -> shift to 0x34
            '`' -> none to 0x35
            '~' -> shift to 0x35
            ',' -> none to 0x36
            '<' -> shift to 0x36
            '.' -> none to 0x37
            '>' -> shift to 0x37
            '/' -> none to 0x38
            '?' -> shift to 0x38
            '!' -> shift to 0x1E
            '@' -> shift to 0x1F
            '#' -> shift to 0x20
            '$' -> shift to 0x21
            '%' -> shift to 0x22
            '^' -> shift to 0x23
            '&' -> shift to 0x24
            '*' -> shift to 0x25
            '(' -> shift to 0x26
            ')' -> shift to 0x27
            else -> null
        }
    }

    companion object {
        private const val REPORT_ID_KEYBOARD = 1
        private const val REPORT_ID_CONSUMER = 2
        private const val REPORT_ID_MOUSE = 3

        // Composite USB HID Report Descriptor:
        // Report 1 = Boot Keyboard (8 bytes)
        // Report 2 = Consumer Control (2 bytes - Volume, Mute, Power, Home, Back, Media)
        // Report 3 = Relative Mouse / Touchpad (4 bytes - buttons, dx, dy, wheel)
        private val HID_REPORT_DESCRIPTOR = byteArrayOf(
            // Keyboard
            0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
            0x09.toByte(), 0x06.toByte(), // Usage (Keyboard)
            0xA1.toByte(), 0x01.toByte(), // Collection (Application)
            0x85.toByte(), REPORT_ID_KEYBOARD.toByte(),
            0x05.toByte(), 0x07.toByte(), // Usage Page (Key Codes)
            0x19.toByte(), 0xE0.toByte(), // Usage Min (Left Ctrl)
            0x29.toByte(), 0xE7.toByte(), // Usage Max (Right GUI)
            0x15.toByte(), 0x00.toByte(), // Logical Min (0)
            0x25.toByte(), 0x01.toByte(), // Logical Max (1)
            0x75.toByte(), 0x01.toByte(), // Report Size (1)
            0x95.toByte(), 0x08.toByte(), // Report Count (8)
            0x81.toByte(), 0x02.toByte(), // Input (Data, Var, Abs)
            0x95.toByte(), 0x01.toByte(), // Report Count (1)
            0x75.toByte(), 0x08.toByte(), // Report Size (8)
            0x81.toByte(), 0x01.toByte(), // Input (Const)
            0x95.toByte(), 0x06.toByte(), // Report Count (6)
            0x75.toByte(), 0x08.toByte(), // Report Size (8)
            0x15.toByte(), 0x00.toByte(), // Logical Min (0)
            0x25.toByte(), 0x65.toByte(), // Logical Max (101)
            0x05.toByte(), 0x07.toByte(), // Usage Page (Key Codes)
            0x19.toByte(), 0x00.toByte(), // Usage Min (0)
            0x29.toByte(), 0x65.toByte(), // Usage Max (101)
            0x81.toByte(), 0x00.toByte(), // Input (Data, Array)
            0xC0.toByte(),                // End Collection

            // Consumer Control
            0x05.toByte(), 0x0C.toByte(), // Usage Page (Consumer)
            0x09.toByte(), 0x01.toByte(), // Usage (Consumer Control)
            0xA1.toByte(), 0x01.toByte(), // Collection (Application)
            0x85.toByte(), REPORT_ID_CONSUMER.toByte(),
            0x19.toByte(), 0x00.toByte(), // Usage Min (0)
            0x2A.toByte(), 0xFF.toByte(), 0x03.toByte(), // Usage Max (0x03FF)
            0x15.toByte(), 0x00.toByte(), // Logical Min (0)
            0x26.toByte(), 0xFF.toByte(), 0x03.toByte(), // Logical Max (0x03FF)
            0x75.toByte(), 0x10.toByte(), // Report Size (16)
            0x95.toByte(), 0x01.toByte(), // Report Count (1)
            0x81.toByte(), 0x00.toByte(), // Input (Data, Array)
            0xC0.toByte(),                // End Collection

            // Mouse / Touchpad
            0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
            0x09.toByte(), 0x02.toByte(), // Usage (Mouse)
            0xA1.toByte(), 0x01.toByte(), // Collection (Application)
            0x85.toByte(), REPORT_ID_MOUSE.toByte(),
            0x09.toByte(), 0x01.toByte(), // Usage (Pointer)
            0xA1.toByte(), 0x00.toByte(), // Collection (Physical)
            0x05.toByte(), 0x09.toByte(), // Usage Page (Buttons)
            0x19.toByte(), 0x01.toByte(), // Usage Min (Button 1)
            0x29.toByte(), 0x03.toByte(), // Usage Max (Button 3)
            0x15.toByte(), 0x00.toByte(), // Logical Min (0)
            0x25.toByte(), 0x01.toByte(), // Logical Max (1)
            0x95.toByte(), 0x03.toByte(), // Report Count (3)
            0x75.toByte(), 0x01.toByte(), // Report Size (1)
            0x81.toByte(), 0x02.toByte(), // Input (Data, Var, Abs)
            0x95.toByte(), 0x01.toByte(), // Report Count (1)
            0x75.toByte(), 0x05.toByte(), // Report Size (5) padding
            0x81.toByte(), 0x01.toByte(), // Input (Const)
            0x05.toByte(), 0x01.toByte(), // Usage Page (Generic Desktop)
            0x09.toByte(), 0x30.toByte(), // Usage (X)
            0x09.toByte(), 0x31.toByte(), // Usage (Y)
            0x09.toByte(), 0x38.toByte(), // Usage (Wheel)
            0x15.toByte(), 0x81.toByte(), // Logical Min (-127)
            0x25.toByte(), 0x7F.toByte(), // Logical Max (127)
            0x75.toByte(), 0x08.toByte(), // Report Size (8)
            0x95.toByte(), 0x03.toByte(), // Report Count (3)
            0x81.toByte(), 0x06.toByte(), // Input (Data, Var, Rel)
            0xC0.toByte(),                // End Collection
            0xC0.toByte()                 // End Collection
        )
    }
}
