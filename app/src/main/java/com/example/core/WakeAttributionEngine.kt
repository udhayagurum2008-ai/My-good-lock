package com.example.core

import com.example.data.local.PhoneLogEventEntity
import com.example.data.model.PhoneLogEventTypes

/**
 * Probabilistic wake-cause attribution comparing events within a tight lookback window
 * (default 3 seconds) immediately before SCREEN_ON.
 * Always phrased probabilistically, never claiming certainty.
 */
object WakeAttributionEngine {
    const val DEFAULT_LOOKBACK_MS = 3_500L

    fun attributeWake(
        screenOnTimestampMs: Long,
        recentEvents: List<PhoneLogEventEntity>,
        lookbackMs: Long = DEFAULT_LOOKBACK_MS,
    ): String {
        val minTs = screenOnTimestampMs - lookbackMs
        val inWindow = recentEvents
            .filter { it.timestamp in minTs..screenOnTimestampMs }
            .sortedByDescending { it.timestamp }

        val latestNotif = inWindow.firstOrNull { it.eventType == PhoneLogEventTypes.NOTIFICATION }
        if (latestNotif != null) {
            val who = latestNotif.appLabel?.takeIf { it.isNotBlank() } ?: "App"
            return "Likely: $who notification"
        }

        val latestPower = inWindow.firstOrNull {
            it.eventType == PhoneLogEventTypes.CHARGER_CONNECTED ||
                it.eventType == PhoneLogEventTypes.CHARGER_DISCONNECTED
        }
        if (latestPower != null) {
            return if (latestPower.eventType == PhoneLogEventTypes.CHARGER_CONNECTED) {
                "Likely: Charger plugged in"
            } else {
                "Likely: Charger unplugged"
            }
        }

        val latestRinger = inWindow.firstOrNull { it.eventType == PhoneLogEventTypes.RINGER_CHANGED }
        if (latestRinger != null) {
            return "Likely: Ringer mode change"
        }

        return "Unknown / Manual wake"
    }
}
