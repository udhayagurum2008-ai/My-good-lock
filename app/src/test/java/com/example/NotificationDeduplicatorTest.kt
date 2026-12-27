package com.example

import com.example.core.NotificationDeduplicator
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationDeduplicatorTest {

    @Test
    fun `deduplicates rapid progress bar updates and identical alerts inside window`() {
        val dedupe = NotificationDeduplicator(windowMs = 2_500L)

        assertTrue(dedupe.shouldRecord("k1", "com.dl", "Downloading", "10%", 1_000L, hasProgress = true))
        assertFalse(dedupe.shouldRecord("k1", "com.dl", "Downloading", "20%", 1_800L, hasProgress = true))
        assertFalse(dedupe.shouldRecord("k1", "com.dl", "Downloading", "30%", 3_000L, hasProgress = true))
        assertTrue(dedupe.shouldRecord("k1", "com.dl", "Downloading", "100%", 6_000L, hasProgress = true))

        // Identical non-progress duplicate suppressed inside window
        assertTrue(dedupe.shouldRecord("chat1", "com.msg", "Alice", "Hey", 10_000L, hasProgress = false))
        assertFalse(dedupe.shouldRecord("chat1", "com.msg", "Alice", "Hey", 11_000L, hasProgress = false))
        // Different text allowed immediately
        assertTrue(dedupe.shouldRecord("chat1", "com.msg", "Alice", "New message", 11_200L, hasProgress = false))
    }
}
