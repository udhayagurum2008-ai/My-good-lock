package com.example.ui.sidepanel

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Apps
import androidx.compose.material.icons.rounded.ArrowDownward
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DragHandle
import androidx.compose.material.icons.rounded.Handyman
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.example.data.local.SidePanelItemEntity
import com.example.data.model.EdgeHandlePalette
import com.example.data.model.GestureSide
import com.example.data.model.InstalledAppInfo
import com.example.data.model.QuickActionType
import com.example.data.model.SidePanelConfig
import com.example.data.model.SidePanelKinds
import com.example.ui.components.AppPickerDialog
import com.example.ui.theme.LocalStatusColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SidePanelScreen(
    state: SidePanelUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onUpdateConfig: ((SidePanelConfig) -> SidePanelConfig) -> Unit,
    onRequestLoadApps: () -> Unit,
    onAddApp: (InstalledAppInfo) -> Unit,
    onAddTool: (QuickActionType) -> Unit,
    onRemoveItem: (Long) -> Unit,
    onMoveItem: (Int, Int) -> Unit,
    onCommitOrder: (List<SidePanelItemEntity>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    var showAppPicker by remember { mutableStateOf(false) }
    var showToolPicker by remember { mutableStateOf(false) }

    // Local mutable mirror for silky live drag-to-reorder
    val reorderList = remember(state.items) { mutableStateListOf<SidePanelItemEntity>().apply { addAll(state.items) } }
    var draggedItemId by remember { mutableStateOf<Long?>(null) }
    var dragDeltaY by remember { mutableFloatStateOf(0f) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Side panel") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("side_panel_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "master") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.large,
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable side panel", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        state.isPaused -> "Currently paused by Pause all."
                                        state.isEnabled && !state.accessibilityReady -> "Needs Accessibility service turned on."
                                        state.isEnabled && !state.config.showTab -> "Edge tab removed. Launch via Edge gesture or Quick Tile."
                                        state.isEnabled && state.config.transparencyPercent >= 0.995f -> "Invisible touch area on ${state.config.side.label.lowercase()}."
                                        state.isEnabled -> "Edge tab active on ${state.config.side.label.lowercase()}."
                                        else -> "Off by default. Removed instantly by Pause all."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("side_panel_master_switch"),
                            )
                        }
                    }
                }

                if (!state.accessibilityReady) {
                    item(key = "warning") {
                        Surface(
                            color = statusColors.warningContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.4f)),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = statusColors.warning)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Accessibility service off", style = MaterialTheme.typography.titleSmall, color = statusColors.warning)
                                    Text(
                                        "Turn on My Good Lock Core to show the slide-out panel.",
                                        style = MaterialTheme.typography.bodySmall,
                                    )
                                }
                                TextButton(onClick = onOpenPermissions) {
                                    Text("Fix", color = statusColors.warning)
                                }
                            }
                        }
                    }
                }

                item(key = "handle_config") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, statusColors.subtleBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Show edge tab", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = when {
                                            !state.config.showTab -> "Removed. Open via Edge gesture or Quick Tile."
                                            state.config.transparencyPercent >= 0.995f -> "Invisible touch area active on ${state.config.side.label.lowercase()}."
                                            else -> "Tap the strip on ${state.config.side.label.lowercase()} to open."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.config.showTab,
                                    onCheckedChange = { show -> onUpdateConfig { it.copy(showTab = show) } },
                                    modifier = Modifier.testTag("side_panel_show_tab_switch"),
                                )
                            }

                            Box(
                                modifier = Modifier.fillMaxWidth(),
                                contentAlignment = Alignment.Center,
                            ) {
                                SidePanelTabPreview(config = state.config)
                            }

                            if (state.config.showTab) {
                                Text("Tab placement", style = MaterialTheme.typography.titleSmall)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    GestureSide.entries.forEachIndexed { index, side ->
                                        SegmentedButton(
                                            selected = state.config.side == side,
                                            onClick = { onUpdateConfig { it.copy(side = side) } },
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = index,
                                                count = GestureSide.entries.size,
                                            ),
                                        ) {
                                            Text(side.label)
                                        }
                                    }
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            "Tab color",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                        TextButton(
                                            onClick = { onUpdateConfig { it.copy(transparencyPercent = 1f) } },
                                            contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                        ) {
                                            Text("Make invisible (keep touch)", style = MaterialTheme.typography.labelSmall)
                                        }
                                    }
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                                        verticalArrangement = Arrangement.spacedBy(10.dp),
                                    ) {
                                        EdgeHandlePalette.swatches.forEach { (name, hex) ->
                                            val selected = state.config.tabColorHex == hex && state.config.transparencyPercent < 0.995f
                                            val swatchColor = Color(hex)
                                            val checkTint = if (hex == 0xFFFFFFFFL || hex == 0xFFFBBF24L) Color(0xFF0D0F14) else Color.White
                                            Box(
                                                modifier = Modifier
                                                    .size(34.dp)
                                                    .clip(CircleShape)
                                                    .background(swatchColor)
                                                    .border(
                                                        width = if (selected) 2.5.dp else 1.dp,
                                                        color = if (selected) Color.White else statusColors.cardBorder,
                                                        shape = CircleShape,
                                                    )
                                                    .clickable {
                                                        onUpdateConfig {
                                                            it.copy(
                                                                tabColorHex = hex,
                                                                transparencyPercent = if (it.transparencyPercent >= 0.995f) 0.35f else it.transparencyPercent,
                                                            )
                                                        }
                                                    },
                                                contentAlignment = Alignment.Center,
                                            ) {
                                                if (selected) {
                                                    Icon(
                                                        imageVector = Icons.Rounded.Check,
                                                        contentDescription = "$name selected",
                                                        tint = checkTint,
                                                        modifier = Modifier.size(16.dp),
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }

                                LabeledSlider(
                                    label = "Vertical position",
                                    valueText = "${(state.config.verticalPositionPercent * 100).roundToInt()}%",
                                    value = state.config.verticalPositionPercent,
                                    range = 0.15f..0.85f,
                                    onChange = { v -> onUpdateConfig { it.copy(verticalPositionPercent = v) } },
                                )
                                LabeledSlider(
                                    label = "Tab height",
                                    valueText = "${state.config.tabHeightDp.roundToInt()} dp",
                                    value = state.config.tabHeightDp,
                                    range = 60f..200f,
                                    onChange = { v -> onUpdateConfig { it.copy(tabHeightDp = v) } },
                                )
                                LabeledSlider(
                                    label = "Tab thickness",
                                    valueText = "${state.config.tabWidthDp.roundToInt()} dp",
                                    value = state.config.tabWidthDp,
                                    range = 2f..12f,
                                    onChange = { v -> onUpdateConfig { it.copy(tabWidthDp = v) } },
                                )
                                LabeledSlider(
                                    label = "Transparency",
                                    valueText = if (state.config.transparencyPercent >= 0.995f) {
                                        "100% (invisible)"
                                    } else {
                                        "${(state.config.transparencyPercent * 100).roundToInt()}%"
                                    },
                                    value = state.config.transparencyPercent,
                                    range = 0f..1f,
                                    onChange = { v -> onUpdateConfig { it.copy(transparencyPercent = v) } },
                                )
                            }
                        }
                    }
                }

                item(key = "add_buttons") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = {
                                onRequestLoadApps()
                                showAppPicker = true
                            },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add app")
                        }
                        FilledTonalButton(
                            onClick = { showToolPicker = true },
                            modifier = Modifier.weight(1f),
                        ) {
                            Icon(Icons.Rounded.Handyman, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Add tool")
                        }
                    }
                }

                item(key = "items_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        Text(
                            text = "Panel items (${reorderList.size})",
                            style = MaterialTheme.typography.titleSmall,
                        )
                        Text(
                            text = "Long-press a row to drag & reorder, or use arrow buttons.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }

                if (reorderList.isEmpty()) {
                    item(key = "empty") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, statusColors.subtleBorder),
                        ) {
                            Text(
                                text = "Your side panel is empty. Add favourite apps or tools above.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(20.dp),
                            )
                        }
                    }
                } else {
                    itemsIndexed(reorderList, key = { _, item -> item.id }) { index, item ->
                        val isDragged = draggedItemId == item.id
                        var measuredRowHeightPx by remember { mutableFloatStateOf(168f) }
                        Surface(
                            color = if (isDragged) {
                                MaterialTheme.colorScheme.surfaceContainerHigh
                            } else {
                                MaterialTheme.colorScheme.surfaceContainer
                            },
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(
                                1.dp,
                                if (isDragged) MaterialTheme.colorScheme.primary else statusColors.subtleBorder,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .onSizeChanged { measured ->
                                    if (measured.height > 0) {
                                        measuredRowHeightPx = measured.height.toFloat() + 12f
                                    }
                                }
                                .zIndex(if (isDragged) 1f else 0f)
                                .graphicsLayer {
                                    translationY = if (isDragged) dragDeltaY else 0f
                                }
                                .pointerInput(item.id) {
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            draggedItemId = item.id
                                            dragDeltaY = 0f
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragDeltaY += dragAmount.y
                                            val currentIdx = reorderList.indexOfFirst { it.id == item.id }
                                            if (currentIdx == -1) return@detectDragGesturesAfterLongPress
                                            val step = measuredRowHeightPx.coerceAtLeast(96f)
                                            if (dragDeltaY > step && currentIdx < reorderList.lastIndex) {
                                                val moved = reorderList.removeAt(currentIdx)
                                                reorderList.add(currentIdx + 1, moved)
                                                dragDeltaY -= step
                                            } else if (dragDeltaY < -step && currentIdx > 0) {
                                                val moved = reorderList.removeAt(currentIdx)
                                                reorderList.add(currentIdx - 1, moved)
                                                dragDeltaY += step
                                            }
                                        },
                                        onDragEnd = {
                                            draggedItemId = null
                                            dragDeltaY = 0f
                                            onCommitOrder(reorderList.toList())
                                        },
                                        onDragCancel = {
                                            draggedItemId = null
                                            dragDeltaY = 0f
                                            onCommitOrder(reorderList.toList())
                                        },
                                    )
                                },
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(horizontal = 8.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.DragHandle,
                                    contentDescription = "Drag to reorder",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.padding(horizontal = 6.dp),
                                )
                                val isApp = item.kind == SidePanelKinds.APP
                                val toolAction = if (!isApp) QuickActionType.fromName(item.actionType) else null
                                Icon(
                                    imageVector = toolAction?.icon ?: Icons.Rounded.Apps,
                                    contentDescription = null,
                                    tint = if (isApp) statusColors.on else MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp),
                                )
                                Spacer(modifier = Modifier.width(10.dp))
                                Column(modifier = Modifier.weight(1f)) {
                                    Text(
                                        text = item.label,
                                        style = MaterialTheme.typography.bodyMedium,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    Text(
                                        text = if (isApp) "App" else "Quick tool",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                IconButton(
                                    onClick = { onMoveItem(index, index - 1) },
                                    enabled = index > 0,
                                ) {
                                    Icon(Icons.Rounded.ArrowUpward, contentDescription = "Move up", modifier = Modifier.size(18.dp))
                                }
                                IconButton(
                                    onClick = { onMoveItem(index, index + 1) },
                                    enabled = index < reorderList.lastIndex,
                                ) {
                                    Icon(Icons.Rounded.ArrowDownward, contentDescription = "Move down", modifier = Modifier.size(18.dp))
                                }
                                IconButton(onClick = { onRemoveItem(item.id) }) {
                                    Icon(Icons.Rounded.Close, contentDescription = "Remove ${item.label}", modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        AppPickerDialog(
            title = "Add app to side panel",
            apps = state.installedApps,
            isLoading = state.isLoadingApps,
            selectedPackages = state.items.mapNotNull { it.packageName }.toSet(),
            onAppClick = { app ->
                onAddApp(app)
                showAppPicker = false
            },
            onDismiss = { showAppPicker = false },
        )
    }

    if (showToolPicker) {
        AlertDialog(
            onDismissRequest = { showToolPicker = false },
            title = { Text("Add quick tool") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(300.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(QuickActionType.sidePanelTools) { tool ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    onAddTool(tool)
                                    showToolPicker = false
                                }
                                .padding(horizontal = 6.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = tool.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(tool.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showToolPicker = false }) { Text("Close") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                valueText,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(value = value, onValueChange = onChange, valueRange = range)
    }
}

@Composable
private fun SidePanelTabPreview(config: SidePanelConfig) {
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceColor = MaterialTheme.colorScheme.background
    val alpha = (1f - config.transparencyPercent).coerceIn(0f, 1f)
    val tabColor = Color(config.tabColorHex).copy(alpha = alpha)

    Canvas(
        modifier = Modifier
            .width(104.dp)
            .height(176.dp),
    ) {
        drawRoundRect(
            color = surfaceColor,
            cornerRadius = CornerRadius(22f, 22f),
        )
        drawRoundRect(
            color = outlineColor,
            cornerRadius = CornerRadius(22f, 22f),
            style = Stroke(width = 3f),
        )
        // Punch-hole camera dot
        drawCircle(
            color = outlineColor,
            radius = 3.5f,
            center = Offset(size.width / 2f, 14f),
        )
        if (!config.showTab) return@Canvas

        val heightFrac = (config.tabHeightDp / 400f).coerceIn(0.14f, 0.50f)
        val tabH = size.height * heightFrac
        val tabW = (config.tabWidthDp * 1.4f).coerceIn(4f, 18f)
        val topY = (size.height * config.verticalPositionPercent - tabH / 2f)
            .coerceIn(10f, size.height - tabH - 10f)
        val leftX = if (config.side == GestureSide.LEFT) 3f else size.width - tabW - 3f

        if (alpha <= 0.01f) {
            // Subtle outline in preview only so user knows where the invisible tap strip sits
            drawRoundRect(
                color = outlineColor.copy(alpha = 0.55f),
                topLeft = Offset(leftX, topY),
                size = Size(tabW, tabH),
                cornerRadius = CornerRadius(6f, 6f),
                style = Stroke(width = 1.5f),
            )
        } else {
            drawRoundRect(
                color = tabColor,
                topLeft = Offset(leftX, topY),
                size = Size(tabW, tabH),
                cornerRadius = CornerRadius(6f, 6f),
            )
        }
    }
}

