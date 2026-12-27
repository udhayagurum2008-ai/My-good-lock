package com.example.services

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import androidx.core.content.ContextCompat
import com.example.core.AppLog
import com.example.core.MotionUtils
import com.example.data.model.GestureSide
import com.example.data.model.RingerModeHelper
import com.example.data.model.VolumePanelConfig
import com.example.data.repository.Phase3Repository

/**
 * Floating translucent Dark Utility Studio volume panel overlay using [OverlayWindowManager].
 * Features:
 * - Real-time AudioManager sync honoring getStreamMinVolume/getStreamMaxVolume.
 * - 300ms outside-touch cooldown so opening taps never flicker-dismiss the panel.
 * - 4-second default inactivity auto-dismiss reset on every touch/drag.
 */
class VolumePanelOverlayController(
    private val context: Context,
    private val overlayManager: OverlayWindowManager,
    private val phase3Repository: Phase3Repository,
    private val onFeedback: ((String) -> Unit)? = null,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var currentDismissDelayMs: Long = 4_000L
    private var openedAtElapsedMs: Long = 0L
    private var lastNonZeroMediaVolume: Int = 5
    private var receiverRegistered = false

    private val streamSeekBars = mutableMapOf<Int, StreamUi>()
    private var ringerButtonRef: TextView? = null
    private var muteButtonRef: TextView? = null

    private val dismissRunnable = Runnable { hide() }

    private val volumeSyncReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            syncLiveLevelsToUi()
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

            val root = buildPanelView(config)
            val overlayType = if (useAccessibilityOverlay) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }

            val params = WindowManager.LayoutParams(
                dp(272),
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

            val added = overlayManager.add(TAG_PANEL, root, params)
            if (!added) {
                streamSeekBars.clear()
                ringerButtonRef = null
                muteButtonRef = null
                onFeedback?.invoke("Could not open floating volume panel.")
                return@runOnMain
            }
            registerSyncReceiver()
            if (!MotionUtils.shouldReduceMotion(context)) {
                val fromX = if (config.side == GestureSide.LEFT) -dp(40).toFloat() else dp(40).toFloat()
                root.translationX = fromX
                root.alpha = 0f
                root.animate()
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
        streamSeekBars.clear()
        ringerButtonRef = null
        muteButtonRef = null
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

    private fun syncLiveLevelsToUi() {
        val levels = phase3Repository.readLiveAudioLevels()
        val values = mapOf(
            AudioManager.STREAM_MUSIC to Triple(levels.media, levels.mediaMin, levels.mediaMax),
            AudioManager.STREAM_RING to Triple(levels.ring, levels.ringMin, levels.ringMax),
            AudioManager.STREAM_NOTIFICATION to Triple(levels.notification, levels.notificationMin, levels.notificationMax),
            AudioManager.STREAM_ALARM to Triple(levels.alarm, levels.alarmMin, levels.alarmMax),
        )
        values.forEach { (stream, triple) ->
            val ui = streamSeekBars[stream] ?: return@forEach
            val (cur, minV, maxV) = triple
            val span = (maxV - minV).coerceAtLeast(1)
            ui.seekBar.progress = (cur - minV).coerceIn(0, span)
            val pct = (((cur - minV).coerceAtLeast(0) * 100f) / span).toInt()
            ui.valueLabel.text = "$pct%"
        }
        ringerButtonRef?.text = "Ringer: ${RingerModeHelper.label(levels.ringerMode)}"
        muteButtonRef?.text = if (levels.media <= levels.mediaMin) "Unmute" else "Mute media"
    }

    private fun resetAutoDismiss() {
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, currentDismissDelayMs)
    }

    private fun buildPanelView(config: VolumePanelConfig): View {
        streamSeekBars.clear()
        val levels = phase3Repository.readLiveAudioLevels()
        if (levels.media > levels.mediaMin) lastNonZeroMediaVolume = levels.media

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E6161922"))
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }

        val container = object : LinearLayout(context) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    if (SystemClock.elapsedRealtime() - openedAtElapsedMs >= OUTSIDE_COOLDOWN_MS) {
                        hide()
                    }
                    return true
                }
                resetAutoDismiss()
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            background = cardBg
            setPadding(dp(16), dp(14), dp(16), dp(14))
        }

        val header = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }
        val title = TextView(context).apply {
            text = "Volume"
            setTextColor(Color.parseColor("#F3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeBtn = TextView(context).apply {
            text = "Done"
            setTextColor(Color.parseColor("#4FD1C5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            minimumWidth = dp(48)
            minimumHeight = dp(40)
            setOnClickListener { hide() }
        }
        header.addView(title)
        header.addView(closeBtn)
        container.addView(header)

        val streams = listOf(
            StreamSpec("Media", AudioManager.STREAM_MUSIC, levels.media, levels.mediaMin, levels.mediaMax),
            StreamSpec("Ring", AudioManager.STREAM_RING, levels.ring, levels.ringMin, levels.ringMax),
            StreamSpec("Notifications", AudioManager.STREAM_NOTIFICATION, levels.notification, levels.notificationMin, levels.notificationMax),
            StreamSpec("Alarm", AudioManager.STREAM_ALARM, levels.alarm, levels.alarmMin, levels.alarmMax),
        )

        streams.forEach { spec ->
            streamSeekBars[spec.streamType] = addStreamRow(container, spec, config.showStreamLabels)
        }

        if (config.showRingerToggle || config.showQuickMuteButton) {
            val actionsRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                layoutParams = LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT,
                    LinearLayout.LayoutParams.WRAP_CONTENT,
                ).apply { topMargin = dp(10) }
            }

            if (config.showRingerToggle) {
                var currentMode = levels.ringerMode
                val ringerPill = createPillButton("Ringer: ${RingerModeHelper.label(currentMode)}") { tv ->
                    val nextMode = RingerModeHelper.next(currentMode)
                    val ok = phase3Repository.setRingerModeSafe(nextMode)
                    if (ok) {
                        currentMode = nextMode
                        tv.text = "Ringer: ${RingerModeHelper.label(nextMode)}"
                    } else {
                        val fallback = if (nextMode == AudioManager.RINGER_MODE_SILENT) {
                            AudioManager.RINGER_MODE_NORMAL
                        } else {
                            AudioManager.RINGER_MODE_VIBRATE
                        }
                        if (phase3Repository.setRingerModeSafe(fallback)) {
                            currentMode = fallback
                            tv.text = "Ringer: ${RingerModeHelper.label(fallback)}"
                        }
                        onFeedback?.invoke("Allow Do Not Disturb access for Silent mode.")
                    }
                }
                ringerButtonRef = ringerPill
                actionsRow.addView(
                    ringerPill,
                    LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                        if (config.showQuickMuteButton) marginEnd = dp(8)
                    },
                )
            }

            if (config.showQuickMuteButton) {
                val mutePill = createPillButton(if (levels.media <= levels.mediaMin) "Unmute" else "Mute media") { tv ->
                    val live = phase3Repository.readLiveAudioLevels()
                    if (live.media > live.mediaMin) {
                        lastNonZeroMediaVolume = live.media
                        phase3Repository.setStreamVolume(AudioManager.STREAM_MUSIC, live.mediaMin)
                        tv.text = "Unmute"
                    } else {
                        val restore = lastNonZeroMediaVolume.coerceAtLeast(live.mediaMin + 3)
                        phase3Repository.setStreamVolume(AudioManager.STREAM_MUSIC, restore)
                        tv.text = "Mute media"
                    }
                    syncLiveLevelsToUi()
                }
                muteButtonRef = mutePill
                actionsRow.addView(
                    mutePill,
                    LinearLayout.LayoutParams(0, dp(42), 1f),
                )
            }

            container.addView(actionsRow)
        }

        return container
    }

    private fun addStreamRow(
        parent: LinearLayout,
        spec: StreamSpec,
        showLabel: Boolean,
    ): StreamUi {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }
        val span = (spec.max - spec.min).coerceAtLeast(1)

        val valueLabel = TextView(context).apply {
            val pct = (((spec.current - spec.min).coerceAtLeast(0) * 100f) / span).toInt()
            text = "$pct%"
            setTextColor(Color.parseColor("#9CA3AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        }

        if (showLabel) {
            val labelRow = LinearLayout(context).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val name = TextView(context).apply {
                text = spec.label
                setTextColor(Color.parseColor("#F3F4F6"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
            }
            labelRow.addView(name)
            labelRow.addView(valueLabel)
            wrapper.addView(labelRow)
        }

        val seekBar = SeekBar(context).apply {
            max = span
            progress = (spec.current - spec.min).coerceIn(0, span)
            progressTintList = ColorStateList.valueOf(Color.parseColor("#4FD1C5"))
            thumbTintList = ColorStateList.valueOf(Color.parseColor("#4FD1C5"))
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#272C3A"))
            minimumHeight = dp(36)
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        resetAutoDismiss()
                        val targetVolume = spec.min + progress
                        val applied = phase3Repository.setStreamVolume(spec.streamType, targetVolume)
                        if (!applied) {
                            onFeedback?.invoke("Allow Do Not Disturb access to silence Ring/Notifications.")
                            syncLiveLevelsToUi()
                            return
                        }
                        val pct = ((progress * 100f) / span).toInt()
                        valueLabel.text = "$pct%"
                        if (spec.streamType == AudioManager.STREAM_MUSIC && targetVolume > spec.min) {
                            lastNonZeroMediaVolume = targetVolume
                        }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) = resetAutoDismiss()
                    override fun onStopTrackingTouch(sb: SeekBar?) = resetAutoDismiss()
                },
            )
        }
        wrapper.addView(seekBar)
        parent.addView(wrapper)
        return StreamUi(seekBar, valueLabel)
    }

    private fun createPillButton(label: String, onClick: (TextView) -> Unit): TextView {
        val bg = GradientDrawable().apply {
            setColor(Color.parseColor("#1E222E"))
            cornerRadius = dp(14).toFloat()
            setStroke(dp(1), Color.parseColor("#272C3A"))
        }
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor("#F3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = bg
            maxLines = 1
            setOnClickListener {
                resetAutoDismiss()
                onClick(this)
            }
        }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics,
    ).toInt()

    private data class StreamUi(val seekBar: SeekBar, val valueLabel: TextView)
    private data class StreamSpec(
        val label: String,
        val streamType: Int,
        val current: Int,
        val min: Int,
        val max: Int,
    )

    companion object {
        const val TAG_PANEL = "volume_panel_overlay"
        private const val OUTSIDE_COOLDOWN_MS = 300L
    }
}
