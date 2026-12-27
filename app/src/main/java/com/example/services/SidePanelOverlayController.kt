package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.R
import com.example.core.AppIconCache
import com.example.core.MotionUtils
import com.example.core.SystemActionExecutor
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.GestureSide
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
import com.example.data.model.SidePanelKinds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Slim edge tab + slide-out Dark Utility Studio glass Side Panel overlay displaying
 * favorite apps (cached via AppIconCache LRU) & crisp quick tools.
 * Outside tap, Back key, Pause all, or screen off dismisses cleanly.
 */
class SidePanelOverlayController(
    private val service: AccessibilityService,
    private val actionExecutor: SystemActionExecutor,
    private val iconCache: AppIconCache,
    private val scope: CoroutineScope,
    private val onFeedback: (String) -> Unit,
) {
    private val windowManager = service.getSystemService(Context.WINDOW_SERVICE) as WindowManager

    private var tabView: View? = null
    private var panelBackdropView: View? = null

    private var config: SidePanelConfig = SidePanelConfig()
    private var items: List<SidePanelItemEntity> = emptyList()
    private var shouldShowTab: Boolean = false

    fun updateState(
        enabled: Boolean,
        isPaused: Boolean,
        isScreenOn: Boolean,
        config: SidePanelConfig,
        items: List<SidePanelItemEntity>,
    ) {
        this.config = config
        this.items = items
        this.shouldShowTab = enabled && !isPaused && isScreenOn && config.showTab

        if (!enabled || isPaused || !isScreenOn) {
            removeAll()
            return
        }
        if (!config.showTab) {
            removeTab()
            return
        }

        attachOrUpdateTab()
    }

    private fun attachOrUpdateTab() {
        val params = buildTabParams()
        val existing = tabView
        if (existing != null && existing.isAttachedToWindow) {
            applyTabVisuals(existing)
            runCatching { windowManager.updateViewLayout(existing, params) }
            return
        }

        val view = createTabView()
        val added = runCatching {
            windowManager.addView(view, params)
            true
        }.getOrDefault(false)
        if (added) {
            tabView = view
        }
    }

    private fun buildTabParams(): WindowManager.LayoutParams {
        val screenHeight = currentScreenHeightPx()
        val tabHeightPx = dpToPx(config.tabHeightDp).coerceAtLeast(dpToPx(48f))
        val tabWidthPx = dpToPx(config.tabWidthDp.coerceAtLeast(2f) + 15f)
        val centerY = (screenHeight * config.verticalPositionPercent).roundToInt()
        val topY = (centerY - tabHeightPx / 2).coerceIn(0, (screenHeight - tabHeightPx).coerceAtLeast(0))

        return WindowManager.LayoutParams(
            tabWidthPx,
            tabHeightPx,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        ).apply {
            gravity = if (config.side == GestureSide.LEFT) {
                Gravity.TOP or Gravity.START
            } else {
                Gravity.TOP or Gravity.END
            }
            x = 0
            y = topY
        }
    }

    private fun createTabView(): View {
        val container = FrameLayout(service).apply {
            contentDescription = "Open side panel"
            setOnClickListener { openPanel() }
        }
        val bar = View(service)
        val barLp = FrameLayout.LayoutParams(
            dpToPx(config.tabWidthDp.coerceIn(2f, 12f)),
            FrameLayout.LayoutParams.MATCH_PARENT,
            if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END,
        )
        container.addView(bar, barLp)
        applyTabVisuals(container)
        return container
    }

    private fun applyTabVisuals(container: View) {
        val bar = (container as? FrameLayout)?.getChildAt(0) ?: return
        val alphaInt = ((1f - config.transparencyPercent.coerceIn(0f, 1f)) * 255).roundToInt()
        val baseColor = config.tabColorHex.toInt()
        bar.background = if (alphaInt <= 0) {
            null
        } else {
            GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                val r = dpToPx(6f).toFloat()
                cornerRadii = if (config.side == GestureSide.LEFT) {
                    floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
                } else {
                    floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
                }
                setColor(
                    Color.argb(
                        alphaInt,
                        Color.red(baseColor),
                        Color.green(baseColor),
                        Color.blue(baseColor),
                    ),
                )
            }
        }
        val lp = bar.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.width = dpToPx(config.tabWidthDp.coerceIn(2f, 12f))
        lp.gravity = if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END
        bar.layoutParams = lp
    }

    fun openPanel() {
        closePanel()
        // Focusable backdrop ONLY while open so hardware/gesture Back dismisses cleanly.
        val backdrop = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closePanel()
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
            setBackgroundColor(Color.argb(120, 0, 0, 0))
            setOnClickListener { closePanel() }
        }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(12f)
            setPadding(pad, pad, pad, pad)
            elevation = dpToPx(12f).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(24f).toFloat()
                setColor(Color.parseColor("#E6161922"))
                setStroke(dpToPx(1f), Color.parseColor("#33FFFFFF"))
            }
            setOnClickListener { }
        }

        val headerRow = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dpToPx(6f), dpToPx(2f), dpToPx(2f), dpToPx(8f))
        }
        val title = TextView(service).apply {
            text = "Side Panel"
            setTextColor(Color.parseColor("#F3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 15f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }
        val closeIcon = TextView(service).apply {
            text = "×"
            setTextColor(Color.parseColor("#9CA3AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            minimumWidth = dpToPx(36f)
            minimumHeight = dpToPx(36f)
            setOnClickListener { closePanel() }
        }
        headerRow.addView(title)
        headerRow.addView(closeIcon)
        card.addView(headerRow)

        val listContainer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (items.isEmpty()) {
            val emptyText = TextView(service).apply {
                text = "Add apps or tools inside My Good Lock."
                setTextColor(Color.parseColor("#9CA3AF"))
                setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
                setPadding(dpToPx(6f), dpToPx(8f), dpToPx(6f), dpToPx(8f))
            }
            listContainer.addView(emptyText)
        } else {
            items.forEach { item ->
                listContainer.addView(buildPanelItemRow(item))
            }
        }

        val scroll = ScrollView(service).apply {
            isVerticalScrollBarEnabled = false
            addView(
                listContainer,
                ViewGroup.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        card.addView(
            scroll,
            LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ),
        )

        val screenHeight = currentScreenHeightPx()
        val cardParams = FrameLayout.LayoutParams(
            dpToPx(204f),
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            gravity = if (config.side == GestureSide.LEFT) {
                Gravity.CENTER_VERTICAL or Gravity.START
            } else {
                Gravity.CENTER_VERTICAL or Gravity.END
            }
            marginStart = dpToPx(12f)
            marginEnd = dpToPx(12f)
        }
        card.minimumHeight = dpToPx(96f)
        val maxHeight = (screenHeight * 0.65f).roundToInt()
        if (items.size > 7) {
            scroll.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxHeight,
            )
        }

        backdrop.addView(card, cardParams)

        val backdropParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )

        val added = runCatching {
            windowManager.addView(backdrop, backdropParams)
            true
        }.getOrDefault(false)
        if (added) {
            panelBackdropView = backdrop
            backdrop.requestFocus()
            if (!MotionUtils.shouldReduceMotion(service)) {
                val slideFrom = if (config.side == GestureSide.LEFT) -dpToPx(48f).toFloat() else dpToPx(48f).toFloat()
                card.translationX = slideFrom
                card.alpha = 0f
                card.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(200L)
                    .setInterpolator(DecelerateInterpolator())
                    .start()
            }
        }
    }

    private fun buildPanelItemRow(item: SidePanelItemEntity): View {
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpToPx(48f)
            val hPad = dpToPx(10f)
            val vPad = dpToPx(7f)
            setPadding(hPad, vPad, hPad, vPad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(14f).toFloat()
                setColor(Color.parseColor("#1E222E"))
                setStroke(dpToPx(1f), Color.parseColor("#272C3A"))
            }
            setOnClickListener {
                closePanel()
                if (item.kind == SidePanelKinds.APP) {
                    actionExecutor.execute(
                        action = QuickActionType.OPEN_APP,
                        targetPackage = item.packageName,
                        onFeedback = onFeedback,
                    )
                } else {
                    val action = QuickActionType.fromName(item.actionType)
                    actionExecutor.execute(action = action, onFeedback = onFeedback)
                }
            }
        }

        val iconView = ImageView(service).apply {
            scaleType = ImageView.ScaleType.FIT_CENTER
            val iconSize = dpToPx(28f)
            layoutParams = LinearLayout.LayoutParams(iconSize, iconSize).apply {
                marginEnd = dpToPx(10f)
            }
        }

        if (item.kind == SidePanelKinds.APP && !item.packageName.isNullOrBlank()) {
            val pkg = item.packageName
            scope.launch {
                val drawable = withContext(Dispatchers.IO) { iconCache.get(pkg) }
                if (drawable != null) {
                    iconView.setImageDrawable(drawable)
                } else {
                    iconView.setImageResource(R.drawable.ic_tool_apps)
                }
            }
        } else {
            val action = QuickActionType.fromName(item.actionType)
            iconView.setImageResource(toolIconRes(action))
            val tintHex = if (action == QuickActionType.PAUSE_ALL) "#F87171" else "#4FD1C5"
            iconView.setColorFilter(Color.parseColor(tintHex))
        }

        val label = TextView(service).apply {
            text = item.label
            setTextColor(Color.parseColor("#F3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        row.addView(iconView)
        row.addView(label)

        return FrameLayout(service).apply {
            setPadding(0, dpToPx(3f), 0, dpToPx(3f))
            addView(
                row,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
    }

    private fun toolIconRes(action: QuickActionType): Int = when (action) {
        QuickActionType.TORCH -> R.drawable.ic_tile_torch
        QuickActionType.SCREENSHOT -> R.drawable.ic_tile_screenshot
        QuickActionType.LOCK_SCREEN -> R.drawable.ic_tile_lock
        QuickActionType.VOLUME_PANEL,
        QuickActionType.VOLUME_UP,
        QuickActionType.VOLUME_DOWN,
        -> R.drawable.ic_tool_volume
        QuickActionType.CALCULATOR -> R.drawable.ic_tool_calculator
        QuickActionType.PAUSE_ALL -> R.drawable.ic_pause_tile
        QuickActionType.BACK -> R.drawable.ic_tool_back
        QuickActionType.HOME -> R.drawable.ic_tool_home
        QuickActionType.NOTIFICATIONS -> R.drawable.ic_tool_notifications
        QuickActionType.QUICK_PANEL -> R.drawable.ic_tile_sound_mode
        else -> R.drawable.ic_tool_apps
    }

    fun closePanel() {
        val view = panelBackdropView ?: return
        runCatching { view.animate().cancel() }
        runCatching { windowManager.removeViewImmediate(view) }
        panelBackdropView = null
    }

    fun removeTab() {
        val view = tabView ?: return
        runCatching { windowManager.removeViewImmediate(view) }
        tabView = null
    }

    fun removeAll() {
        closePanel()
        removeTab()
    }

    private fun currentScreenHeightPx(): Int {
        return runCatching {
            windowManager.currentWindowMetrics.bounds.height()
        }.getOrElse {
            val metrics: DisplayMetrics = service.resources.displayMetrics
            metrics.heightPixels
        }
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            service.resources.displayMetrics,
        ).roundToInt()
    }
}
