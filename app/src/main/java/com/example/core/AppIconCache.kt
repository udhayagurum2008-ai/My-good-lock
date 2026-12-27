package com.example.core

import android.content.Context
import android.graphics.drawable.Drawable
import android.util.LruCache

/**
 * Budget-RAM-friendly LRU memory cache for installed app icons (capped at 48 entries).
 */
class AppIconCache(
    private val context: Context,
    maxEntries: Int = 48,
) {
    private val cache = object : LruCache<String, Drawable>(maxEntries) {}

    fun get(packageName: String): Drawable? {
        cache.get(packageName)?.let { return it }
        val loaded = runCatching {
            context.packageManager.getApplicationIcon(packageName)
        }.getOrNull() ?: return null
        cache.put(packageName, loaded)
        return loaded
    }

    fun clear() {
        cache.evictAll()
    }
}
