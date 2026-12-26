package com.example.ui

import android.app.Application
import android.content.Intent
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AppLanguage
import com.example.data.AppSettings
import com.example.data.ConnectionMode
import com.example.data.ConnectionState
import com.example.data.NavTab
import com.example.data.QuickTvApp
import com.example.data.RemoteKey
import com.example.data.RemotePreferencesRepository
import com.example.data.ThemePreference
import com.example.data.TvDevice
import com.example.data.stringsFor
import com.example.transport.BluetoothHidManager
import com.example.transport.HidProfileStatus
import com.example.transport.WifiTvRemoteManager
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class RemoteUiState(
    val selectedTab: NavTab = NavTab.REMOTE,
    val selectedConnectionMode: ConnectionMode = ConnectionMode.WIFI,
    val connectionState: ConnectionState = ConnectionState.Disconnected,
    val settings: AppSettings = AppSettings(),
    val savedDevices: List<TvDevice> = emptyList(),
    val typedHistory: List<String> = emptyList(),
    val wifiScanning: Boolean = false,
    val wifiScanProgress: Float = 0f,
    val wifiDiscovered: List<TvDevice> = emptyList(),
    val wifiDiagnostic: String? = null,
    val localIp: String? = null,
    val btHasPermissions: Boolean = false,
    val btEnabled: Boolean = false,
    val btAdapterSupported: Boolean = true,
    val btHidStatus: HidProfileStatus = HidProfileStatus.INITIALIZING,
    val btScanning: Boolean = false,
    val btPaired: List<TvDevice> = emptyList(),
    val btDiscovered: List<TvDevice> = emptyList(),
    val btError: String? = null,
    val isNumpadVisible: Boolean = false,
    val ledPulseCounter: Int = 0,
    val lastCommandLabel: String = ""
)

class RemoteViewModel(application: Application) : AndroidViewModel(application) {

    private val prefsRepo = RemotePreferencesRepository(application.applicationContext)

