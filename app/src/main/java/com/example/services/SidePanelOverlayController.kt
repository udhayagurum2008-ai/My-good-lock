package com.example.services

import android.accessibilityservice.AccessibilityService
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.text.TextUtils
import android.util.DisplayMetrics
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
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
 * Slim edge tab + slide-out dark glass Side Panel overlay displaying favourite apps & tools.
 * Immediately cleared by Pause all, screen off, or outside tap.
 */
class SidePanelOverlayController(
    private val service: AccessibilityService,
    private val actionExecutor: SystemActionExecutor,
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
        this.shouldShowTab = enabled && !isPaused && isScreenOn

        if (!shouldShowTab) {
            removeAll()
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
        val tabWidthPx = dpToPx(20f)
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
            dpToPx(6f),
            FrameLayout.LayoutParams.MATCH_PARENT,
            if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END,
        )
        container.addView(bar, barLp)
        applyTabVisuals(container)
        return container
    }

    private fun applyTabVisuals(container: View) {
        val bar = (container as? FrameLayout)?.getChildAt(0) ?: return
        val alphaInt = ((1f - config.transparencyPercent.coerceIn(0f, 0.9f)) * 255).roundToInt()
        bar.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            val r = dpToPx(6f).toFloat()
            cornerRadii = if (config.side == GestureSide.LEFT) {
                floatArrayOf(0f, 0f, r, r, r, r, 0f, 0f)
            } else {
                floatArrayOf(r, r, 0f, 0f, 0f, 0f, r, r)
            }
            setColor(Color.argb(alphaInt, 0xE9, 0xEF, 0xF5))
        }
        val lp = bar.layoutParams as? FrameLayout.LayoutParams ?: return
        lp.gravity = if (config.side == GestureSide.LEFT) Gravity.START else Gravity.END
        bar.layoutParams = lp
    }

    fun openPanel() {
        closePanel()
        val backdrop = FrameLayout(service).apply {
            setBackgroundColor(Color.argb(110, 0, 0, 0))
            setOnClickListener { closePanel() }
        }

        val card = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
            val pad = dpToPx(12f)
            setPadding(pad, pad, pad, pad)
            elevation = dpToPx(10f).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(24f).toFloat()
                setColor(Color.parseColor("#E6161922"))
                setStroke(dpToPx(1f), Color.parseColor("#33FFFFFF"))
            }
            // Prevent clicks inside card from dismissing backdrop
            setOnClickListener { }
        }

        val title = TextView(service).apply {
            text = "Side Panel"
            setTextColor(Color.parseColor("#FFE9EFF5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            setPadding(dpToPx(6f), dpToPx(2f), dpToPx(6f), dpToPx(8f))
        }
        card.addView(title)

        val listContainer = LinearLayout(service).apply {
            orientation = LinearLayout.VERTICAL
        }

        if (items.isEmpty()) {
            val emptyText = TextView(service).apply {
                text = "Add apps or tools inside My Good Lock."
                setTextColor(Color.parseColor("#FF9EB0C4"))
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
            dpToPx(196f),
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
        scroll.layoutParams = LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply {
            height = ViewGroup.LayoutParams.WRAP_CONTENT
        }
        if (items.size > 7) {
            scroll.layoutParams.height = maxHeight
        }

        backdrop.addView(card, cardParams)

        val backdropParams = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT,
        )

        val added = runCatching {
            windowManager.addView(backdrop, backdropParams)
            true
        }.getOrDefault(false)
        if (added) {
            panelBackdropView = backdrop
        }
    }

    private fun buildPanelItemRow(item: SidePanelItemEntity): View {
        val row = LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            minimumHeight = dpToPx(48f)
            val hPad = dpToPx(8f)
            val vPad = dpToPx(6f)
            setPadding(hPad, vPad, hPad, vPad)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dpToPx(12f).toFloat()
                setColor(Color.parseColor("#FF1C2531"))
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
                val drawable = withContext(Dispatchers.IO) {
                    runCatching { service.packageManager.getApplicationIcon(pkg) }.getOrNull()
                }
                if (drawable != null) {
                    iconView.setImageDrawable(drawable)
                } else {
                    iconView.setImageResource(android.R.drawable.sym_def_app_icon)
                }
            }
        } else {
            iconView.setImageResource(android.R.drawable.ic_menu_manage)
            iconView.setColorFilter(Color.parseColor("#FF4CC9F0"))
        }

        val label = TextView(service).apply {
            text = item.label
            setTextColor(Color.parseColor("#FFE9EFF5"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f)
            maxLines = 1
            ellipsize = TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
        }

        row.addView(iconView)
        row.addView(label)

        val wrapper = FrameLayout(service).apply {
            setPadding(0, dpToPx(3f), 0, dpToPx(3f))
            addView(
                row,
                FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ),
            )
        }
        return wrapper
    }

    fun closePanel() {
        val view = panelBackdropView ?: return
        runCatching { windowManager.removeViewImmediate(view) }
        panelBackdropView = null
    }

    fun removeAll() {
        closePanel()
        val view = tabView ?: return
        runCatching { windowManager.removeViewImmediate(view) }
        tabView = null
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
