package com.example.data.model

enum class EdgeGlowSpeed(val label: String, val durationMs: Long) {
    SLOW("Slow", 2_600L),
    NORMAL("Normal", 1_600L),
    FAST("Fast", 950L),
}

enum class RetentionDays(val days: Int, val label: String) {
    SEVEN(7, "7d"),
    FOURTEEN(14, "14d"),
    THIRTY(30, "30d"),
    SIXTY(60, "60d"),
}

data class EdgeGlowConfig(
    val colorHex: Long = 0xFF4FD1C5L,       // Default Electric Cyan-Teal
    val autoMatchAppIcon: Boolean = false,
    val thicknessDp: Float = 6f,            // 3 .. 14 dp
    val speed: EdgeGlowSpeed = EdgeGlowSpeed.NORMAL,
    val onlySelectedApps: Boolean = false,  // false = all non-excluded apps
)

object EdgeGlowPalette {
    val presets: List<Pair<String, Long>> = listOf(
        "Cyan-Teal" to 0xFF4FD1C5L,
        "Indigo" to 0xFF818CF8L,
        "Emerald" to 0xFF34D399L,
        "Amber" to 0xFFFBBF24L,
        "Coral" to 0xFFF87171L,
        "White" to 0xFFF3F4F6L,
    )
}

object PhoneLogEventTypes {
    const val SCREEN_ON = "SCREEN_ON"
    const val SCREEN_OFF = "SCREEN_OFF"
    const val USER_PRESENT = "USER_PRESENT"
    const val CHARGER_CONNECTED = "CHARGER_CONNECTED"
    const val CHARGER_DISCONNECTED = "CHARGER_DISCONNECTED"
    const val RINGER_CHANGED = "RINGER_CHANGED"
    const val NOTIFICATION = "NOTIFICATION"
}

enum class PhoneLogFilter(val label: String) {
    ALL("All"),
    WAKES("Screen wakes"),
    POWER("Power"),
    RINGER("Ringer"),
    NOTIFICATIONS("Notifications"),
}
