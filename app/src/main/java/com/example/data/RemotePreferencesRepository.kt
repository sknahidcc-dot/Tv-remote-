package com.example.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import org.json.JSONArray
import org.json.JSONObject

private val Context.remoteDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "minister_remote_prefs"
)

class RemotePreferencesRepository(private val context: Context) {

    private object Keys {
        val LANGUAGE = stringPreferencesKey("language")
        val THEME = stringPreferencesKey("theme")
        val HAPTICS = booleanPreferencesKey("haptics")
        val KEEP_AWAKE = booleanPreferencesKey("keep_awake")
        val SOUND = booleanPreferencesKey("sound")
        val TOUCHPAD_SENSITIVITY = floatPreferencesKey("touchpad_sensitivity")
        val PREFERRED_MODE = stringPreferencesKey("preferred_mode")
        val LIVE_TYPING = booleanPreferencesKey("live_typing")
        val SAVED_DEVICES_JSON = stringPreferencesKey("saved_devices_json")
        val TYPED_HISTORY_JSON = stringPreferencesKey("typed_history_json")
    }

    val settingsFlow: Flow<AppSettings> = context.remoteDataStore.data.map { prefs ->
        val lang = AppLanguage.entries.firstOrNull { it.code == prefs[Keys.LANGUAGE] }
            ?: AppLanguage.BENGALI
        val theme = ThemePreference.entries.firstOrNull { it.key == prefs[Keys.THEME] }
            ?: ThemePreference.DARK
        val mode = ConnectionMode.entries.firstOrNull { it.name == prefs[Keys.PREFERRED_MODE] }
            ?: ConnectionMode.WIFI
        AppSettings(
            language = lang,
            themePreference = theme,
            hapticsEnabled = prefs[Keys.HAPTICS] ?: true,
            keepScreenOn = prefs[Keys.KEEP_AWAKE] ?: true,
            soundFeedbackEnabled = prefs[Keys.SOUND] ?: false,
            touchpadSensitivity = prefs[Keys.TOUCHPAD_SENSITIVITY] ?: 1.4f,
            preferredMode = mode,
            liveTypingEnabled = prefs[Keys.LIVE_TYPING] ?: false
        )
    }

    val savedDevicesFlow: Flow<List<TvDevice>> = context.remoteDataStore.data.map { prefs ->
        parseDevicesJson(prefs[Keys.SAVED_DEVICES_JSON].orEmpty())
    }

    val typedHistoryFlow: Flow<List<String>> = context.remoteDataStore.data.map { prefs ->
        parseHistoryJson(prefs[Keys.TYPED_HISTORY_JSON].orEmpty())
    }

    suspend fun updateLanguage(language: AppLanguage) {
        context.remoteDataStore.edit { it[Keys.LANGUAGE] = language.code }
    }

    suspend fun updateTheme(theme: ThemePreference) {
        context.remoteDataStore.edit { it[Keys.THEME] = theme.key }
    }

    suspend fun updateHaptics(enabled: Boolean) {
        context.remoteDataStore.edit { it[Keys.HAPTICS] = enabled }
    }

    suspend fun updateKeepAwake(enabled: Boolean) {
        context.remoteDataStore.edit { it[Keys.KEEP_AWAKE] = enabled }
    }

    suspend fun updateSoundFeedback(enabled: Boolean) {
        context.remoteDataStore.edit { it[Keys.SOUND] = enabled }
    }

    suspend fun updateTouchpadSensitivity(value: Float) {
        context.remoteDataStore.edit { it[Keys.TOUCHPAD_SENSITIVITY] = value.coerceIn(0.6f, 3.0f) }
    }

    suspend fun updatePreferredMode(mode: ConnectionMode) {
        context.remoteDataStore.edit { it[Keys.PREFERRED_MODE] = mode.name }
    }

    suspend fun updateLiveTyping(enabled: Boolean) {
        context.remoteDataStore.edit { it[Keys.LIVE_TYPING] = enabled }
    }

    suspend fun saveDevice(device: TvDevice) {
        context.remoteDataStore.edit { prefs ->
            val current = parseDevicesJson(prefs[Keys.SAVED_DEVICES_JSON].orEmpty()).toMutableList()
            current.removeAll { it.mode == device.mode && it.address == device.address }
            current.add(0, device)
            val trimmed = current.take(12)
            prefs[Keys.SAVED_DEVICES_JSON] = encodeDevicesJson(trimmed)
        }
    }

    suspend fun removeDevice(device: TvDevice) {
        context.remoteDataStore.edit { prefs ->
            val current = parseDevicesJson(prefs[Keys.SAVED_DEVICES_JSON].orEmpty()).toMutableList()
            current.removeAll { it.mode == device.mode && it.address == device.address }
            prefs[Keys.SAVED_DEVICES_JSON] = encodeDevicesJson(current)
        }
    }

    suspend fun addTypedHistory(text: String) {
        val clean = text.trim()
        if (clean.isEmpty()) return
        context.remoteDataStore.edit { prefs ->
            val current = parseHistoryJson(prefs[Keys.TYPED_HISTORY_JSON].orEmpty()).toMutableList()
            current.removeAll { it.equals(clean, ignoreCase = true) }
            current.add(0, clean)
            prefs[Keys.TYPED_HISTORY_JSON] = encodeHistoryJson(current.take(15))
        }
    }

    suspend fun clearTypedHistory() {
        context.remoteDataStore.edit { it[Keys.TYPED_HISTORY_JSON] = "[]" }
    }

    private fun parseDevicesJson(json: String): List<TvDevice> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { index ->
                val obj = array.getJSONObject(index)
                val mode = ConnectionMode.entries.firstOrNull {
                    it.name == obj.optString("mode")
                } ?: ConnectionMode.WIFI
                TvDevice(
                    id = obj.optString("id"),
                    name = obj.optString("name", "Minister TV"),
                    mode = mode,
                    address = obj.optString("address"),
                    port = obj.optInt("port", 6466),
                    serviceType = obj.optString("serviceType"),
                    isPaired = obj.optBoolean("isPaired", true),
                    macAddress = obj.optString("macAddress")
                )
            }
        }.getOrDefault(emptyList())
    }

    private fun encodeDevicesJson(devices: List<TvDevice>): String {
        val array = JSONArray()
        devices.forEach { d ->
            val obj = JSONObject()
                .put("id", d.id)
                .put("name", d.name)
                .put("mode", d.mode.name)
                .put("address", d.address)
                .put("port", d.port)
                .put("serviceType", d.serviceType)
                .put("isPaired", d.isPaired)
                .put("macAddress", d.macAddress)
            array.put(obj)
        }
        return array.toString()
    }

    private fun parseHistoryJson(json: String): List<String> {
        if (json.isBlank()) return emptyList()
        return runCatching {
            val array = JSONArray(json)
            List(array.length()) { array.getString(it) }
        }.getOrDefault(emptyList())
    }

    private fun encodeHistoryJson(items: List<String>): String {
        val array = JSONArray()
        items.forEach { array.put(it) }
        return array.toString()
    }
}
