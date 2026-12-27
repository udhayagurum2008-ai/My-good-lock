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
import android.os.Build
import android.os.Handler
import android.os.Looper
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
import com.example.core.MotionUtils
import com.example.data.model.GestureSide
import com.example.data.model.RingerModeHelper
import com.example.data.model.VolumePanelConfig
import com.example.data.repository.Phase3Repository

/**
 * Floating translucent Dark Utility Studio volume panel overlay with real-time
 * AudioManager stream step sync (via temporary BroadcastReceiver while visible),
 * 1-tap Ring/Vibrate/Silent toggle guarded by DND policy check, and MotionUtils animations.
 */
class VolumePanelOverlayController(
    private val context: Context,
    private val phase3Repository: Phase3Repository,
    private val onFeedback: ((String) -> Unit)? = null,
) {
    private val windowManager = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private val handler = Handler(Looper.getMainLooper())
    private var panelView: View? = null
    private var currentDismissDelayMs: Long = 5_000L
    private var lastNonZeroMediaVolume: Int = 5
    private var receiverRegistered = false

    private val streamSeekBars = mutableMapOf<Int, Pair<SeekBar, TextView>>()
    private var ringerButtonRef: TextView? = null
    private var muteButtonRef: TextView? = null

    private val dismissRunnable = Runnable { hide() }

    private val volumeSyncReceiver = object : BroadcastReceiver() {
        override fun onReceive(ctx: Context?, intent: Intent?) {
            syncLiveLevelsToUi()
        }
    }

    val isShowing: Boolean
        get() = panelView != null

    fun show(
        config: VolumePanelConfig,
        useAccessibilityOverlay: Boolean,
    ) {
        hide()
        currentDismissDelayMs = config.autoDismissMs.coerceIn(2_000L, 12_000L)

        val root = buildPanelView(config)
        val overlayType = if (useAccessibilityOverlay) {
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
        } else {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        }

        val params = WindowManager.LayoutParams(
            dp(268),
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

        val added = runCatching {
            windowManager.addView(root, params)
            true
        }.getOrDefault(false)
        if (!added) {
            streamSeekBars.clear()
            ringerButtonRef = null
            muteButtonRef = null
            onFeedback?.invoke("Could not open floating volume panel.")
            return
        }
        panelView = root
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

    fun hide() {
        handler.removeCallbacks(dismissRunnable)
        unregisterSyncReceiver()
        streamSeekBars.clear()
        ringerButtonRef = null
        muteButtonRef = null
        val v = panelView ?: return
        runCatching { v.animate().cancel() }
        runCatching { windowManager.removeViewImmediate(v) }
        panelView = null
    }

    private fun registerSyncReceiver() {
        if (receiverRegistered) return
        val filter = IntentFilter().apply {
            addAction("android.media.VOLUME_CHANGED_ACTION")
            addAction(AudioManager.RINGER_MODE_CHANGED_ACTION)
        }
        receiverRegistered = runCatching {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.registerReceiver(context, volumeSyncReceiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
            } else {
                context.registerReceiver(volumeSyncReceiver, filter)
            }
            true
        }.getOrDefault(false)
    }

    private fun unregisterSyncReceiver() {
        if (!receiverRegistered) return
        runCatching { context.unregisterReceiver(volumeSyncReceiver) }
        receiverRegistered = false
    }

    private fun syncLiveLevelsToUi() {
        val levels = phase3Repository.readLiveAudioLevels()
        val pairs = mapOf(
            AudioManager.STREAM_MUSIC to (levels.media to levels.mediaMax),
            AudioManager.STREAM_RING to (levels.ring to levels.ringMax),
            AudioManager.STREAM_NOTIFICATION to (levels.notification to levels.notificationMax),
            AudioManager.STREAM_ALARM to (levels.alarm to levels.alarmMax),
        )
        pairs.forEach { (stream, valueMax) ->
            val ui = streamSeekBars[stream] ?: return@forEach
            ui.first.progress = valueMax.first
            val pct = ((valueMax.first * 100f) / valueMax.second.coerceAtLeast(1)).toInt()
            ui.second.text = "$pct%"
        }
        ringerButtonRef?.text = "Ringer: ${RingerModeHelper.label(levels.ringerMode)}"
        muteButtonRef?.text = if (levels.media == 0) "Unmute" else "Mute media"
    }

    private fun resetAutoDismiss() {
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, currentDismissDelayMs)
    }

    private fun buildPanelView(config: VolumePanelConfig): View {
        streamSeekBars.clear()
        val levels = phase3Repository.readLiveAudioLevels()
        if (levels.media > 0) lastNonZeroMediaVolume = levels.media

        val cardBg = GradientDrawable().apply {
            setColor(Color.parseColor("#E6161922"))
            cornerRadius = dp(24).toFloat()
            setStroke(dp(1), Color.parseColor("#33FFFFFF"))
        }

        val container = object : LinearLayout(context) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                if (ev.action == MotionEvent.ACTION_OUTSIDE) {
                    hide()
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
            StreamSpec("Media", AudioManager.STREAM_MUSIC, levels.media, levels.mediaMax),
            StreamSpec("Ring", AudioManager.STREAM_RING, levels.ring, levels.ringMax),
            StreamSpec("Notifications", AudioManager.STREAM_NOTIFICATION, levels.notification, levels.notificationMax),
            StreamSpec("Alarm", AudioManager.STREAM_ALARM, levels.alarm, levels.alarmMax),
        )

        streams.forEach { spec ->
            val pair = addStreamRow(container, spec, config.showStreamLabels)
            streamSeekBars[spec.streamType] = pair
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
                val mutePill = createPillButton(if (levels.media == 0) "Unmute" else "Mute media") { tv ->
                    val cur = phase3Repository.readLiveAudioLevels().media
                    if (cur > 0) {
                        lastNonZeroMediaVolume = cur
                        phase3Repository.setStreamVolume(AudioManager.STREAM_MUSIC, 0)
                        tv.text = "Unmute"
                    } else {
                        val restore = lastNonZeroMediaVolume.coerceAtLeast(3)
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
    ): Pair<SeekBar, TextView> {
        val wrapper = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(8) }
        }

        val valueLabel = TextView(context).apply {
            val pct = ((spec.current * 100f) / spec.max).toInt()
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
            max = spec.max
            progress = spec.current
            progressTintList = ColorStateList.valueOf(Color.parseColor("#4FD1C5"))
            thumbTintList = ColorStateList.valueOf(Color.parseColor("#4FD1C5"))
            progressBackgroundTintList = ColorStateList.valueOf(Color.parseColor("#272C3A"))
            minimumHeight = dp(36)
            setOnSeekBarChangeListener(
                object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(sb: SeekBar?, progress: Int, fromUser: Boolean) {
                        if (!fromUser) return
                        resetAutoDismiss()
                        val applied = phase3Repository.setStreamVolume(spec.streamType, progress)
                        if (!applied) {
                            onFeedback?.invoke("Allow Do Not Disturb access to silence Ring/Notifications.")
                            syncLiveLevelsToUi()
                            return
                        }
                        val pct = ((progress * 100f) / spec.max).toInt()
                        valueLabel.text = "$pct%"
                        if (spec.streamType == AudioManager.STREAM_MUSIC && progress > 0) {
                            lastNonZeroMediaVolume = progress
                        }
                    }

                    override fun onStartTrackingTouch(sb: SeekBar?) = resetAutoDismiss()
                    override fun onStopTrackingTouch(sb: SeekBar?) = resetAutoDismiss()
                },
            )
        }
        wrapper.addView(seekBar)
        parent.addView(wrapper)
        return seekBar to valueLabel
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

    private data class StreamSpec(
        val label: String,
        val streamType: Int,
        val current: Int,
        val max: Int,
    )
}
