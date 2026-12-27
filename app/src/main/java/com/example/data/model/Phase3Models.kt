package com.example.data.model

import android.media.AudioManager

enum class VolumePanelDismissDelay(val label: String, val durationMs: Long) {
    SHORT("3s", 3_000L),
    MEDIUM("4s", 4_000L),
    LONG("8s", 8_000L),
}

data class VolumePanelConfig(
    val side: GestureSide = GestureSide.RIGHT,
    val autoDismissMs: Long = VolumePanelDismissDelay.MEDIUM.durationMs,
    val showStreamLabels: Boolean = true,
    val showRingerToggle: Boolean = true,
    val showQuickMuteButton: Boolean = true,
)

data class EdgeTouchGuardConfig(
    val leftEnabled: Boolean = true,
    val rightEnabled: Boolean = true,
    val stripWidthDp: Float = 10f,          // 4 .. 28 dp
    val verticalPositionPercent: Float = 0.55f, // 0.15 .. 0.85
    val heightPercent: Float = 0.65f,       // 0.25 .. 1.0
    val showDebugTint: Boolean = false,
    val hideInLandscape: Boolean = true,
)

object SoundModeIconKeys {
    const val CLASS = "class"
    const val HOME = "home"
    const val SLEEP = "sleep"
    const val WORK = "work"
    const val CUSTOM = "custom"

    val all: List<Pair<String, String>> = listOf(
        CLASS to "Class",
        HOME to "Home",
        SLEEP to "Sleep",
        WORK to "Work",
        CUSTOM to "Custom",
    )
}

object RingerModeHelper {
    fun label(mode: Int): String = when (mode) {
        AudioManager.RINGER_MODE_SILENT -> "Silent"
        AudioManager.RINGER_MODE_VIBRATE -> "Vibrate"
        else -> "Sound"
    }

    fun next(current: Int): Int = when (current) {
        AudioManager.RINGER_MODE_NORMAL -> AudioManager.RINGER_MODE_VIBRATE
        AudioManager.RINGER_MODE_VIBRATE -> AudioManager.RINGER_MODE_SILENT
        else -> AudioManager.RINGER_MODE_NORMAL
    }
}

data class LiveAudioLevels(
    val media: Int = 0,
    val mediaMin: Int = 0,
    val mediaMax: Int = 15,
    val ring: Int = 0,
    val ringMin: Int = 0,
    val ringMax: Int = 15,
    val notification: Int = 0,
    val notificationMin: Int = 0,
    val notificationMax: Int = 15,
    val alarm: Int = 0,
    val alarmMin: Int = 0,
    val alarmMax: Int = 15,
    val ringerMode: Int = AudioManager.RINGER_MODE_NORMAL,
)
