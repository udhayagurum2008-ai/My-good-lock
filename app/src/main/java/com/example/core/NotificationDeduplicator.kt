package com.example.core

/**
 * Deduplicates noisy rapid notification updates (e.g., download progress bars or
 * repeated identical posts from the same notification key/package within a short window).
 */
class NotificationDeduplicator(
    private val windowMs: Long = DEFAULT_WINDOW_MS,
    private val maxTrackedKeys: Int = 64,
) {
    private data class SeenEntry(
        val title: String,
        val text: String,
        val timestampMs: Long,
        val isProgressStyle: Boolean,
    )

    private val seen = LinkedHashMap<String, SeenEntry>(32, 0.75f, true)

    @Synchronized
    fun shouldRecord(
        notificationKey: String,
        packageName: String,
        title: String,
        text: String,
        postedAtMs: Long,
        hasProgress: Boolean = false,
    ): Boolean {
        val dedupeKey = if (hasProgress) "$packageName::progress::$title" else notificationKey
        val previous = seen[dedupeKey]
        if (previous != null) {
            val delta = postedAtMs - previous.timestampMs
            if (delta in 0..windowMs) {
                if (hasProgress && previous.isProgressStyle) {
                    // Refresh timestamp to throttle continuous progress spam
                    seen[dedupeKey] = SeenEntry(title, text, postedAtMs, true)
                    return false
                }
                if (previous.title == title && previous.text == text) {
                    return false
                }
            }
        }
        seen[dedupeKey] = SeenEntry(title, text, postedAtMs, hasProgress)
        while (seen.size > maxTrackedKeys) {
            val firstKey = seen.entries.iterator().next().key
            seen.remove(firstKey)
        }
        return true
    }

    @Synchronized
    fun clear() {
        seen.clear()
    }

    companion object {
        const val DEFAULT_WINDOW_MS = 2_500L
    }
}
