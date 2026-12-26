package com.example.data

enum class ConnectionMode {
    WIFI,
    BLUETOOTH
}

enum class AppLanguage(val code: String, val label: String) {
    BENGALI("bn", "বাংলা"),
    ENGLISH("en", "English")
}

enum class ThemePreference(val key: String) {
    DARK("dark"),
    LIGHT("light"),
    SYSTEM("system")
}

enum class NavTab(val route: String) {
    REMOTE("remote"),
    TOUCHPAD("touchpad"),
    KEYBOARD("keyboard"),
    CONNECT("connect")
}

data class TvDevice(
    val id: String,
    val name: String,
    val mode: ConnectionMode,
    val address: String, // IP for Wi-Fi, MAC for Bluetooth
    val port: Int = 6466,
    val serviceType: String = "",
    val isPaired: Boolean = false,
    val macAddress: String = "",
    val openPorts: List<Int> = emptyList(),
    val isTvLikely: Boolean = false,
    val supportsRemoteV2: Boolean = true
)

sealed interface ConnectionState {
    data object Disconnected : ConnectionState
    data class Connecting(val deviceName: String, val mode: ConnectionMode) : ConnectionState
    data class PairingRequired(
        val device: TvDevice,
        val errorMessage: String? = null
    ) : ConnectionState
    data class Connected(
        val device: TvDevice,
        val detail: String = ""
    ) : ConnectionState
    data class Error(
        val message: String,
        val mode: ConnectionMode
    ) : ConnectionState
}

enum class RemoteKey(
    val androidKeyCode: Int,
    val hidUsagePage: Int, // 0x07 = Keyboard, 0x0C = Consumer Control
    val hidUsageId: Int,
    val label: String
) {
    POWER(26, 0x0C, 0x0030, "POWER"),
    HOME(3, 0x0C, 0x0223, "HOME"),
    BACK(4, 0x0C, 0x0224, "BACK"),
    MENU(82, 0x0C, 0x0040, "MENU"),
    SETTINGS(176, 0x07, 0x65, "SETTINGS"),
    INPUT(178, 0x07, 0x3E, "INPUT"), // HDMI / Source
    VOICE_SEARCH(231, 0x0C, 0x0221, "SEARCH"),
    INFO(165, 0x0C, 0x0062, "INFO"),
    GUIDE(172, 0x0C, 0x008D, "EPG"),

    DPAD_UP(19, 0x07, 0x52, "UP"),
    DPAD_DOWN(20, 0x07, 0x51, "DOWN"),
    DPAD_LEFT(21, 0x07, 0x50, "LEFT"),
    DPAD_RIGHT(22, 0x07, 0x4F, "RIGHT"),
    DPAD_CENTER(23, 0x07, 0x28, "OK"),

    VOLUME_UP(24, 0x0C, 0x00E9, "VOL+"),
    VOLUME_DOWN(25, 0x0C, 0x00EA, "VOL-"),
    MUTE(164, 0x0C, 0x00E2, "MUTE"),

    CHANNEL_UP(166, 0x0C, 0x009C, "CH+"),
    CHANNEL_DOWN(167, 0x0C, 0x009D, "CH-"),

    PLAY_PAUSE(85, 0x0C, 0x00CD, "PLAY/PAUSE"),
    REWIND(89, 0x0C, 0x00B4, "REW"),
    FAST_FORWARD(90, 0x0C, 0x00B3, "FF"),
    PREVIOUS(88, 0x0C, 0x00B6, "PREV"),
    NEXT(87, 0x0C, 0x00B5, "NEXT"),
    STOP(86, 0x0C, 0x00B7, "STOP"),

    COLOR_RED(183, 0x07, 0x3A, "RED"),
    COLOR_GREEN(184, 0x07, 0x3B, "GREEN"),
    COLOR_YELLOW(185, 0x07, 0x3C, "YELLOW"),
    COLOR_BLUE(186, 0x07, 0x3D, "BLUE"),

    RECENTS(187, 0x0C, 0x019E, "APPS"),

    NUM_0(7, 0x07, 0x27, "0"),
    NUM_1(8, 0x07, 0x1E, "1"),
    NUM_2(9, 0x07, 0x1F, "2"),
    NUM_3(10, 0x07, 0x20, "3"),
    NUM_4(11, 0x07, 0x21, "4"),
    NUM_5(12, 0x07, 0x22, "5"),
    NUM_6(13, 0x07, 0x23, "6"),
    NUM_7(14, 0x07, 0x24, "7"),
    NUM_8(15, 0x07, 0x25, "8"),
    NUM_9(16, 0x07, 0x26, "9"),

    ENTER(66, 0x07, 0x28, "ENTER"),
    DEL(67, 0x07, 0x2A, "BACKSPACE"),
    FORWARD_DEL(112, 0x07, 0x4C, "DELETE"),
    SPACE(62, 0x07, 0x2C, "SPACE"),
    TAB(61, 0x07, 0x2B, "TAB"),
    ESCAPE(111, 0x07, 0x29, "ESC"),
    MOVE_HOME(122, 0x07, 0x4A, "HOME"),
    MOVE_END(123, 0x07, 0x4D, "END"),
    CAPS_LOCK(115, 0x07, 0x39, "CAPS"),
    F1(131, 0x07, 0x3A, "F1"),
    F2(132, 0x07, 0x3B, "F2"),
    F3(133, 0x07, 0x3C, "F3"),
    F4(134, 0x07, 0x3D, "F4")
}

