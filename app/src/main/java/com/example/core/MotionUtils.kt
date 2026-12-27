package com.example.core

import android.content.Context
import android.provider.Settings

/**
 * Respects Android's "Remove animations" accessibility/developer toggle
 * (ANIMATOR_DURATION_SCALE == 0f) across Compose and WindowManager overlays.
 */
object MotionUtils {
    fun shouldReduceMotion(context: Context): Boolean {
        return runCatching {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }.getOrDefault(false)
    }
}