    private val _uiState = MutableStateFlow(RemoteUiState())
    val uiState: StateFlow<RemoteUiState> = _uiState.asStateFlow()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 8)
    val messages: SharedFlow<String> = _messages.asSharedFlow()

    private val bluetoothManager = BluetoothHidManager(application.applicationContext) { event ->
        when (event) {
            is BluetoothHidManager.BluetoothEvent.Connecting -> {
                _uiState.update {
                    it.copy(connectionState = ConnectionState.Connecting(event.device.name, ConnectionMode.BLUETOOTH))
                }
            }
            is BluetoothHidManager.BluetoothEvent.Connected -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Connected(event.device, "Bluetooth HID"),
                        selectedConnectionMode = ConnectionMode.BLUETOOTH,
                        btError = null
                    )
                }
                emitMessage("${event.device.name} কানেক্ট হয়েছে!")
                viewModelScope.launch {
                    prefsRepo.saveDevice(event.device)
                    prefsRepo.updatePreferredMode(ConnectionMode.BLUETOOTH)
                }
            }
            is BluetoothHidManager.BluetoothEvent.Disconnected -> {
                _uiState.update { state ->
                    val current = state.connectionState
                    val stillConnectedWifi = current is ConnectionState.Connected &&
                        current.device.mode == ConnectionMode.WIFI
                    if (stillConnectedWifi) state
                    else state.copy(connectionState = ConnectionState.Disconnected)
                }
            }
            is BluetoothHidManager.BluetoothEvent.Error -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(event.message, ConnectionMode.BLUETOOTH),
                        btError = event.message
                    )
                }
                emitMessage(event.message)
            }
            is BluetoothHidManager.BluetoothEvent.StatusMessage -> {
                emitMessage(event.message)
            }
        }
    }

    private val wifiManager = WifiTvRemoteManager(application.applicationContext) { event ->
        when (event) {
            is WifiTvRemoteManager.WifiEvent.Connecting -> {
                _uiState.update {
                    it.copy(connectionState = ConnectionState.Connecting(event.device.name, ConnectionMode.WIFI))
                }
            }
            is WifiTvRemoteManager.WifiEvent.PairingRequired -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.PairingRequired(event.device, event.errorMessage)
                    )
                }
            }
            is WifiTvRemoteManager.WifiEvent.Connected -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Connected(event.device, event.detail),
                        selectedConnectionMode = ConnectionMode.WIFI,
                        wifiDiagnostic = null
                    )
                }
                emitMessage("${event.device.name} Wi-Fi-তে কানেক্ট হয়েছে!")
                viewModelScope.launch {
                    prefsRepo.saveDevice(event.device)
                    prefsRepo.updatePreferredMode(ConnectionMode.WIFI)
                }
            }
            is WifiTvRemoteManager.WifiEvent.Disconnected -> {
                _uiState.update { state ->
                    val current = state.connectionState
                    val stillConnectedBt = current is ConnectionState.Connected &&
                        current.device.mode == ConnectionMode.BLUETOOTH
                    if (stillConnectedBt) state
                    else state.copy(connectionState = ConnectionState.Disconnected)
                }
            }
            is WifiTvRemoteManager.WifiEvent.Error -> {
                _uiState.update {
                    it.copy(
                        connectionState = ConnectionState.Error(event.message, ConnectionMode.WIFI),
                        wifiDiagnostic = event.message
                    )
                }
                emitMessage(event.message)
            }
            is WifiTvRemoteManager.WifiEvent.Diagnostic -> {
                _uiState.update { it.copy(wifiDiagnostic = event.message) }
                emitMessage(event.message)
            }
        }
    }

    private var touchAccumX = 0f
    private var touchAccumY = 0f

    init {
        bluetoothManager.start()
        wifiManager.refreshLocalIp()

        _uiState.update {
            it.copy(btAdapterSupported = bluetoothManager.isAdapterSupported())
        }

        viewModelScope.launch {
            prefsRepo.settingsFlow.collect { settings ->
                _uiState.update {
                    it.copy(
                        settings = settings,
                        selectedConnectionMode = settings.preferredMode
                    )
                }
            }
        }
        viewModelScope.launch {
            prefsRepo.savedDevicesFlow.collect { saved ->
                _uiState.update { it.copy(savedDevices = saved) }
            }
        }
        viewModelScope.launch {
            prefsRepo.typedHistoryFlow.collect { hist ->
                _uiState.update { it.copy(typedHistory = hist) }
            }
        }
        viewModelScope.launch {
            wifiManager.isScanning.collect { scanning ->
                _uiState.update { it.copy(wifiScanning = scanning) }
            }
        }
        viewModelScope.launch {
            wifiManager.scanProgress.collect { progress ->
                _uiState.update { it.copy(wifiScanProgress = progress) }
            }
        }
        viewModelScope.launch {
            wifiManager.discoveredDevices.collect { list ->
                _uiState.update { it.copy(wifiDiscovered = list) }
            }
        }
        viewModelScope.launch {
            wifiManager.lastDiagnostic.collect { diag ->
                _uiState.update { it.copy(wifiDiagnostic = diag) }
            }
        }
        viewModelScope.launch {
            wifiManager.localIp.collect { ip ->
                _uiState.update { it.copy(localIp = ip) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.hasPermissions.collect { granted ->
                _uiState.update { it.copy(btHasPermissions = granted) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.isBluetoothEnabled.collect { enabled ->
                _uiState.update { it.copy(btEnabled = enabled) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.hidStatus.collect { status ->
                _uiState.update { it.copy(btHidStatus = status) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.isScanning.collect { scanning ->
                _uiState.update { it.copy(btScanning = scanning) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.pairedDevices.collect { paired ->
                _uiState.update { it.copy(btPaired = paired) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.discoveredDevices.collect { found ->
                _uiState.update { it.copy(btDiscovered = found) }
            }
        }
        viewModelScope.launch {
            bluetoothManager.lastError.collect { err ->
                _uiState.update { it.copy(btError = err) }
            }
        }
    }

    fun selectTab(tab: NavTab) {
        _uiState.update { it.copy(selectedTab = tab) }
        if (tab == NavTab.CONNECT) {
            wifiManager.refreshLocalIp()
            bluetoothManager.refreshPermissionsAndState()
        }
    }

    fun selectConnectionMode(mode: ConnectionMode) {
        _uiState.update { it.copy(selectedConnectionMode = mode) }
        viewModelScope.launch { prefsRepo.updatePreferredMode(mode) }
    }

    fun toggleNumpad() {
        _uiState.update { it.copy(isNumpadVisible = !it.isNumpadVisible) }
    }

    fun requiredBluetoothPermissions(): Array<String> = bluetoothManager.requiredPermissions()
    fun createEnableBluetoothIntent(): Intent = bluetoothManager.createEnableBluetoothIntent()
    fun createDiscoverableIntent(): Intent = bluetoothManager.createDiscoverableIntent()
    fun createBluetoothSettingsIntent(): Intent = bluetoothManager.createBluetoothSettingsIntent()

    fun onBluetoothPermissionsResult() {
        bluetoothManager.refreshPermissionsAndState()
    }

    fun toggleWifiScan() {
        if (_uiState.value.wifiScanning) {
            wifiManager.stopScan()
        } else {
            wifiManager.startScan()
        }
    }

    fun probeWifiIp(ip: String) {
        wifiManager.probeIpAddress(ip)
    }

    fun clearWifiDiagnostic() {
        wifiManager.clearDiagnostic()
    }

    fun clearBtError() {
        bluetoothManager.clearError()
    }

    fun toggleBluetoothScan() {
        if (_uiState.value.btScanning) {
            bluetoothManager.stopDiscovery()
        } else {
            bluetoothManager.startDiscovery()
        }
    }

    fun connectDevice(device: TvDevice) {
        if (device.mode == ConnectionMode.WIFI) {
            bluetoothManager.disconnect()
            wifiManager.connect(device)
        } else {
            wifiManager.disconnect()
            bluetoothManager.connect(device)
        }
    }

    fun connectManualWifi(name: String, ip: String, portText: String, mac: String) {
        val cleanIp = ip.trim()
        val s = stringsFor(_uiState.value.settings.language)
        val ipRegex = Regex("^((25[0-5]|2[0-4]\\d|[01]?\\d\\d?)\\.){3}(25[0-5]|2[0-4]\\d|[01]?\\d\\d?)$")
        if (!ipRegex.matches(cleanIp)) {
            emitMessage(s.invalidIp)
            return
        }
        val port = portText.trim().toIntOrNull()?.takeIf { it in 1..65535 } ?: 6466
        val safeName = name.trim().ifEmpty { "Minister Smart TV" }
        val device = TvDevice(
            id = "wifi_$cleanIp",
            name = safeName,
            mode = ConnectionMode.WIFI,
            address = cleanIp,
            port = port,
            serviceType = "Manual Wi-Fi",
            macAddress = mac.trim(),
            isTvLikely = true
        )
        connectDevice(device)
    }

    fun submitPairingPin(pin: String) {
        wifiManager.submitPairingPin(pin)
    }

    fun cancelPairing() {
        wifiManager.cancelPairing()
    }

    fun disconnect() {
        wifiManager.disconnect()
        bluetoothManager.disconnect()
    }

    fun removeSavedDevice(device: TvDevice) {
        viewModelScope.launch {
            prefsRepo.removeDevice(device)
            emitMessage(stringsFor(_uiState.value.settings.language).deviceRemoved)
        }
    }

    fun wakeTv(macAddress: String) {
        val s = stringsFor(_uiState.value.settings.language)
        viewModelScope.launch {
            val ok = wifiManager.sendWakeOnLan(macAddress)
            if (ok) {
                emitMessage(s.wolSent)
            } else {
                emitMessage(if (s.isBn) "সঠিক MAC অ্যাড্রেস পাওয়া যায়নি" else "Invalid MAC address")
            }
        }
    }

    fun sendKey(key: RemoteKey, warnIfDisconnected: Boolean = true) {
        pulseLed(key.label)
        val conn = _uiState.value.connectionState
        if (conn !is ConnectionState.Connected) {
            if (warnIfDisconnected) {
                emitMessage(stringsFor(_uiState.value.settings.language).connectFirstMsg)
            }
            return
        }
        viewModelScope.launch {
            if (conn.device.mode == ConnectionMode.WIFI) {
                wifiManager.sendKey(key)
            } else {
                bluetoothManager.sendKey(key)
            }
        }
    }

    fun launchQuickApp(app: QuickTvApp) {
        pulseLed(app.label)
        val conn = _uiState.value.connectionState
        val s = stringsFor(_uiState.value.settings.language)
        if (conn !is ConnectionState.Connected) {
            emitMessage(s.connectFirstMsg)
            return
        }
        viewModelScope.launch {
            if (conn.device.mode == ConnectionMode.WIFI) {
                val ok = wifiManager.sendAppLaunch(app.deepLink)
                if (!ok) emitMessage("${app.label}: ${s.commandSent}")
            } else {
                bluetoothManager.sendKey(RemoteKey.VOICE_SEARCH)
                delay(280)
                bluetoothManager.sendText(app.label)
                emitMessage("${app.label} → ${s.search}")
            }
        }
    }

    fun sendText(text: String, pressEnter: Boolean = false) {
        if (text.isEmpty()) return
        pulseLed("TEXT")
        val conn = _uiState.value.connectionState
        val s = stringsFor(_uiState.value.settings.language)
        if (conn !is ConnectionState.Connected) {
            emitMessage(s.connectFirstMsg)
            return
        }
        viewModelScope.launch {
            if (conn.device.mode == ConnectionMode.WIFI) {
                wifiManager.sendText(text)
                if (pressEnter) {
                    delay(80)
                    wifiManager.sendKey(RemoteKey.ENTER)
                }
            } else {
                val hasNonAscii = text.any { it.code > 127 }
                val ok = bluetoothManager.sendText(text)
                if (!ok && hasNonAscii) {
                    emitMessage(s.btTextNotice)
                } else if (hasNonAscii) {
                    emitMessage(s.btTextNotice)
                }
                if (pressEnter) {
                    delay(60)
                    bluetoothManager.sendKey(RemoteKey.ENTER)
                }
            }
            if (text.trim().length > 1) {
                prefsRepo.addTypedHistory(text.trim())
            }
        }
    }

    fun sendHidShortcut(modifier: Byte, keyUsage: Byte, label: String, fallbackKey: RemoteKey? = null) {
        pulseLed(label)
        val conn = _uiState.value.connectionState
        if (conn !is ConnectionState.Connected) {
            emitMessage(stringsFor(_uiState.value.settings.language).connectFirstMsg)
            return
        }
        viewModelScope.launch {
            if (conn.device.mode == ConnectionMode.BLUETOOTH) {
                bluetoothManager.sendShortcut(modifier, keyUsage)
            } else if (fallbackKey != null) {
                wifiManager.sendKey(fallbackKey)
            }
        }
    }

    fun clearTypedHistory() {
        viewModelScope.launch { prefsRepo.clearTypedHistory() }
    }

    fun onTouchpadMove(dx: Float, dy: Float) {
        val conn = _uiState.value.connectionState
        val sens = _uiState.value.settings.touchpadSensitivity
        if (conn !is ConnectionState.Connected) return

        if (conn.device.mode == ConnectionMode.BLUETOOTH) {
            val scaledX = (dx * sens).toInt()
            val scaledY = (dy * sens).toInt()
            if (scaledX != 0 || scaledY != 0) {
                bluetoothManager.sendMouseReport(0, scaledX, scaledY, 0)
            }
        } else {
            val threshold = (90f / sens).coerceIn(34f, 110f)
            touchAccumX += dx
            touchAccumY += dy
            if (kotlin.math.abs(touchAccumX) >= threshold) {
                val key = if (touchAccumX > 0) RemoteKey.DPAD_RIGHT else RemoteKey.DPAD_LEFT
                touchAccumX = 0f
                touchAccumY = 0f
                sendKey(key, warnIfDisconnected = false)
            } else if (kotlin.math.abs(touchAccumY) >= threshold) {
                val key = if (touchAccumY > 0) RemoteKey.DPAD_DOWN else RemoteKey.DPAD_UP
                touchAccumX = 0f
                touchAccumY = 0f
                sendKey(key, warnIfDisconnected = false)
            }
        }
    }

    fun onTouchpadScroll(deltaY: Float) {
        val conn = _uiState.value.connectionState
        if (conn !is ConnectionState.Connected) return
        if (conn.device.mode == ConnectionMode.BLUETOOTH) {
            val step = (deltaY / 16f).toInt().coerceIn(-5, 5)
            if (step != 0) {
                bluetoothManager.sendMouseReport(0, 0, 0, -step)
            }
        } else {
            val threshold = 48f
            touchAccumY += deltaY
            if (kotlin.math.abs(touchAccumY) >= threshold) {
                val key = if (touchAccumY > 0) RemoteKey.DPAD_DOWN else RemoteKey.DPAD_UP
                touchAccumY = 0f
                sendKey(key, warnIfDisconnected = false)
            }
        }
    }

    fun onTouchpadResetAccumulator() {
        touchAccumX = 0f
        touchAccumY = 0f
    }

    fun onTouchpadClick(rightClick: Boolean = false) {
        pulseLed(if (rightClick) "RIGHT CLICK" else "CLICK")
        val conn = _uiState.value.connectionState
        if (conn !is ConnectionState.Connected) {
            emitMessage(stringsFor(_uiState.value.settings.language).connectFirstMsg)
            return
        }
        viewModelScope.launch {
            if (conn.device.mode == ConnectionMode.BLUETOOTH) {
                bluetoothManager.sendMouseClick(rightClick)
            } else {
                wifiManager.sendKey(if (rightClick) RemoteKey.BACK else RemoteKey.DPAD_CENTER)
            }
        }
    }

    fun setLanguage(language: AppLanguage) {
        viewModelScope.launch { prefsRepo.updateLanguage(language) }
    }

    fun setTheme(theme: ThemePreference) {
        viewModelScope.launch { prefsRepo.updateTheme(theme) }
    }

    fun setHaptics(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateHaptics(enabled) }
    }

    fun setKeepAwake(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateKeepAwake(enabled) }
    }

    fun setSoundFeedback(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateSoundFeedback(enabled) }
    }

    fun setTouchpadSensitivity(value: Float) {
        viewModelScope.launch { prefsRepo.updateTouchpadSensitivity(value) }
    }

    fun setLiveTyping(enabled: Boolean) {
        viewModelScope.launch { prefsRepo.updateLiveTyping(enabled) }
    }

    private fun pulseLed(label: String) {
        _uiState.update {
            it.copy(ledPulseCounter = it.ledPulseCounter + 1, lastCommandLabel = label)
        }
    }

    private fun emitMessage(text: String) {
        _messages.tryEmit(text)
    }

    override fun onCleared() {
        bluetoothManager.release()
        wifiManager.release()
        super.onCleared()
    }
}
