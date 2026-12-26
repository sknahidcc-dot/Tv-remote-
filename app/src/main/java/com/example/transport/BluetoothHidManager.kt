package com.example.transport

import android.Manifest
import android.annotation.SuppressLint
import android.bluetooth.BluetoothAdapter
import android.bluetooth.BluetoothClass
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
import android.provider.Settings
import androidx.core.content.ContextCompat
import com.example.data.ConnectionMode
import com.example.data.RemoteKey
import com.example.data.TvDevice
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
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
        data class StatusMessage(val message: String) : BluetoothEvent
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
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

    private val _lastError = MutableStateFlow<String?>(null)
    val lastError: StateFlow<String?> = _lastError.asStateFlow()

    private var hidDevice: BluetoothHidDevice? = null
    private var connectedBtDevice: BluetoothDevice? = null
    private var pendingConnectDevice: BluetoothDevice? = null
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
                        _lastError.value = null
                        refreshPermissionsAndState()
                        initHidProfile()
                    } else if (state == BluetoothAdapter.STATE_OFF) {
                        _isScanning.value = false
                        connectedBtDevice = null
                        pendingConnectDevice = null
                    }
                }
                BluetoothAdapter.ACTION_DISCOVERY_STARTED -> {
                    _isScanning.value = true
                    _lastError.value = null
                }
                BluetoothAdapter.ACTION_DISCOVERY_FINISHED -> {
                    _isScanning.value = false
                }
                BluetoothDevice.ACTION_FOUND -> {
                    if (!hasConnectPermission()) return
                    val device = getParcelableDevice(intent) ?: return
                    val tv = device.toTvDevice(isPaired = device.bondState == BluetoothDevice.BOND_BONDED)
                    val existing = _discoveredDevices.value.toMutableList()
                    val existingIdx = existing.indexOfFirst { it.address == tv.address }
                    if (existingIdx >= 0) {
                        // Update name if the earlier broadcast didn't include it yet
                        if (existing[existingIdx].name.startsWith("Bluetooth Device") &&
                            !tv.name.startsWith("Bluetooth Device")
                        ) {
                            existing[existingIdx] = tv
                            _discoveredDevices.value = sortDevices(existing)
                        }
                    } else {
                        existing.add(tv)
                        _discoveredDevices.value = sortDevices(existing)
                    }
                }
                BluetoothDevice.ACTION_BOND_STATE_CHANGED -> {
                    if (!hasConnectPermission()) return
                    val device = getParcelableDevice(intent) ?: return
                    val bondState = intent.getIntExtra(BluetoothDevice.EXTRA_BOND_STATE, BluetoothDevice.ERROR)
                    val prevState = intent.getIntExtra(BluetoothDevice.EXTRA_PREVIOUS_BOND_STATE, BluetoothDevice.ERROR)
                    refreshPairedDevices()

                    val isTarget = pendingConnectDevice?.address == device.address
                    when (bondState) {
                        BluetoothDevice.BOND_BONDED -> {
                            // Remove from discovered list since it's now in paired list
                            _discoveredDevices.value = _discoveredDevices.value.filterNot { it.address == device.address }
                            // Auto-connect HID immediately after bonding completes!
                            if (isTarget || device.isLikelyTv()) {
                                val tv = device.toTvDevice(isPaired = true)
                                onConnectionEvent(BluetoothEvent.StatusMessage("পেয়ার সম্পন্ন! ${tv.name}-এ কানেক্ট হচ্ছে..."))
                                scope.launch {
                                    delay(700)
                                    connectBondedDevice(device, tv)
                                }
                            }
                        }
                        BluetoothDevice.BOND_NONE -> {
                            if (prevState == BluetoothDevice.BOND_BONDING && isTarget) {
                                pendingConnectDevice = null
                                val msg = "পেয়ারিং সম্পন্ন হয়নি। টিভিতে Confirm/Pair চাপে কি না চেক করুন অথবা \"টিভিতে দৃশ্যমান করুন\" ব্যবহার করুন।"
                                _lastError.value = msg
                                onConnectionEvent(BluetoothEvent.Error(msg))
                            }
                        }
                    }
                }
            }
        }
    }

    private val hidCallback = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
        object : BluetoothHidDevice.Callback() {
            @SuppressLint("MissingPermission")
            override fun onAppStatusChanged(pluggedDevice: BluetoothDevice?, registered: Boolean) {
                isAppRegistered = registered
                _hidStatus.value = if (registered) HidProfileStatus.READY else HidProfileStatus.INITIALIZING
                if (registered) {
                    _lastError.value = null
                    // If a device was already waiting to connect while HID registered, connect now!
                    val waiting = pendingConnectDevice
                    if (waiting != null && hasConnectPermission() && waiting.bondState == BluetoothDevice.BOND_BONDED) {
                        val tv = waiting.toTvDevice(isPaired = true)
                        connectBondedDevice(waiting, tv)
                    } else if (pluggedDevice != null && hasConnectPermission()) {
                        checkAlreadyConnectedHidDevices()
                    }
                }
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
                        isPaired = true,
                        isTvLikely = true
                    )
                }
                when (state) {
                    BluetoothProfile.STATE_CONNECTING -> {
                        _lastError.value = null
                        onConnectionEvent(BluetoothEvent.Connecting(tvDevice))
                    }
                    BluetoothProfile.STATE_CONNECTED -> {
                        connectedBtDevice = device
                        pendingConnectDevice = null
                        _lastError.value = null
                        onConnectionEvent(BluetoothEvent.Connected(tvDevice))
                    }
                    BluetoothProfile.STATE_DISCONNECTED -> {
                        val wasPending = pendingConnectDevice?.address == device.address
                        if (connectedBtDevice?.address == device.address) {
                            connectedBtDevice = null
                        }
                        if (wasPending) {
                            pendingConnectDevice = null
                            val msg = "${tvDevice.name} Bluetooth HID রিমোট সংযোগ গ্রহণ করেনি। টিভি যদি শুধু স্পিকার/অডিও সাপোর্ট করে তবে Wi-Fi মোড ব্যবহার করুন।"
                            _lastError.value = msg
                            onConnectionEvent(BluetoothEvent.Error(msg))
                        } else {
                            onConnectionEvent(BluetoothEvent.Disconnected(tvDevice.name))
                        }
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
                checkAlreadyConnectedHidDevices()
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

    fun clearError() {
        _lastError.value = null
    }

    @SuppressLint("MissingPermission")
    fun refreshPermissionsAndState() {
        val granted = hasConnectPermission() && hasScanPermission()
        _hasPermissions.value = granted
        _isBluetoothEnabled.value = runCatching { bluetoothAdapter?.isEnabled == true }.getOrDefault(false)
        if (granted) {
            refreshPairedDevices()
            if (_isBluetoothEnabled.value) {
                if (hidDevice == null) {
                    initHidProfile()
                } else if (!isAppRegistered) {
                    registerHidApp()
                } else {
                    checkAlreadyConnectedHidDevices()
                }
            }
        }
    }

    @SuppressLint("MissingPermission")
    private fun checkAlreadyConnectedHidDevices() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) return
        val hid = hidDevice ?: return
        if (!hasConnectPermission()) return
        val already = runCatching { hid.connectedDevices }.getOrDefault(emptyList())
        val first = already.firstOrNull() ?: return
        connectedBtDevice = first
        onConnectionEvent(BluetoothEvent.Connected(first.toTvDevice(isPaired = true)))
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
            putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 300)
        }
    }

    fun createBluetoothSettingsIntent(): Intent = Intent(Settings.ACTION_BLUETOOTH_SETTINGS)

    @SuppressLint("MissingPermission")
    fun refreshPairedDevices() {
        val adapter = bluetoothAdapter ?: return
        if (!hasConnectPermission()) return
        val bonded = runCatching { adapter.bondedDevices.orEmpty() }.getOrDefault(emptySet())
        _pairedDevices.value = sortDevices(bonded.map { it.toTvDevice(isPaired = true) })
    }

    @SuppressLint("MissingPermission")
    fun startDiscovery() {
        val adapter = bluetoothAdapter ?: run {
            _lastError.value = "এই ডিভাইসে Bluetooth নেই।"
            return
        }
        if (!hasScanPermission() || !hasConnectPermission()) {
            _lastError.value = "Bluetooth পারমিশন দিন।"
            return
        }
        if (!adapter.isEnabled) {
            _lastError.value = "প্রথমে ফোনের Bluetooth চালু করুন।"
            return
        }
        _lastError.value = null
        refreshPairedDevices()
        _discoveredDevices.value = emptyList()

        runCatching {
            if (adapter.isDiscovering) {
                adapter.cancelDiscovery()
            }
            val started = adapter.startDiscovery()
            if (started) {
                _isScanning.value = true
            } else {
                _isScanning.value = false
                val msg = "স্ক্যান শুরু করা যায়নি। ফোনের Location/GPS চালু করে বা Bluetooth Off→On করে আবার চেষ্টা করুন।"
                _lastError.value = msg
                onConnectionEvent(BluetoothEvent.Error(msg))
            }
        }.onFailure { e ->
            _isScanning.value = false
            val msg = e.message ?: "Bluetooth স্ক্যান ব্যর্থ হয়েছে।"
            _lastError.value = msg
            onConnectionEvent(BluetoothEvent.Error(msg))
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
            val msg = "এই ফোনে Bluetooth নেই।"
            _lastError.value = msg
            onConnectionEvent(BluetoothEvent.Error(msg))
            return
        }
        if (!hasConnectPermission()) {
            val msg = "প্রথমে Bluetooth পারমিশন দিন।"
            _lastError.value = msg
            onConnectionEvent(BluetoothEvent.Error(msg))
            return
        }
        if (!adapter.isEnabled) {
            val msg = "প্রথমে Bluetooth চালু করুন।"
            _lastError.value = msg
            onConnectionEvent(BluetoothEvent.Error(msg))
            return
        }
        stopDiscovery()
        _lastError.value = null

        val btDevice = runCatching { adapter.getRemoteDevice(device.address) }.getOrNull() ?: run {
            val msg = "অবৈধ Bluetooth অ্যাড্রেস।"
            _lastError.value = msg
            onConnectionEvent(BluetoothEvent.Error(msg))
            return
        }

        pendingConnectDevice = btDevice

        if (btDevice.bondState != BluetoothDevice.BOND_BONDED) {
            onConnectionEvent(BluetoothEvent.Connecting(device))
            onConnectionEvent(BluetoothEvent.StatusMessage("টিভিতে পেয়ারিং রিকোয়েস্ট পাঠানো হয়েছে..."))
            val bonding = runCatching { btDevice.createBond() }.getOrDefault(false)
            if (!bonding) {
                pendingConnectDevice = null
                val msg = "পেয়ার শুরু করা যায়নি। \"টিভিতে দৃশ্যমান করুন\" চেপে টিভির Settings → Remotes & Accessories থেকে ফোনটি সিলেক্ট করুন।"
                _lastError.value = msg
                onConnectionEvent(BluetoothEvent.Error(msg))
            }
            return
        }

        // Already bonded — ensure HID profile is ready and connect right away!
        connectBondedDevice(btDevice, device)
    }

    @SuppressLint("MissingPermission")
    private fun connectBondedDevice(btDevice: BluetoothDevice, tvDevice: TvDevice) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.P) {
            val msg = "Bluetooth HID রিমোটের জন্য Android 9+ প্রয়োজন।"
            _lastError.value = msg
            pendingConnectDevice = null
            onConnectionEvent(BluetoothEvent.Error(msg))
            return
        }

        val hid = hidDevice
        if (hid == null) {
            initHidProfile()
            onConnectionEvent(BluetoothEvent.Connecting(tvDevice))
            // Wait briefly for proxy callback (it will auto-connect pendingConnectDevice!)
            scope.launch {
                delay(2200)
                if (hidDevice == null && pendingConnectDevice?.address == btDevice.address) {
                    pendingConnectDevice = null
                    val msg = "আপনার ফোনে Bluetooth HID প্রোফাইল চালু হয়নি। ফোনের Bluetooth Off→On করে চেষ্টা করুন অথবা Wi-Fi মোড ব্যবহার করুন।"
                    _lastError.value = msg
                    onConnectionEvent(BluetoothEvent.Error(msg))
                }
            }
            return
        }

        if (!isAppRegistered) {
            registerHidApp()
            onConnectionEvent(BluetoothEvent.Connecting(tvDevice))
            return
        }

        // Check if already connected!
        val currentState = runCatching { hid.getConnectionState(btDevice) }.getOrDefault(BluetoothProfile.STATE_DISCONNECTED)
        if (currentState == BluetoothProfile.STATE_CONNECTED) {
            connectedBtDevice = btDevice
            pendingConnectDevice = null
            _lastError.value = null
            onConnectionEvent(BluetoothEvent.Connected(tvDevice))
            return
        }

        onConnectionEvent(BluetoothEvent.Connecting(tvDevice))
        runCatching {
            val started = hid.connect(btDevice)
            if (!started) {
                // Retry once after brief re-register delay on stubborn stacks
                scope.launch {
                    delay(500)
                    val retryOk = runCatching { hid.connect(btDevice) }.getOrDefault(false)
                    if (!retryOk && connectedBtDevice?.address != btDevice.address) {
                        pendingConnectDevice = null
                        val msg = "${tvDevice.name}-এ কানেক্ট করা যায়নি। টিভি অন আছে কি না দেখুন, অথবা টিভির Settings → Remotes & Accessories থেকে ফোনটি আনপেয়ার করে আবার পেয়ার করুন।"
                        _lastError.value = msg
                        onConnectionEvent(BluetoothEvent.Error(msg))
                    }
                }
            }
        }.onFailure { e ->
            pendingConnectDevice = null
            val msg = e.message ?: "Bluetooth কানেকশন ব্যর্থ হয়েছে।"
            _lastError.value = msg
            onConnectionEvent(BluetoothEvent.Error(msg))
        }
    }

    @SuppressLint("MissingPermission")
    fun disconnect() {
        pendingConnectDevice = null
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

    private fun getParcelableDevice(intent: Intent): BluetoothDevice? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE, BluetoothDevice::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE)
        }
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.isLikelyTv(): Boolean {
        val n = runCatching { name }.getOrNull().orEmpty().lowercase()
        val devClass = runCatching { bluetoothClass?.deviceClass }.getOrNull() ?: -1
        return "minister" in n || "tv" in n || "android" in n ||
            devClass == BluetoothClass.Device.AUDIO_VIDEO_VIDEO_DISPLAY_AND_LOUDSPEAKER ||
            devClass == BluetoothClass.Device.AUDIO_VIDEO_SET_TOP_BOX
    }

    @SuppressLint("MissingPermission")
    private fun BluetoothDevice.toTvDevice(isPaired: Boolean): TvDevice {
        val safeName = runCatching { name }.getOrNull()?.takeIf { it.isNotBlank() } ?: "Bluetooth Device ($address)"
        val devClass = runCatching { bluetoothClass?.deviceClass }.getOrNull() ?: -1
        val majorClass = runCatching { bluetoothClass?.majorDeviceClass }.getOrNull() ?: -1
        val tvLikely = isLikelyTv()
        val typeLabel = when {
            tvLikely -> "Smart TV • HID"
            devClass == BluetoothClass.Device.AUDIO_VIDEO_HEADPHONES ||
                devClass == BluetoothClass.Device.AUDIO_VIDEO_LOUDSPEAKER ||
                majorClass == BluetoothClass.Device.Major.AUDIO_VIDEO -> "Audio / Media"
            majorClass == BluetoothClass.Device.Major.COMPUTER -> "Computer"
            majorClass == BluetoothClass.Device.Major.PHONE -> "Phone"
            else -> "Bluetooth HID"
        }
        return TvDevice(
            id = "bt_$address",
            name = safeName,
            mode = ConnectionMode.BLUETOOTH,
            address = address,
            port = 0,
            serviceType = typeLabel,
            isPaired = isPaired,
            macAddress = address,
            isTvLikely = tvLikely
        )
    }

    private fun sortDevices(list: List<TvDevice>): List<TvDevice> {
        return list.sortedWith(
            compareByDescending<TvDevice> {
                val lower = it.name.lowercase()
                when {
                    "minister" in lower -> 100
                    it.isTvLikely -> 80
                    "smart" in lower -> 60
                    else -> 10
                }
            }.thenBy { it.name.lowercase() }
        )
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

        private val HID_REPORT_DESCRIPTOR = byteArrayOf(
            // Keyboard
            0x05.toByte(), 0x01.toByte(),
            0x09.toByte(), 0x06.toByte(),
            0xA1.toByte(), 0x01.toByte(),
            0x85.toByte(), REPORT_ID_KEYBOARD.toByte(),
            0x05.toByte(), 0x07.toByte(),
            0x19.toByte(), 0xE0.toByte(),
            0x29.toByte(), 0xE7.toByte(),
            0x15.toByte(), 0x00.toByte(),
            0x25.toByte(), 0x01.toByte(),
            0x75.toByte(), 0x01.toByte(),
            0x95.toByte(), 0x08.toByte(),
            0x81.toByte(), 0x02.toByte(),
            0x95.toByte(), 0x01.toByte(),
            0x75.toByte(), 0x08.toByte(),
            0x81.toByte(), 0x01.toByte(),
            0x95.toByte(), 0x06.toByte(),
            0x75.toByte(), 0x08.toByte(),
            0x15.toByte(), 0x00.toByte(),
            0x25.toByte(), 0x65.toByte(),
            0x05.toByte(), 0x07.toByte(),
            0x19.toByte(), 0x00.toByte(),
            0x29.toByte(), 0x65.toByte(),
            0x81.toByte(), 0x00.toByte(),
            0xC0.toByte(),

            // Consumer Control
            0x05.toByte(), 0x0C.toByte(),
            0x09.toByte(), 0x01.toByte(),
            0xA1.toByte(), 0x01.toByte(),
            0x85.toByte(), REPORT_ID_CONSUMER.toByte(),
            0x19.toByte(), 0x00.toByte(),
            0x2A.toByte(), 0xFF.toByte(), 0x03.toByte(),
            0x15.toByte(), 0x00.toByte(),
            0x26.toByte(), 0xFF.toByte(), 0x03.toByte(),
            0x75.toByte(), 0x10.toByte(),
            0x95.toByte(), 0x01.toByte(),
            0x81.toByte(), 0x00.toByte(),
            0xC0.toByte(),

            // Mouse / Touchpad
            0x05.toByte(), 0x01.toByte(),
            0x09.toByte(), 0x02.toByte(),
            0xA1.toByte(), 0x01.toByte(),
            0x85.toByte(), REPORT_ID_MOUSE.toByte(),
            0x09.toByte(), 0x01.toByte(),
            0xA1.toByte(), 0x00.toByte(),
            0x05.toByte(), 0x09.toByte(),
            0x19.toByte(), 0x01.toByte(),
            0x29.toByte(), 0x03.toByte(),
            0x15.toByte(), 0x00.toByte(),
            0x25.toByte(), 0x01.toByte(),
            0x95.toByte(), 0x03.toByte(),
            0x75.toByte(), 0x01.toByte(),
            0x81.toByte(), 0x02.toByte(),
            0x95.toByte(), 0x01.toByte(),
            0x75.toByte(), 0x05.toByte(),
            0x81.toByte(), 0x01.toByte(),
            0x05.toByte(), 0x01.toByte(),
            0x09.toByte(), 0x30.toByte(),
            0x09.toByte(), 0x31.toByte(),
            0x09.toByte(), 0x38.toByte(),
            0x15.toByte(), 0x81.toByte(),
            0x25.toByte(), 0x7F.toByte(),
            0x75.toByte(), 0x08.toByte(),
            0x95.toByte(), 0x03.toByte(),
            0x81.toByte(), 0x06.toByte(),
            0xC0.toByte(),
            0xC0.toByte()
        )
    }
}