data class QuickTvApp(
    val id: String,
    val label: String,
    val packageName: String,
    val deepLink: String,
    val accentHex: Long
)

object MinisterTvCatalog {
    val quickApps = listOf(
        QuickTvApp("youtube", "YouTube", "com.google.android.youtube.tv", "https://www.youtube.com", 0xFFFF0033),
        QuickTvApp("netflix", "Netflix", "com.netflix.ninja", "https://www.netflix.com", 0xFFE50914),
        QuickTvApp("chorki", "Chorki", "com.chorki.androidtv", "https://www.chorki.com", 0xFFD946EF),
        QuickTvApp("hoichoi", "Hoichoi", "com.hoichoi.androidtv", "https://www.hoichoi.tv", 0xFFDC2626),
        QuickTvApp("toffee", "Toffee", "com.banglalink.toffeetv", "https://toffeelive.com", 0xFF0EA5E9),
        QuickTvApp("bongo", "Bongo", "com.bongo.androidtv", "https://bongobd.com", 0xFFF59E0B),
        QuickTvApp("prime", "Prime", "com.amazon.amazonvideo.livingroom", "https://www.primevideo.com", 0xFF00A8E1),
        QuickTvApp("browser", "Browser", "com.android.browser", "https://www.google.com", 0xFF10B981)
    )

    val quickSearchChipsBn = listOf(
        "বাংলা নাটক",
        "লাইভ নিউজ",
        "ক্রিকেট লাইভ",
        "Somoy TV",
        "ওয়াজ",
        "YouTube",
        "বাংলা মুভি",
        "ইসলামিক গজল"
    )

    val quickSearchChipsEn = listOf(
        "Bangla Natok",
        "Live News",
        "Cricket Live",
        "Somoy TV",
        "YouTube",
        "Chorki",
        "Bangla Movie",
        "Music 4K"
    )
}

data class AppSettings(
    val language: AppLanguage = AppLanguage.BENGALI,
    val themePreference: ThemePreference = ThemePreference.DARK,
    val hapticsEnabled: Boolean = true,
    val keepScreenOn: Boolean = true,
    val soundFeedbackEnabled: Boolean = false,
    val touchpadSensitivity: Float = 1.4f,
    val preferredMode: ConnectionMode = ConnectionMode.WIFI,
    val liveTypingEnabled: Boolean = false
)
