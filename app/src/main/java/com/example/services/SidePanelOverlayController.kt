package com.example.services

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewPropertyAnimator
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.core.graphics.drawable.toBitmap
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
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.CyanTealContainer
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MyGoodLockTheme
import com.example.ui.theme.OverlayBorder
import com.example.ui.theme.OverlaySurface
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.StatusCoralContainer
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * Single shared, flicker-proof Side Panel controller owned by AppContainer.
 *
 * - Thin edge handle uses a lightweight native Android FrameLayout (24dp transparent hit-zone
 *   holding a visible 4..12dp rounded pill, default 5dp Electric Cyan, alpha >= 0.35f).
 * - Opens on tap OR inward swipe (>= 24dp), via Edge Gesture, or via SidePanelTileService.
 * - Drawer uses ComposeView hosted inside a dedicated [OverlayLifecycleOwner] for crash-proof
 *   Dark Utility Studio glassmorphic rendering.
 * - Synchronized strictly through [SidePanelStateMachine] (300ms transition & outside cooldown).
 * - Works via TYPE_APPLICATION_OVERLAY (hosted by OverlayHostService) even if Accessibility unbinds
 *   after an APK update, and falls back to TYPE_ACCESSIBILITY_OVERLAY if only Accessibility is enabled.
 */
