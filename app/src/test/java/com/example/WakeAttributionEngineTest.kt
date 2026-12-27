package com.example

import com.example.core.WakeAttributionEngine
import com.example.data.local.PhoneLogEventEntity
import com.example.data.model.PhoneLogEventTypes
import org.junit.Assert.assertEquals
import org.junit.Test

class WakeAttributionEngineTest {

    @Test
    fun `attributes recent notification within 3 second window probabilistically`() {
        val now = 10_000L
        val events = listOf(
            PhoneLogEventEntity(
                eventType = PhoneLogEventTypes.NOTIFICATION,
                summary = "Notification from WhatsApp",
                packageName = "com.whatsapp",
                appLabel = "WhatsApp",
                timestamp = 8_200L,
            ),
        )
        assertEquals("Likely: WhatsApp notification", WakeAttributionEngine.attributeWake(now, events))
    }

    @Test
    fun `ignores events older than 3 second window and reports unknown manual wake`() {
        val now = 10_000L
        val events = listOf(
            PhoneLogEventEntity(
                eventType = PhoneLogEventTypes.NOTIFICATION,
                summary = "Old notification",
                packageName = "com.whatsapp",
                appLabel = "WhatsApp",
                timestamp = 6_900L, // 3.1s earlier -> outside 3s window
            ),
        )
        assertEquals("Unknown / Manual wake", WakeAttributionEngine.attributeWake(now, events))
    }

    @Test
    fun `attributes charger and ringer events when no notification present`() {
        val now = 20_000L
        val charger = listOf(
            PhoneLogEventEntity(
                eventType = PhoneLogEventTypes.CHARGER_CONNECTED,
                summary = "Charger plugged in",
                timestamp = 19_000L,
            ),
        )
        assertEquals("Likely: Charger plugged in", WakeAttributionEngine.attributeWake(now, charger))

        val ringer = listOf(
            PhoneLogEventEntity(
                eventType = PhoneLogEventTypes.RINGER_CHANGED,
                summary = "Ringer set to Vibrate",
                timestamp = 18_500L,
            ),
        )
        assertEquals("Likely: Ringer mode change", WakeAttributionEngine.attributeWake(now, ringer))
    }
}
