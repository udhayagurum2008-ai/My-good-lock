package com.example.services

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import com.example.MainActivity
import com.example.core.MotionUtils
import com.example.core.ScreenshotHelper
import com.example.core.SystemActionExecutor
import com.example.data.model.SavedScreenshot

/**
 * 5-second translucent Dark Utility Studio floating preview card routed via [OverlayWindowManager].
 * Auto-dismiss timer pauses while the user interacts and resets on release.
 * Recycles thumbnail bitmap cleanly on hide.
 */
class ScreenshotPreviewOverlayController(
    private val context: Context,
    private val overlayManager: OverlayWindowManager,
    private val screenshotHelper: ScreenshotHelper,
    private val actionExecutor: SystemActionExecutor,
) {
    private val handler = Handler(Looper.getMainLooper())
    private var previewBitmap: Bitmap? = null
    private val dismissRunnable = Runnable { hide() }

    fun show(
        saved: SavedScreenshot,
        thumbnail: Bitmap?,
        useAccessibilityOverlay: Boolean,
    ) {
        overlayManager.runOnMain {
            hideInternal()

            val root = buildPreviewCard(saved, thumbnail)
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
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT,
            ).apply {
                gravity = Gravity.BOTTOM or Gravity.START
                x = dp(16)
                y = dp(72)
            }

            val added = overlayManager.add(TAG_PREVIEW, root, params)
            if (!added) {
                if (thumbnail != null && !thumbnail.isRecycled) thumbnail.recycle()
                return@runOnMain
            }

            previewBitmap = thumbnail

            if (!MotionUtils.shouldReduceMotion(context)) {
                root.alpha = 0f
                root.translationY = dp(24).toFloat()
                root.animate()
                    .alpha(1f)
                    .translationY(0f)
                    .setDuration(220L)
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
        overlayManager.remove(TAG_PREVIEW)
        val bmp = previewBitmap
        if (bmp != null) {
            if (!bmp.isRecycled) bmp.recycle()
            previewBitmap = null
        }
    }

    private fun pauseAutoDismiss() {
        handler.removeCallbacks(dismissRunnable)
    }

    private fun resetAutoDismiss() {
        handler.removeCallbacks(dismissRunnable)
        handler.postDelayed(dismissRunnable, AUTO_DISMISS_MS)
    }

    private fun buildPreviewCard(saved: SavedScreenshot, thumbnail: Bitmap?): View {
        val card = object : LinearLayout(context) {
            override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                when (ev.actionMasked) {
                    MotionEvent.ACTION_DOWN -> pauseAutoDismiss()
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetAutoDismiss()
                }
                return super.dispatchTouchEvent(ev)
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            val pad = dp(12)
            setPadding(pad, pad, pad, pad)
            elevation = dp(12).toFloat()
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(24).toFloat()
                setColor(Color.parseColor("#E6161922"))
                setStroke(dp(1), Color.parseColor("#33FFFFFF"))
            }
        }

        val topRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
        }

        val thumbView = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#1E222E"))
                setStroke(dp(1), Color.parseColor("#272C3A"))
            }
            clipToOutline = true
            if (thumbnail != null && !thumbnail.isRecycled) {
                setImageBitmap(thumbnail)
            }
            layoutParams = LinearLayout.LayoutParams(dp(56), dp(80)).apply {
                marginEnd = dp(10)
            }
        }

        val infoCol = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f)
        }
        val title = TextView(context).apply {
            text = "Screenshot saved"
            setTextColor(Color.parseColor("#F3F4F6"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 14f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            maxLines = 1
        }
        val subtitle = TextView(context).apply {
            text = "Pictures/MyGoodLock"
            setTextColor(Color.parseColor("#9CA3AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 11f)
            maxLines = 1
        }
        infoCol.addView(title)
        infoCol.addView(subtitle)

        val closeBtn = TextView(context).apply {
            text = "×"
            contentDescription = "Dismiss screenshot preview"
            setTextColor(Color.parseColor("#9CA3AF"))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 20f)
            gravity = Gravity.CENTER
            minimumWidth = dp(40)
            minimumHeight = dp(40)
            setOnClickListener { hide() }
        }

        topRow.addView(thumbView)
        topRow.addView(infoCol)
        topRow.addView(closeBtn)
        card.addView(topRow)

        val actionsRow = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
        }

        actionsRow.addView(
            actionPill("Share", "#4FD1C5") {
                val uri = saved.uri
                val name = saved.displayName
                hide()
                val share = Intent.createChooser(
                    screenshotHelper.buildShareIntent(uri, name),
                    "Share screenshot",
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                actionExecutor.startActivityCompliant(share)
            },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) },
        )

        actionsRow.addView(
            actionPill("Crop", "#F3F4F6") {
                val uri = saved.uri
                hide()
                openScreenshotActionInApp(MainActivity.EXTRA_OPEN_SCREENSHOT_CROP_URI, uri)
            },
            LinearLayout.LayoutParams(0, dp(38), 1f).apply { marginEnd = dp(6) },
        )

        actionsRow.addView(
            actionPill("Delete", "#F87171") {
                val uri = saved.uri
                hide()
                openScreenshotActionInApp(MainActivity.EXTRA_OPEN_SCREENSHOT_DELETE_URI, uri)
            },
            LinearLayout.LayoutParams(0, dp(38), 1f),
        )

        card.addView(actionsRow)
        return card
    }

    private fun openScreenshotActionInApp(extraKey: String, uri: Uri) {
        val intent = Intent(context, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(extraKey, uri.toString())
        }
        actionExecutor.startActivityCompliant(intent)
    }

    private fun actionPill(label: String, textColorHex: String, onClick: () -> Unit): TextView {
        return TextView(context).apply {
            text = label
            setTextColor(Color.parseColor(textColorHex))
            setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
            typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
            gravity = Gravity.CENTER
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(12).toFloat()
                setColor(Color.parseColor("#1E222E"))
                setStroke(dp(1), Color.parseColor("#272C3A"))
            }
            setOnClickListener { onClick() }
        }
    }

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics,
    ).toInt()

    companion object {
        const val TAG_PREVIEW = "screenshot_preview_card"
        const val AUTO_DISMISS_MS = 5_000L
    }
}
