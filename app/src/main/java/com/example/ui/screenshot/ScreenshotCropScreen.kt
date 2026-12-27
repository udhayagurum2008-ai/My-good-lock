package com.example.ui.screenshot

import android.graphics.Bitmap
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Interactive offline screenshot cropper. Saves a new copy to Pictures/MyGoodLock
 * without touching the original file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenshotCropScreen(
    bitmap: Bitmap,
    fileName: String,
    isSaving: Boolean,
    onCancel: () -> Unit,
    onSaveCrop: (left: Float, top: Float, right: Float, bottom: Float) -> Unit,
) {
    var left by remember { mutableFloatStateOf(0.08f) }
    var top by remember { mutableFloatStateOf(0.10f) }
    var right by remember { mutableFloatStateOf(0.92f) }
    var bottom by remember { mutableFloatStateOf(0.85f) }

    val imageBitmap = remember(bitmap) { bitmap.asImageBitmap() }
    val primaryColor = MaterialTheme.colorScheme.primary

    Scaffold(
        modifier = Modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Crop copy") },
                navigationIcon = {
                    IconButton(onClick = onCancel, enabled = !isSaving) {
                        Icon(Icons.Rounded.Close, contentDescription = "Cancel crop")
                    }
                },
                actions = {
                    Button(
                        onClick = { onSaveCrop(left, top, right, bottom) },
                        enabled = !isSaving,
                        modifier = Modifier.padding(end = 8.dp),
                    ) {
                        Icon(Icons.Rounded.Check, contentDescription = null)
                        Text(if (isSaving) "Saving…" else "Save copy")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Drag inside the cyan box to move it, or adjust edges below. Original ($fileName) is kept.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )

            // Quick crop presets
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = false,
                    onClick = {
                        left = 0f; top = 0f; right = 1f; bottom = 1f
                    },
                    label = { Text("Full") },
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        left = 0.08f; top = 0.25f; right = 0.92f; bottom = 0.75f
                    },
                    label = { Text("Center") },
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        left = 0f; top = 0f; right = 1f; bottom = 0.5f
                    },
                    label = { Text("Top half") },
                )
                FilterChip(
                    selected = false,
                    onClick = {
                        left = 0f; top = 0.5f; right = 1f; bottom = 1f
                    },
                    label = { Text("Bottom") },
                )
            }

            androidx.compose.foundation.layout.Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentAlignment = Alignment.Center,
            ) {
                Canvas(
                    modifier = Modifier
                        .fillMaxSize()
                        .pointerInput(Unit) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                val scale = min(
                                    size.width.toFloat() / bitmap.width.toFloat(),
                                    size.height.toFloat() / bitmap.height.toFloat(),
                                )
                                val drawW = bitmap.width * scale
                                val drawH = bitmap.height * scale
                                val dx = dragAmount.x / drawW
                                val dy = dragAmount.y / drawH
                                val boxW = right - left
                                val boxH = bottom - top
                                val newLeft = (left + dx).coerceIn(0f, 1f - boxW)
                                val newTop = (top + dy).coerceIn(0f, 1f - boxH)
                                left = newLeft
                                right = newLeft + boxW
                                top = newTop
                                bottom = newTop + boxH
                            }
                        },
                ) {
                    val scale = min(
                        size.width / bitmap.width.toFloat(),
                        size.height / bitmap.height.toFloat(),
                    )
                    val drawW = bitmap.width * scale
                    val drawH = bitmap.height * scale
                    val offsetX = (size.width - drawW) / 2f
                    val offsetY = (size.height - drawH) / 2f

                    drawImage(
                        image = imageBitmap,
                        dstOffset = IntOffset(offsetX.roundToInt(), offsetY.roundToInt()),
                        dstSize = IntSize(drawW.roundToInt(), drawH.roundToInt()),
                    )

                    val cropX = offsetX + left * drawW
                    val cropY = offsetY + top * drawH
                    val cropW = (right - left) * drawW
                    val cropH = (bottom - top) * drawH

                    // Dim regions outside crop box
                    val dim = Color.Black.copy(alpha = 0.58f)
                    drawRect(dim, Offset(offsetX, offsetY), Size(drawW, cropY - offsetY))
                    drawRect(dim, Offset(offsetX, cropY + cropH), Size(drawW, offsetY + drawH - (cropY + cropH)))
                    drawRect(dim, Offset(offsetX, cropY), Size(cropX - offsetX, cropH))
                    drawRect(dim, Offset(cropX + cropW, cropY), Size(offsetX + drawW - (cropX + cropW), cropH))

                    // Crisp border
                    drawRect(
                        color = primaryColor,
                        topLeft = Offset(cropX, cropY),
                        size = Size(cropW, cropH),
                        style = Stroke(width = 4f),
                    )
                }
            }

            // Accessible edge sliders for precise budget-phone cropping
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text("Top / Bottom", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Slider(
                        value = top,
                        onValueChange = { top = it.coerceAtMost(bottom - 0.1f) },
                        modifier = Modifier.weight(1f),
                    )
                    Slider(
                        value = bottom,
                        onValueChange = { bottom = it.coerceAtLeast(top + 0.1f) },
                        modifier = Modifier.weight(1f),
                    )
                }
                Text("Left / Right", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Slider(
                        value = left,
                        onValueChange = { left = it.coerceAtMost(right - 0.1f) },
                        modifier = Modifier.weight(1f),
                    )
                    Slider(
                        value = right,
                        onValueChange = { right = it.coerceAtLeast(left + 0.1f) },
                        modifier = Modifier.weight(1f),
                    )
                }
            }
        }
    }
}
