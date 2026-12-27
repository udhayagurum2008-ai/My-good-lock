package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeMute
import androidx.compose.material.icons.automirrored.rounded.VolumeOff
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.PhoneInTalk
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.R
import com.example.core.AppLog
import com.example.core.MotionUtils
import com.example.data.model.GestureSide
import com.example.data.model.LiveAudioLevels
import com.example.data.model.RingerModeHelper
import com.example.data.model.VolumePanelConfig
import com.example.data.repository.Phase3Repository
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.MyGoodLockTheme
import com.example.ui.theme.OverlayBorder
import com.example.ui.theme.OverlaySurface
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.flow.MutableStateFlow
import kotlin.math.roundToInt

/**
 * Glassmorphic floating Compose volume panel overlay hosted with [OverlayLifecycleOwner].
 * - Live AudioManager sliders honoring getStreamMinVolume/getStreamMaxVolume.
 * - 1-tap Ring/Vibrate/Silent toggle guarded by Notification Policy access.
 * - 300ms outside-touch cooldown + 4s default auto-dismiss reset on every touch/drag.
 */
class VolumePanelOverlayController(
    private val context: Context,
    private val overlayManager: OverlayWindowManager,
    private val phase3Repository: Phase3Repository,
    private val onFeedback: ((String) -> Unit)? = null,
) {
    private val handler = Handler(Looper.getMainLooper())
    private val levelsFlow = MutableStateFlow(LiveAudioLevels())
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var currentDismissDelayMs: Long = 4_000L
    private var openedAtElapsedMs: Long = 0L
    private var lastNonZeroMediaVolume: Int = 5
    private var receiverRegistered = false

    private val dismissRunnable = Runnable { hide() }

    private val volumeSyncReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            levelsFlow.value = phase3Repository.readLiveAudioLevels()
        }
    }

    val isShowing: Boolean
        get() = overlayManager.isAttached(TAG_PANEL)

    fun show(
        config: VolumePanelConfig,
        useAccessibilityOverlay: Boolean,
    ) {
        overlayManager.runOnMain {
            hideInternal()
            currentDismissDelayMs = config.autoDismissMs.coerceIn(2_000L, 12_000L)
            openedAtElapsedMs = SystemClock.elapsedRealtime()
            val initialLevels = phase3Repository.readLiveAudioLevels()
            if (initialLevels.media > 0) lastNonZeroMediaVolume = initialLevels.media
            levelsFlow.value = initialLevels

            val themedContext = ContextThemeWrapper(context, R.style.Theme_MyGoodLock)
            val lifecycleOwner = OverlayLifecycleOwner()

            val container = object : FrameLayout(themedContext) {
                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    if (ev.actionMasked == MotionEvent.ACTION_OUTSIDE) {
                        if (SystemClock.elapsedRealtime() - openedAtElapsedMs >= OUTSIDE_COOLDOWN_MS) {
                            hide()
                        }
                        return true
                    }
                    resetAutoDismiss()
                    return super.dispatchTouchEvent(ev)
                }
            }

            val composeView = ComposeView(themedContext).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    MyGoodLockTheme(followWallpaperAccent = false) {
                        val levels by levelsFlow.collectAsStateWithLifecycle()
                        VolumePanelOverlayContent(
                            levels = levels,
                            config = config,
                            onClose = { hide() },
                            onStreamChange = { streamType, newValue ->
                                resetAutoDismiss()
                                val ok = phase3Repository.setStreamVolume(streamType, newValue)
                                if (!ok) {
                                    onFeedback?.invoke("Allow Do Not Disturb access in Sound Modes to mute Ring/Notifications.")
                                }
                                val updated = phase3Repository.readLiveAudioLevels()
                                if (updated.media > 0) lastNonZeroMediaVolume = updated.media
                                levelsFlow.value = updated
                            },
                            onCycleRinger = {
                                resetAutoDismiss()
                                val next = RingerModeHelper.next(levelsFlow.value.ringerMode)
                                val ok = phase3Repository.setRingerModeSafe(next)
                                if (!ok) {
                                    val fallback = if (next == AudioManager.RINGER_MODE_SILENT) {
                                        AudioManager.RINGER_MODE_VIBRATE
                                    } else {
                                        next
                                    }
                                    phase3Repository.setRingerModeSafe(fallback)
                                    onFeedback?.invoke("Silent mode needs Do Not Disturb access.")
                                }
                                levelsFlow.value = phase3Repository.readLiveAudioLevels()
                            },
                            onToggleMediaMute = {
                                resetAutoDismiss()
                                val current = levelsFlow.value
                                val target = if (current.media > current.mediaMin) {
                                    lastNonZeroMediaVolume = current.media
                                    current.mediaMin
                                } else {
                                    lastNonZeroMediaVolume.coerceIn(current.mediaMin, current.mediaMax)
                                }
                                phase3Repository.setStreamVolume(AudioManager.STREAM_MUSIC, target)
                                levelsFlow.value = phase3Repository.readLiveAudioLevels()
                            },
                        )
                    }
                }
            }
            container.addView(
                composeView,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.WRAP_CONTENT,
                ),
            )

            try {
                lifecycleOwner.attachTo(container)
            } catch (t: Throwable) {
                AppLog.e("VolumePanel", "OverlayLifecycleOwner attach failed", t)
                lifecycleOwner.detach()
                onFeedback?.invoke("Could not open floating volume panel.")
                return@runOnMain
            }

            val overlayType = if (useAccessibilityOverlay) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }
            val params = WindowManager.LayoutParams(
                dp(280),
                WindowManager.LayoutParams.WRAP_CONTENT,
                overlayType,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = (if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END) or
                    Gravity.CENTER_VERTICAL
                x = dp(12)
            }

            val added = overlayManager.add(TAG_PANEL, container, params)
            if (!added) {
                lifecycleOwner.detach()
                onFeedback?.invoke("Could not open floating volume panel.")
                return@runOnMain
            }

            activeLifecycleOwner = lifecycleOwner
            registerSyncReceiver()
            if (!MotionUtils.shouldReduceMotion(context)) {
                val fromX = if (config.side == GestureSide.LEFT) -dp(40).toFloat() else dp(40).toFloat()
                container.translationX = fromX
                container.alpha = 0f
                container.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(190L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
            resetAutoDismiss()
        }
    }

    fun hide() {
        overlayManager.runOnMain { hideInternal() }
    }

    private fun hideInternal() {
        handler.removeCallbacks(dismissRunnable)
        unregisterSyncReceiver()
        activeLifecycleOwner?.detach()
        activeLifecycleOwner = null
        overlayManager.remove(TAG_PANEL)
    }

    private fun registerSyncReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        receiverRegistered = try {
            ContextCompat.registerReceiver(
                context,
                volumeSyncReceiver,
                filter,
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            true
        } catch (t: Throwable) {
            AppLog.w("VolumePanel", "registerSyncReceiver failed", t)
            false
        }
    }

    private fun unregisterSyncReceiver() {
        if (!receiverRegistered) return
        try {
            context.unregisterReceiver(volumeSyncReceiver)
        } catch (t: Throwable) {
            AppLog.w("VolumePanel", "unregisterSyncReceiver failed", t)
        }
        receiverRegistered = false
    }

    private fun resetAutoDismiss() {
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, currentDismissDelayMs)
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics,
    ).roundToInt()

    companion object {
        private const val TAG_PANEL = "custom_volume_panel"
        private const val OUTSIDE_COOLDOWN_MS = 300L
    }
}

