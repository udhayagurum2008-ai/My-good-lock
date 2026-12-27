package com.example.services

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.os.Handler
import android.os.Looper
import android.util.TypedValue
import android.view.ContextThemeWrapper
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.widget.FrameLayout
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.ViewCompositionStrategy
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.MainActivity
import com.example.R
import com.example.core.AppLog
import com.example.core.MotionUtils
import com.example.core.ScreenshotHelper
import com.example.core.SystemActionExecutor
import com.example.data.model.SavedScreenshot
import com.example.ui.theme.CyanTeal
import com.example.ui.theme.HairlineBorder
import com.example.ui.theme.MyGoodLockTheme
import com.example.ui.theme.OverlayBorder
import com.example.ui.theme.OverlaySurface
import com.example.ui.theme.SoftCharcoal
import com.example.ui.theme.StatusCoral
import com.example.ui.theme.TextPrimary
import com.example.ui.theme.TextSecondary
import kotlin.math.roundToInt

/**
 * 5-second glassmorphic Compose floating screenshot preview card hosted with [OverlayLifecycleOwner].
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
    private var activeLifecycleOwner: OverlayLifecycleOwner? = null
    private var previewBitmap: Bitmap? = null
    private val dismissRunnable = Runnable { hide() }

    fun show(
        saved: SavedScreenshot,
        thumbnail: Bitmap?,
        useAccessibilityOverlay: Boolean,
    ) {
        overlayManager.runOnMain {
            hideInternal()

            val themedContext = ContextThemeWrapper(context, R.style.Theme_MyGoodLock)
            val lifecycleOwner = OverlayLifecycleOwner()

            val container = object : FrameLayout(themedContext) {
                override fun dispatchTouchEvent(ev: MotionEvent): Boolean {
                    when (ev.actionMasked) {
                        MotionEvent.ACTION_DOWN -> pauseAutoDismiss()
                        MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> resetAutoDismiss()
                    }
                    return super.dispatchTouchEvent(ev)
                }
            }

            val composeView = ComposeView(themedContext).apply {
                setViewCompositionStrategy(ViewCompositionStrategy.DisposeOnViewTreeLifecycleDestroyed)
                setContent {
                    MyGoodLockTheme(followWallpaperAccent = false) {
                        ScreenshotPreviewCardContent(
                            saved = saved,
                            thumbnail = thumbnail,
                            onShare = {
                                hide()
                                val shareIntent = Intent.createChooser(
                                    screenshotHelper.buildShareIntent(saved.uri),
                                    "Share screenshot",
                                )
                                actionExecutor.startActivityCompliant(shareIntent)
                            },
                            onCrop = {
                                hide()
                                val intent = Intent(context, MainActivity::class.java).apply {
                                    putExtra(MainActivity.EXTRA_OPEN_SCREENSHOT_CROP_URI, saved.uri.toString())
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                actionExecutor.startActivityCompliant(intent)
                            },
                            onDelete = {
                                hide()
                                val intent = Intent(context, MainActivity::class.java).apply {
                                    putExtra(MainActivity.EXTRA_OPEN_SCREENSHOT_DELETE_URI, saved.uri.toString())
                                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                                }
                                actionExecutor.startActivityCompliant(intent)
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
                AppLog.e("ScreenshotPreview", "OverlayLifecycleOwner attach failed", t)
                lifecycleOwner.detach()
                if (thumbnail != null && !thumbnail.isRecycled) thumbnail.recycle()
                return@runOnMain
            }

            val overlayType = if (useAccessibilityOverlay) {
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            } else {
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
            }

            val params = WindowManager.LayoutParams(
                dp(278),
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

            val added = overlayManager.add(TAG_PREVIEW, container, params)
            if (!added) {
                lifecycleOwner.detach()
                if (thumbnail != null && !thumbnail.isRecycled) thumbnail.recycle()
                return@runOnMain
            }

            activeLifecycleOwner = lifecycleOwner
            previewBitmap = thumbnail

            if (!MotionUtils.shouldReduceMotion(context)) {
                container.alpha = 0f
                container.translationY = dp(24).toFloat()
                container.animate()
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
        activeLifecycleOwner?.detach()
        activeLifecycleOwner = null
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

    private fun dp(value: Int): Int = TypedValue.applyDimension(
        TypedValue.COMPLEX_UNIT_DIP,
        value.toFloat(),
        context.resources.displayMetrics,
    ).roundToInt()

    companion object {
        private const val TAG_PREVIEW = "screenshot_preview_card"
        private const val AUTO_DISMISS_MS = 5_000L
    }
}

@Composable
private fun ScreenshotPreviewCardContent(
    saved: SavedScreenshot,
    thumbnail: Bitmap?,
    onShare: () -> Unit,
    onCrop: () -> Unit,
    onDelete: () -> Unit,
) {
    Surface(
        color = OverlaySurface,
        shape = RoundedCornerShape(24.dp),
        border = BorderStroke(1.dp, OverlayBorder),
        shadowElevation = 16.dp,
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Surface(
                    color = SoftCharcoal,
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, HairlineBorder),
                    modifier = Modifier.size(width = 56.dp, height = 78.dp),
                ) {
                    if (thumbnail != null && !thumbnail.isRecycled) {
                        Image(
                            bitmap = thumbnail.asImageBitmap(),
                            contentDescription = saved.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxSize()
                                .clip(RoundedCornerShape(12.dp)),
                        )
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(SoftCharcoal),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.Screenshot,
                                contentDescription = null,
                                tint = CyanTeal,
                            )
                        }
                    }
                }
                Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                    Text(
                        text = "Screenshot saved",
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        color = TextPrimary,
                    )
                    Text(
                        text = saved.displayName,
                        fontSize = 11.sp,
                        color = TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Pictures/MyGoodLock",
                        fontSize = 11.sp,
                        color = CyanTeal,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                FilledTonalButton(
                    onClick = onShare,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(" Share", fontSize = 11.sp, maxLines = 1)
                }
                FilledTonalButton(
                    onClick = onCrop,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f),
                ) {
                    Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(14.dp))
                    Text(" Crop", fontSize = 11.sp, maxLines = 1)
                }
                TextButton(
                    onClick = onDelete,
                    contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp),
                    colors = ButtonDefaults.textButtonColors(contentColor = StatusCoral),
                ) {
                    Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}
