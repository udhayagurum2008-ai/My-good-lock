package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.SystemClock
import android.text.TextUtils
import android.util.TypedValue
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import com.example.R
import com.example.core.AppIconCache
import com.example.core.AppLog
import com.example.core.MotionUtils
import com.example.core.SystemActionExecutor
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.GestureSide
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
import com.example.data.model.SidePanelKinds
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

/**
 * Flicker-proof slim edge tab + slide-out Dark Utility Studio glass Side Panel overlay.
 *
 * Uses ultra-lightweight native Android Views managed through [OverlayWindowManager]
 * and synchronized strictly through [SidePanelStateMachine]:
 * - CLOSED -> OPENING -> OPEN -> CLOSING -> CLOSED
 * - 250 ms transition cooldown prevents rapid double-tap oscillation.
 * - 300 ms scrim-dismiss cooldown after OPENING prevents residual touch/One UI focus bounce.
 * - Trigger tab is hidden (View.GONE) and sibling edge handles are suppressed while OPENING/OPEN.
 * - Cancels active ViewPropertyAnimator + checks generation ID on end so cancelled animations
 *   can never detach a newly opened panel.
 */
class SidePanelOverlayController(
    private val service: AccessibilityService,
    private val overlayManager: OverlayWindowManager,
    private val actionExecutor: SystemActionExecutor,
    private val iconCache: AppIconCache,
    private val scope: CoroutineScope,
    private val onFeedback: (String) -> Unit,
    private val onPanelVisibilityChanged: (isOpenOrOpening: Boolean) -> Unit = {},
) {
    private val stateMachine = SidePanelStateMachine(clockMs = { SystemClock.elapsedRealtime() })
    private val iconLoadJobs = mutableListOf<Job>()

    private var activeCardView: View? = null
    private var activeCardAnimator: ViewPropertyAnimator? = null

    private var lastEnabled: Boolean = false
    private var lastPaused: Boolean = true
    private var lastScreenOn: Boolean = false
    private var config: SidePanelConfig = SidePanelConfig()
    private var items: List<SidePanelItemEntity> = emptyList()

    val isOpenOrOpening: Boolean
        get() = stateMachine.isOpenOrOpening

    fun updateState(
        enabled: Boolean,
        isPaused: Boolean,
        isScreenOn: Boolean,
        config: SidePanelConfig,
        items: List<SidePanelItemEntity>,
    ) {
        overlayManager.runOnMain {
            this.lastEnabled = enabled
            this.lastPaused = isPaused
            this.lastScreenOn = isScreenOn
            this.config = config
            this.items = items

            if (!enabled || isPaused || !isScreenOn) {
                removeAllInternal()
                return@runOnMain
            }

            // Never clobber an active OPENING/OPEN panel on background Flow updates or window changes.
            if (stateMachine.isOpenOrOpening) {
                overlayManager.currentView(TAG_TAB)?.visibility = View.GONE
                return@runOnMain
            }

            if (!config.showTab) {
                overlayManager.remove(TAG_TAB)
                return@runOnMain
            }

            attachOrUpdateTab()
        }
    }

    private fun attachOrUpdateTab() {
        val params = buildTabParams()
        val existing = overlayManager.currentView(TAG_TAB)
        if (existing != null) {
            existing.visibility = View.VISIBLE
            applyTabVisuals(existing)
            overlayManager.update(TAG_TAB, params)
            return
        }
        val view = createTabView()
        overlayManager.add(TAG_TAB, view, params)
    }

    private fun buildTabParams(): WindowManager.LayoutParams {
        val screenHeight = overlayManager.currentScreenHeightPx(service.resources.displayMetrics.heightPixels)
        val tabHeightPx = dpToPx(config.tabHeightDp).coerceAtLeast(dpToPx(48f))
        val tabWidthPx = dpToPx(config.tabWidthDp.coerceIn(2f, 12f) + 16f)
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
        val container = object : FrameLayout(service) {
            override fun performClick(): Boolean {
                super.performClick()
                openPanel()
                return true
            }
        }.apply {
            contentDescription = "Open side panel"
            isClickable = true
            isFocusable = false
            setOnTouchListener { view, event ->
                if (event.actionMasked == MotionEvent.ACTION_UP) {
                    view.performClick()
                    true
                } else {
                    event.actionMasked == MotionEvent.ACTION_DOWN
                }
            }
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
        overlayManager.runOnMain {
            if (lastPaused || !lastScreenOn) {
                AppLog.d("SidePanel", "openPanel ignored (paused=$lastPaused, screenOn=$lastScreenOn)")
                return@runOnMain
            }
            val gen = stateMachine.beginOpen() ?: run {
                AppLog.d("SidePanel", "openPanel ignored by state machine (${stateMachine.state})")
                return@runOnMain
            }

            // Immediately hide trigger tab & tell service to suppress overlapping edge handles.
            overlayManager.currentView(TAG_TAB)?.visibility = View.GONE
            onPanelVisibilityChanged(true)
            cancelPendingAnimationsAndIcons()

            val card = buildPanelCard(gen)
            val backdrop = buildScrimBackdrop(card, gen)
            val backdropParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )

            val added = overlayManager.add(TAG_PANEL, backdrop, backdropParams)
            if (!added) {
                stateMachine.markClosed(gen)
                onPanelVisibilityChanged(false)
                restoreTabIfEligible()
                onFeedback("Could not open Side Panel overlay.")
                return@runOnMain
            }

            activeCardView = card
            backdrop.requestFocus()

            if (MotionUtils.shouldReduceMotion(service)) {
                card.translationX = 0f
                card.alpha = 1f
                stateMachine.markOpen(gen)
            } else {
                val slideFrom = if (config.side == GestureSide.LEFT) {
                    -dpToPx(44f).toFloat()
                } else {
                    dpToPx(44f).toFloat()
                }
                card.translationX = slideFrom
                card.alpha = 0f
                val anim = card.animate()
                    .translationX(0f)
                    .alpha(1f)
                    .setDuration(190L)
                    .setInterpolator(DecelerateInterpolator())
                    .withEndAction {
                        if (stateMachine.generation == gen) {
                            activeCardAnimator = null
                            stateMachine.markOpen(gen)
                        }
                    }
                activeCardAnimator = anim
                anim.start()
            }
        }
    }

    private fun buildScrimBackdrop(card: View, openGen: Long): FrameLayout {
        val backdrop = object : FrameLayout(service) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closePanel(force = true)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            // Dismiss ONLY on a fresh ACTION_DOWN once state == OPEN and outside-dismiss cooldown elapsed.
            setOnTouchListener { _, event ->
                if (event.actionMasked == MotionEvent.ACTION_DOWN) {
                    if (stateMachine.generation == openGen && stateMachine.canDismissFromOutsideTouch()) {
                        closePanel(force = false)
                    }
                    true
                } else {
                    true
                }
            }
        }

        val screenHeight = overlayManager.currentScreenHeightPx(service.resources.displayMetrics.heightPixels)
        val cardParams = FrameLayout.LayoutParams(
            dpToPx(212f),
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
        val scroll = card.findViewWithTag<ScrollView>("side_panel_scroll")
        if (scroll != null && items.size > 6) {
            scroll.layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                maxHeight,
            )
        }
        backdrop.addView(card, cardParams)
        return backdrop
    }

    private fun buildPanelCard(openGen: Long): LinearLayout {
        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(12f)
            setPadding(pad, pad, pad, pad)
            elevation = dpToPx(12f).toFloat()
            isClickable = true
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(24f).toFloat()
                setColor(Color.parseColor("#E6161922"))
                setStroke(dpToPx(1f), Color.parseColor("#33FFFFFF"))
            }
            // Consume touches inside the card so they never leak to the dim scrim behind it.
            setOnTouchListener { _, _ -> false }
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
            contentDescription = "Close side panel"
            setTextColor(Color.parseColor("#9CA3AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            minimumWidth = dpToPx(40f)
            minimumHeight = dpToPx(40f)
            setOnClickListener { closePanel(force = true) }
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
                listContainer.addView(buildPanelItemRow(item, openGen))
            }
        }

        val scroll = ScrollView(service).apply {
            tag = "side_panel_scroll"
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
        return card
    }

    private fun buildPanelItemRow(item: SidePanelItemEntity, openGen: Long): View {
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
                // Collapse cleanly BEFORE launching an app/action to comply with BAL rules.
                closePanel(force = true) {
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
            iconView.tag = pkg
            iconView.setImageResource(R.drawable.ic_tool_apps)
            val job = scope.launch {
                val drawable = withContext(Dispatchers.IO) { iconCache.get(pkg) }
                if (stateMachine.generation == openGen && iconView.tag == pkg) {
                    if (drawable != null) {
                        iconView.setImageDrawable(drawable)
                    }
                }
            }
            iconLoadJobs.add(job)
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

    fun closePanel(force: Boolean = true, afterClosed: (() -> Unit)? = null) {
        overlayManager.runOnMain {
            val gen = stateMachine.beginClose(force = force) ?: run {
                if (stateMachine.state == SidePanelStateMachine.State.CLOSED) {
                    afterClosed?.invoke()
                }
                return@runOnMain
            }
            cancelPendingAnimationsAndIcons()
            activeCardView = null
            overlayManager.remove(TAG_PANEL)
            stateMachine.markClosed(gen)
            onPanelVisibilityChanged(false)
            restoreTabIfEligible()
            afterClosed?.invoke()
        }
    }

    fun removeTab() {
        overlayManager.runOnMain {
            overlayManager.remove(TAG_TAB)
        }
    }

    fun removeAll() {
        overlayManager.runOnMain {
            removeAllInternal()
        }
    }

    private fun removeAllInternal() {
        cancelPendingAnimationsAndIcons()
        activeCardView = null
        val wasOpen = stateMachine.isOpenOrOpening
        overlayManager.remove(TAG_PANEL)
        overlayManager.remove(TAG_TAB)
        stateMachine.resetForShutdown()
        if (wasOpen) {
            onPanelVisibilityChanged(false)
        }
    }

    private fun restoreTabIfEligible() {
        if (lastEnabled && !lastPaused && lastScreenOn && config.showTab) {
            attachOrUpdateTab()
        } else {
            overlayManager.remove(TAG_TAB)
        }
    }

    private fun cancelPendingAnimationsAndIcons() {
        activeCardAnimator?.let { anim ->
            try {
                anim.cancel()
            } catch (t: Throwable) {
                AppLog.w("SidePanel", "cancel card animator failed", t)
            }
        }
        activeCardAnimator = null
        activeCardView?.let { card ->
            try {
                card.animate().cancel()
            } catch (t: Throwable) {
                AppLog.w("SidePanel", "cancel card view animate failed", t)
            }
        }
        iconLoadJobs.forEach { it.cancel() }
        iconLoadJobs.clear()
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            service.resources.displayMetrics,
        ).roundToInt()
    }

    companion object {
        const val TAG_TAB = "side_panel_tab"
        const val TAG_PANEL = "side_panel_drawer"
    }
}