class SidePanelOverlayController(
    private val context: Context,
    private val overlayManager: OverlayWindowManager,
    private val actionExecutor: SystemActionExecutor,
    private val iconCache: AppIconCache,
    private val scope: CoroutineScope,
    private val onFeedback: (String) -> Unit,
    private val onPanelVisibilityChanged: (isOpenOrOpening: Boolean) -> Unit = {},
) {
    private val stateMachine = SidePanelStateMachine(
        clockMs = { SystemClock.elapsedRealtime() },
        transitionCooldownMs = SidePanelStateMachine.DEFAULT_TRANSITION_COOLDOWN_MS,
        outsideDismissCooldownMs = SidePanelStateMachine.DEFAULT_OUTSIDE_DISMISS_COOLDOWN_MS,
    )
    private val mainHandler = Handler(Looper.getMainLooper())

    private val _diagnostic = MutableStateFlow<OverlayDiagnostic>(OverlayDiagnostic.Disabled)
    val diagnostic: StateFlow<OverlayDiagnostic> = _diagnostic.asStateFlow()

    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var activeCardView: View? = null
    private var activeCardAnimator: ViewPropertyAnimator? = null

    private var lastEnabled: Boolean = false
    private var lastPaused: Boolean = true
    private var lastScreenOn: Boolean = false
    private var config: SidePanelConfig = SidePanelConfig()
    private var items: List<SidePanelItemEntity> = emptyList()

    val isOpenOrOpening: Boolean
        get() = stateMachine.isOpenOrOpening

    fun reportHostError(reason: String) {
        _diagnostic.value = OverlayDiagnostic.Error(reason)
    }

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

            when {
                isPaused -> {
                    removeAllInternal()
                    _diagnostic.value = OverlayDiagnostic.Paused
                    return@runOnMain
                }
                !enabled -> {
                    // Leave a test-opened panel alone only if explicitly opened; otherwise clean up.
                    if (!stateMachine.isOpenOrOpening) {
                        removeAllInternal()
                        _diagnostic.value = OverlayDiagnostic.Disabled
                    }
                    return@runOnMain
                }
                !isScreenOn -> {
                    removeAllInternal()
                    _diagnostic.value = OverlayDiagnostic.ScreenOff
                    return@runOnMain
                }
                !overlayManager.canAttachAnyOverlay() -> {
                    removeAllInternal()
                    _diagnostic.value = OverlayDiagnostic.MissingOverlayPermission
                    return@runOnMain
                }
            }

            // Never clobber an active OPENING/OPEN panel on background Flow updates.
            if (stateMachine.isOpenOrOpening) {
                overlayManager.currentView(TAG_TAB)?.visibility = View.GONE
                return@runOnMain
            }

            if (!config.showTab) {
                overlayManager.remove(TAG_TAB)
                _diagnostic.value = OverlayDiagnostic.Disabled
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
            val updated = overlayManager.update(TAG_TAB, params)
            if (updated) {
                _diagnostic.value = OverlayDiagnostic.HandleAttached(config.side, params.y)
            } else {
                // Re-attach cleanly if previous window was detached externally (e.g. post-update).
                overlayManager.remove(TAG_TAB)
                val recreated = createTabView()
                if (overlayManager.add(TAG_TAB, recreated, params)) {
                    _diagnostic.value = OverlayDiagnostic.HandleAttached(config.side, params.y)
                } else {
                    _diagnostic.value = OverlayDiagnostic.Error("Could not update edge handle window.")
                }
            }
            return
        }
        val view = createTabView()
        if (overlayManager.add(TAG_TAB, view, params)) {
            _diagnostic.value = OverlayDiagnostic.HandleAttached(config.side, params.y)
        } else {
            _diagnostic.value = if (!overlayManager.canAttachAnyOverlay()) {
                OverlayDiagnostic.MissingOverlayPermission
            } else {
                OverlayDiagnostic.Error("WindowManager rejected the edge handle.")
            }
        }
    }

    private fun buildTabParams(): WindowManager.LayoutParams {
        val screenHeight = overlayManager.currentScreenHeightPx(context.resources.displayMetrics.heightPixels)
        val tabHeightPx = dpToPx(config.tabHeightDp.coerceIn(60f, 200f)).coerceAtLeast(dpToPx(60f))
        val hitZoneWidthPx = dpToPx(SidePanelConfig.HIT_ZONE_WIDTH_DP)
        val centerY = (screenHeight * config.verticalPositionPercent.coerceIn(0.15f, 0.85f)).roundToInt()
        val topY = (centerY - tabHeightPx / 2).coerceIn(0, (screenHeight - tabHeightPx).coerceAtLeast(0))

        return WindowManager.LayoutParams(
            hitZoneWidthPx,
            tabHeightPx,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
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
        val swipeThresholdPx = dpToPx(24f).toFloat()
        val tapSlopPx = dpToPx(20f).toFloat()
        var downX = 0f
        var downY = 0f
        var triggeredBySwipe = false

        val container = object : FrameLayout(context) {
            override fun performClick(): Boolean {
                super.performClick()
                openPanel(bypassEnabledCheck = false)
                return true
            }
        }.apply {
            contentDescription = "Open side panel"
            isClickable = true
            isFocusable = false
            setBackgroundColor(Color.TRANSPARENT)
            setOnTouchListener { view, event ->
                when (event.actionMasked) {
                    MotionEvent.ACTION_DOWN -> {
                        downX = event.rawX
                        downY = event.rawY
                        triggeredBySwipe = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!triggeredBySwipe) {
                            val inwardDx = if (config.side == GestureSide.LEFT) {
                                event.rawX - downX
                            } else {
                                downX - event.rawX
                            }
                            if (inwardDx >= swipeThresholdPx) {
                                triggeredBySwipe = true
                                view.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK)
                                openPanel(bypassEnabledCheck = false)
                            }
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!triggeredBySwipe) {
                            val dist = hypot(
                                (event.rawX - downX).toDouble(),
                                (event.rawY - downY).toDouble(),
                            ).toFloat()
                            if (dist <= tapSlopPx) {
                                view.performClick()
                            }
                        }
                        triggeredBySwipe = false
                        true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        triggeredBySwipe = false
                        false
                    }
                    else -> false
                }
            }
        }

        val pill = View(context)
        val pillLp = FrameLayout.LayoutParams(
            dpToPx(config.tabWidthDp.coerceIn(4f, 12f)),
            FrameLayout.LayoutParams.MATCH_PARENT,
            if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END,
        )
        container.addView(pill, pillLp)
        applyTabVisuals(container)
        return container
    }

    private fun applyTabVisuals(container: View) {
        val pill = (container as? FrameLayout)?.getChildAt(0) ?: return
        val clampedTransparency = config.transparencyPercent.coerceIn(0f, SidePanelConfig.MAX_TRANSPARENCY)
        val visibleAlpha = (1f - clampedTransparency).coerceIn(SidePanelConfig.MIN_VISIBLE_ALPHA, 1f)
        val alphaInt = (visibleAlpha * 255f).roundToInt()
        val baseColor = config.tabColorHex.toInt()
        pill.background = GradientDrawable().apply {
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
        val lp = pill.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.width = dpToPx(config.tabWidthDp.coerceIn(4f, 12f))
        lp.gravity = if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END
        pill.layoutParams = lp
    }

    fun openPanel(bypassEnabledCheck: Boolean = false) {
        overlayManager.runOnMain {
            if (lastPaused) {
                _diagnostic.value = OverlayDiagnostic.Paused
                onFeedback("Resume Pause all first.")
                return@runOnMain
            }
            if (!bypassEnabledCheck && !lastScreenOn) {
                _diagnostic.value = OverlayDiagnostic.ScreenOff
                return@runOnMain
            }
            if (!bypassEnabledCheck && !lastEnabled) {
                _diagnostic.value = OverlayDiagnostic.Disabled
                return@runOnMain
            }
            if (!overlayManager.canAttachAnyOverlay()) {
                _diagnostic.value = OverlayDiagnostic.MissingOverlayPermission
                onFeedback("Grant Display over other apps or Accessibility first.")
                return@runOnMain
            }

            val gen = stateMachine.beginOpen() ?: run {
                AppLog.d("SidePanel", "openPanel ignored by state machine (${stateMachine.state})")
                return@runOnMain
            }

            // Immediately hide handle & suppress overlapping edge strips.
            overlayManager.currentView(TAG_TAB)?.visibility = View.GONE
            onPanelVisibilityChanged(true)
            cancelPendingAnimationsAndLifecycle()

            val themedContext = ContextThemeWrapper(context, R.style.Theme_MyGoodLock)
            val lifecycleOwner = OverlayLifecycleOwner()

            val composeCard = ComposeView(themedContext).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    MyGoodLockTheme(followWallpaperAccent = false) {
                        SidePanelDrawerContent(
                            items = items,
                            iconCache = iconCache,
                            onClose = { closePanel(force = true) },
                            onItemClick = { item ->
                                closePanel(force = true) {
                                    executePanelItem(item)
                                }
                            },
                        )
                    }
                }
            }

            val backdrop = buildScrimBackdrop(themedContext, composeCard, gen)
            try {
                lifecycleOwner.attachTo(backdrop)
            } catch (t: Throwable) {
                AppLog.e("SidePanel", "OverlayLifecycleOwner attach failed", t)
                lifecycleOwner.detach()
                stateMachine.markClosed(gen)
                onPanelVisibilityChanged(false)
                _diagnostic.value = OverlayDiagnostic.Error(t.message ?: "Lifecycle init failed.")
                restoreTabIfEligible()
                return@runOnMain
            }

            val backdropParams = WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            )

            val added = overlayManager.add(TAG_PANEL, backdrop, backdropParams)
            if (!added) {
                lifecycleOwner.detach()
                stateMachine.markClosed(gen)
                onPanelVisibilityChanged(false)
                _diagnostic.value = OverlayDiagnostic.Error("Could not attach Side Panel drawer window.")
                restoreTabIfEligible()
                onFeedback("Could not open Side Panel overlay.")
                return@runOnMain
            }

            activeLifecycleOwner = lifecycleOwner
            activeCardView = composeCard
            _diagnostic.value = OverlayDiagnostic.PanelOpen
            backdrop.requestFocus()

            if (MotionUtils.shouldReduceMotion(context)) {
                composeCard.translationX = 0f
                composeCard.alpha = 1f
                stateMachine.markOpen(gen)
            } else {
                val slideFrom = if (config.side == GestureSide.LEFT) {
                    -dpToPx(44f).toFloat()
                } else {
                    dpToPx(44f).toFloat()
                }
                composeCard.translationX = slideFrom
                composeCard.alpha = 0f
                val anim = composeCard.animate()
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

    private fun buildScrimBackdrop(
        themedContext: Context,
        cardView: View,
        openGen: Long,
    ): FrameLayout {
        val backdrop = object : FrameLayout(themedContext) {
            override fun dispatchKeyEvent(event: KeyEvent): Boolean {
                if (event.keyCode == KeyEvent.KEYCODE_BACK && event.action == KeyEvent.ACTION_UP) {
                    closePanel(force = true)
                    return true
                }
                return super.dispatchKeyEvent(event)
            }
        }.apply {
            isFocusableInTouchMode = true
            setBackgroundColor(Color.argb(115, 0, 0, 0))
            // Dismiss ONLY on a fresh ACTION_DOWN outside the card once OPEN & >= 300ms elapsed.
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

        val cardParams = FrameLayout.LayoutParams(
            dpToPx(228f),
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
        backdrop.addView(cardView, cardParams)
        return backdrop
    }

    private fun executePanelItem(item: SidePanelItemEntity) {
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

    fun closePanel(force: Boolean = true, afterClosed: (() -> Unit)? = null) {
        overlayManager.runOnMain {
            val gen = stateMachine.beginClose(force = force) ?: run {
                if (stateMachine.state == SidePanelStateMachine.State.CLOSED) {
                    afterClosed?.invoke()
                }
                return@runOnMain
            }
            cancelPendingAnimationsAndLifecycle()
            overlayManager.remove(TAG_PANEL)
            stateMachine.markClosed(gen)
            onPanelVisibilityChanged(false)
            restoreTabIfEligible()
            if (afterClosed != null) {
                mainHandler.post(afterClosed)
            }
        }
    }

    fun removeAll() {
        overlayManager.runOnMain {
            removeAllInternal()
        }
    }

    private fun removeAllInternal() {
        cancelPendingAnimationsAndLifecycle()
        val wasOpen = stateMachine.isOpenOrOpening
        overlayManager.remove(TAG_PANEL)
        overlayManager.remove(TAG_TAB)
        stateMachine.resetForShutdown()
        if (wasOpen) {
            onPanelVisibilityChanged(false)
        }
        _diagnostic.value = when {
            lastPaused -> OverlayDiagnostic.Paused
            !lastEnabled -> OverlayDiagnostic.Disabled
            !lastScreenOn -> OverlayDiagnostic.ScreenOff
            !overlayManager.canAttachAnyOverlay() -> OverlayDiagnostic.MissingOverlayPermission
            else -> OverlayDiagnostic.Disabled
        }
    }

    private fun restoreTabIfEligible() {
        if (lastEnabled && !lastPaused && lastScreenOn && config.showTab && overlayManager.canAttachAnyOverlay()) {
            attachOrUpdateTab()
        } else {
            overlayManager.remove(TAG_TAB)
            _diagnostic.value = when {
                lastPaused -> OverlayDiagnostic.Paused
                !lastEnabled || !config.showTab -> OverlayDiagnostic.Disabled
                !lastScreenOn -> OverlayDiagnostic.ScreenOff
                else -> OverlayDiagnostic.MissingOverlayPermission
            }
        }
    }

    private fun cancelPendingAnimationsAndLifecycle() {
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
        activeCardView = null
        activeLifecycleOwner?.detach()
        activeLifecycleOwner = null
    }

    private fun dpToPx(dp: Float): Int {
        return TypedValue.applyDimension(
            TypedValue.COMPLEX_UNIT_DIP,
            dp,
            context.resources.displayMetrics,
        ).roundToInt()
    }

    companion object {
        const val TAG_TAB = "side_panel_tab"
        const val TAG_PANEL = "side_panel_drawer"
    }
}

@Composable
private fun SidePanelDrawerContent(
    items: List<SidePanelItemEntity>,
    iconCache: AppIconCache,
    onClose: () -> Unit,
    onItemClick: (SidePanelItemEntity) -> Unit,
) {
    Surface(
        color = OverlaySurface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, OverlayBorder),
        shadowElevation = 16.dp,
        modifier = Modifier
            .fillMaxWidth()
            // Consume touches inside card so they never leak to the scrim behind it.
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            ),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(start = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Side Panel",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = TextPrimary,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onClose,
                    modifier = Modifier.size(36.dp),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Close,
                        contentDescription = "Close side panel",
                        tint = TextSecondary,
                        modifier = Modifier.size(20.dp),
                    )
                }
            }

            if (items.isEmpty()) {
                Text(
                    text = "Add apps or quick tools inside My Good Lock.",
                    style = MaterialTheme.typography.bodySmall,
                    color = TextSecondary,
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 10.dp),
                )
            } else {
                val scrollState = rememberScrollState()
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(max = 420.dp)
                        .verticalScroll(scrollState),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    items.forEach { item ->
                        SidePanelItemChip(
                            item = item,
                            iconCache = iconCache,
                            onClick = { onItemClick(item) },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SidePanelItemChip(
    item: SidePanelItemEntity,
    iconCache: AppIconCache,
    onClick: () -> Unit,
) {
    val isApp = item.kind == SidePanelKinds.APP && !item.packageName.isNullOrBlank()
    val toolAction = if (!isApp) QuickActionType.fromName(item.actionType) else null
    val isPauseAll = toolAction == QuickActionType.PAUSE_ALL

    var appBitmap by remember(item.packageName) { mutableStateOf<Bitmap?>(null) }
    LaunchedEffect(item.packageName) {
        val pkg = item.packageName
        if (isApp && !pkg.isNullOrBlank()) {
            appBitmap = withContext(Dispatchers.IO) {
                try {
                    iconCache.get(pkg)?.toBitmap(width = 72, height = 72)
                } catch (t: Throwable) {
                    AppLog.w("SidePanel", "Icon decode failed for $pkg", t)
                    null
                }
            }
        }
    }

    Surface(
        color = if (isPauseAll) StatusCoralContainer else SoftCharcoal,
        shape = RoundedCornerShape(14.dp),
        border = BorderStroke(
            1.dp,
            if (isPauseAll) StatusCoral.copy(alpha = 0.45f) else HairlineBorder,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 10.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isApp && appBitmap != null) {
                Image(
                    bitmap = appBitmap!!.asImageBitmap(),
                    contentDescription = item.label,
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp)),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(if (isPauseAll) StatusCoralContainer else CyanTealContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector = toolAction?.icon ?: Icons.Rounded.Apps,
                        contentDescription = null,
                        tint = if (isPauseAll) StatusCoral else CyanTeal,
                        modifier = Modifier.size(18.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(10.dp))
            Text(
                text = item.label,
                color = if (isPauseAll) StatusCoral else TextPrimary,
                fontSize = 13.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
        }
    }
}
