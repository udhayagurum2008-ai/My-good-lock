package com.example.services

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.example.data.model.GestureSide
import com.example.data.model.RingerModeHelper
import com.example.data.model.VolumePanelConfig
import com.example.data.repository.Phase3Repository

/**
 * Floating translucent Dark Utility Studio volume panel overlay.
 * Triggered from Edge Gestures, Side Panel, or the in-app Preview button.
 * Instantly removed on Pause all, screen off, or auto-dismiss timeout.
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

    private val dismissRunnable = Runnable { hide() }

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
            dp(264),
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
            onFeedback?.invoke("Could not open floating volume panel.")
            return
        }
        panelView = root
        resetAutoDismiss()
    }

    fun hide() {
        handler.removeCallbacks(dismissRunnable)
        val v = panelView ?: return
        runCatching { windowManager.removeViewImmediate(v) }
        panelView = null
    }

    private fun resetAutoDismiss() {
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, currentDismissDelayMs)
    }

    private fun buildPanelView(config: VolumePanelConfig): View {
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

        // Header row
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

        // Stream sliders
        val mediaSeekRef = arrayOfNulls<SeekBar>(1)
        val streams = listOf(
            StreamSpec("Media", AudioManager.STREAM_MUSIC, levels.media, levels.mediaMax),
            StreamSpec("Ring", AudioManager.STREAM_RING, levels.ring, levels.ringMax),
            StreamSpec("Notifications", AudioManager.STREAM_NOTIFICATION, levels.notification, levels.notificationMax),
            StreamSpec("Alarm", AudioManager.STREAM_ALARM, levels.alarm, levels.alarmMax),
        )

        streams.forEach { spec ->
            val slider = addStreamRow(container, spec, config.showStreamLabels)
            if (spec.streamType == AudioManager.STREAM_MUSIC) {
                mediaSeekRef[0] = slider
            }
        }

        // Quick action pill row (Ringer cycle & Mute media)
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
                        // Fall back cleanly if Silent requires DND access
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
                actionsRow.addView(
                    ringerPill,
                    LinearLayout.LayoutParams(0, dp(42), 1f).apply {
                        if (config.showQuickMuteButton) marginEnd = dp(8)
                    },
                )
            }

            if (config.showQuickMuteButton) {
                var mediaMuted = levels.media == 0
                val mutePill = createPillButton(if (mediaMuted) "Unmute" else "Mute media") { tv ->
                    if (!mediaMuted) {
                        val cur = phase3Repository.readLiveAudioLevels().media
                        if (cur > 0) lastNonZeroMediaVolume = cur
                        phase3Repository.setStreamVolume(AudioManager.STREAM_MUSIC, 0)
                        mediaSeekRef[0]?.progress = 0
                        mediaMuted = true
                        tv.text = "Unmute"
                    } else {
                        val restore = lastNonZeroMediaVolume.coerceAtLeast(3)
                        phase3Repository.setStreamVolume(AudioManager.STREAM_MUSIC, restore)
                        mediaSeekRef[0]?.progress = restore
                        mediaMuted = false
                        tv.text = "Mute media"
                    }
                }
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
    ): SeekBar {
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
                        phase3Repository.setStreamVolume(spec.streamType, progress)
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
        return seekBar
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