@Composable
private fun VolumePanelOverlayContent(
    levels: LiveAudioLevels,
    config: VolumePanelConfig,
    onClose: () -> Unit,
    onStreamChange: (Int, Int) -> Unit,
    onCycleRinger: () -> Unit,
    onToggleMediaMute: () -> Unit,
) {
    Surface(
        color = OverlaySurface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, OverlayBorder),
        shadowElevation = 16.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Volume",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = onClose, modifier = Modifier.size(34.dp)) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close volume panel",
                        tint = TextSecondary,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }

            OverlayStreamSlider(
                label = "Media",
                icon = Icons.AutoMirrored.Rounded.VolumeUp,
                value = levels.media,
                min = levels.mediaMin,
                max = levels.mediaMax,
                showLabel = config.showStreamLabels,
                onChange = { onStreamChange(AudioManager.STREAM_MUSIC, it) },
            )
            OverlayStreamSlider(
                label = "Ring",
                icon = Icons.Rounded.PhoneInTalk,
                value = levels.ring,
                min = levels.ringMin,
                max = levels.ringMax,
                showLabel = config.showStreamLabels,
                onChange = { onStreamChange(AudioManager.STREAM_RING, it) },
            )
            OverlayStreamSlider(
                label = "Notifications",
                icon = Icons.Rounded.Notifications,
                value = levels.notification,
                min = levels.notificationMin,
                max = levels.notificationMax,
                showLabel = config.showStreamLabels,
                onChange = { onStreamChange(AudioManager.STREAM_NOTIFICATION, it) },
            )
            OverlayStreamSlider(
                label = "Alarm",
                icon = Icons.Rounded.Alarm,
                value = levels.alarm,
                min = levels.alarmMin,
                max = levels.alarmMax,
                showLabel = config.showStreamLabels,
                onChange = { onStreamChange(AudioManager.STREAM_ALARM, it) },
            )

            if (config.showRingerToggle || config.showQuickMuteButton) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    if (config.showRingerToggle) {
                        val ringerIcon = when (levels.ringerMode) {
                            AudioManager.RINGER_MODE_VIBRATE -> Icons.Rounded.Vibration
                            AudioManager.RINGER_MODE_SILENT -> Icons.AutoMirrored.Rounded.VolumeOff
                            else -> Icons.Rounded.Notifications
                        }
                        FilledTonalButton(
                            onClick = onCycleRinger,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(ringerIcon, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(RingerModeHelper.label(levels.ringerMode), fontSize = 12.sp, maxLines = 1)
                        }
                    }
                    if (config.showQuickMuteButton) {
                        val isMuted = levels.media <= levels.mediaMin
                        OutlinedButton(
                            onClick = onToggleMediaMute,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(
                                if (isMuted) Icons.AutoMirrored.Rounded.VolumeUp else Icons.AutoMirrored.Rounded.VolumeMute,
                                contentDescription = null,
                                modifier = Modifier.size(16.dp),
                            )
                            Spacer(modifier = Modifier.width(4.dp))
                            Text(if (isMuted) "Unmute" else "Mute", fontSize = 12.sp, maxLines = 1)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun OverlayStreamSlider(
    label: String,
    icon: ImageVector,
    value: Int,
    min: Int,
    max: Int,
    showLabel: Boolean,
    onChange: (Int) -> Unit,
) {
    val safeMax = max.coerceAtLeast(min + 1)
    val pct = (((value - min).coerceAtLeast(0).toFloat() / (safeMax - min).coerceAtLeast(1)) * 100f)
        .roundToInt()
        .coerceIn(0, 100)

    Column(verticalArrangement = Arrangement.spacedBy(0.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = CyanTeal, modifier = Modifier.size(16.dp))
            Spacer(modifier = Modifier.width(6.dp))
            if (showLabel) {
                Text(label, fontSize = 12.sp, color = TextPrimary, modifier = Modifier.weight(1f))
            } else {
                Spacer(modifier = Modifier.weight(1f))
            }
            Text(
                text = "$pct%",
                fontSize = 11.sp,
                color = CyanTeal,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = value.coerceIn(min, safeMax).toFloat(),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = min.toFloat()..safeMax.toFloat(),
            colors = SliderDefaults.colors(
                thumbColor = CyanTeal,
                activeTrackColor = CyanTeal,
                inactiveTrackColor = SoftCharcoal,
            ),
            modifier = Modifier.fillMaxWidth(),
        )
    }
}
