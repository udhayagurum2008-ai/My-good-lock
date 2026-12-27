package com.example.ui.gestures

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ContentCopy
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.model.EdgeHandlePalette
import com.example.data.model.GestureConfig
import com.example.data.model.GestureSide
import com.example.data.model.QuickActionType
import com.example.data.model.SwipeType
import com.example.ui.components.AppPickerDialog
import com.example.ui.theme.LocalStatusColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EdgeGesturesScreen(
    state: EdgeGesturesUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onUpdateConfig: ((GestureConfig) -> GestureConfig) -> Unit,
    onAutoOffset: () -> Unit = {},
    onSaveBinding: (GestureSide, SwipeType, QuickActionType, com.example.data.model.InstalledAppInfo?) -> Unit,
    onMirrorLeftToRight: () -> Unit,
    onRequestLoadApps: () -> Unit,
    onToggleHiddenApp: (com.example.data.model.InstalledAppInfo) -> Unit,
    onRemoveHiddenApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    var selectedSide by remember { mutableStateOf(GestureSide.RIGHT) }
    var editingSwipe by remember { mutableStateOf<SwipeType?>(null) }
    var pickAppForSwipe by remember { mutableStateOf<SwipeType?>(null) }
    var showHiddenAppsPicker by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Edge gestures") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("gestures_back_button")) {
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
                // Master toggle card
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
                                Text(
                                    text = "Enable edge gestures",
                                    style = MaterialTheme.typography.titleMedium,
                                )
                                Text(
                                    text = when {
                                        state.isPaused -> "Currently paused by Pause all."
                                        state.isEnabled && !state.accessibilityReady -> "Needs Accessibility service turned on."
                                        state.isEnabled -> "Active on enabled screen edges."
                                        else -> "Off by default. Zero battery impact when off."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("gestures_master_switch"),
                            )
                        }
                    }
                }

                if (!state.accessibilityReady) {
                    item(key = "perm_warning") {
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
                                    Text(
                                        text = "Accessibility helper is off",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = statusColors.warning,
                                    )
                                    Text(
                                        text = "Handles stay hidden until My Good Lock Core is enabled.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                TextButton(onClick = onOpenPermissions) {
                                    Text("Fix", color = statusColors.warning)
                                }
                            }
                        }
                    }
                }

                if (state.overlapsSidePanel) {
                    item(key = "overlap_warning") {
                        Surface(
                            color = statusColors.warningContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.45f)),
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
                                    Text(
                                        text = "Overlaps Side Panel handle",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = statusColors.warning,
                                    )
                                    Text(
                                        text = "Both handles sit on the ${state.sidePanelConfig.side.label.lowercase()}. Tap Offset to separate them.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                TextButton(onClick = onAutoOffset) {
                                    Text("Offset", color = statusColors.warning)
                                }
                            }
                        }
                    }
                }

                // Live visual handle preview
                item(key = "preview") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, statusColors.subtleBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Text(
                                text = "Handle preview",
                                style = MaterialTheme.typography.titleSmall,
                                modifier = Modifier.align(Alignment.Start),
                            )
                            GesturePreviewCanvas(config = state.config)
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceEvenly,
                            ) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Left edge", style = MaterialTheme.typography.bodyMedium)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = state.config.leftEnabled,
                                        onCheckedChange = { checked ->
                                            onUpdateConfig { it.copy(leftEnabled = checked) }
                                        },
                                        modifier = Modifier.testTag("gestures_left_switch"),
                                    )
                                }
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Text("Right edge", style = MaterialTheme.typography.bodyMedium)
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Switch(
                                        checked = state.config.rightEnabled,
                                        onCheckedChange = { checked ->
                                            onUpdateConfig { it.copy(rightEnabled = checked) }
                                        },
                                        modifier = Modifier.testTag("gestures_right_switch"),
                                    )
                                }
                            }
                        }
                    }
                }

                // Geometry sliders
                item(key = "sliders") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, statusColors.subtleBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text("Handle size & position", style = MaterialTheme.typography.titleSmall)
                            SliderSettingRow(
                                label = "Vertical position",
                                valueLabel = "${(state.config.verticalPositionPercent * 100).roundToInt()}%",
                                value = state.config.verticalPositionPercent,
                                valueRange = 0.15f..0.85f,
                                onValueChange = { v -> onUpdateConfig { it.copy(verticalPositionPercent = v) } },
                            )
                            SliderSettingRow(
                                label = "Height",
                                valueLabel = "${state.config.heightDp.roundToInt()} dp",
                                value = state.config.heightDp,
                                valueRange = 60f..340f,
                                onValueChange = { v -> onUpdateConfig { it.copy(heightDp = v) } },
                            )
                            SliderSettingRow(
                                label = "Touch width",
                                valueLabel = "${state.config.widthDp.roundToInt()} dp",
                                value = state.config.widthDp,
                                valueRange = 8f..36f,
                                onValueChange = { v -> onUpdateConfig { it.copy(widthDp = v) } },
                            )
                            SliderSettingRow(
                                label = "Transparency",
                                valueLabel = if (state.config.transparencyPercent >= 0.995f) {
                                    "100% (invisible)"
                                } else {
                                    "${(state.config.transparencyPercent * 100).roundToInt()}%"
                                },
                                value = state.config.transparencyPercent,
                                valueRange = 0f..1f,
                                onValueChange = { v -> onUpdateConfig { it.copy(transparencyPercent = v) } },
                            )
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        "Handle color",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    TextButton(
                                        onClick = { onUpdateConfig { it.copy(transparencyPercent = 1f) } },
                                        contentPadding = PaddingValues(horizontal = 8.dp, vertical = 2.dp),
                                    ) {
                                        Text("Make invisible", style = MaterialTheme.typography.labelSmall)
                                    }
                                }
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    EdgeHandlePalette.swatches.forEach { (name, hex) ->
                                        val selected = state.config.handleColorHex == hex && state.config.transparencyPercent < 0.995f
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
                                                            handleColorHex = hex,
                                                            transparencyPercent = if (it.transparencyPercent >= 0.995f) 0.5f else it.transparencyPercent,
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
                        }
                    }
                }

                // Swipe mappings header + side selector
                item(key = "swipe_header") {
                    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text("Swipe actions", style = MaterialTheme.typography.titleMedium)
                            TextButton(onClick = onMirrorLeftToRight) {
                                Icon(Icons.Rounded.ContentCopy, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Mirror L → R")
                            }
                        }
                        SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                            GestureSide.entries.forEachIndexed { index, side ->
                                SegmentedButton(
                                    selected = selectedSide == side,
                                    onClick = { selectedSide = side },
                                    shape = SegmentedButtonDefaults.itemShape(
                                        index = index,
                                        count = GestureSide.entries.size,
                                    ),
                                ) {
                                    Text(side.label)
                                }
                            }
                        }
                    }
                }

                items(SwipeType.entries, key = { "${selectedSide.name}_${it.name}" }) { swipe ->
                    val binding = state.bindings[selectedSide to swipe]
                    val actionLabel = binding?.displayLabel() ?: "No action"
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, statusColors.subtleBorder),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { editingSwipe = swipe },
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(
                                    text = swipe.label,
                                    style = MaterialTheme.typography.titleSmall,
                                )
                                Text(
                                    text = "${swipe.directionLabel} • ${if (swipe.isLong) "Hold pull past 108 dp" else "Quick pull past 36 dp"}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Text(
                                text = actionLabel,
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.primary,
                            )
                            Icon(
                                imageVector = Icons.Rounded.ChevronRight,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                // Hide in games & apps
                item(key = "hide_rules") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = MaterialTheme.shapes.medium,
                        border = BorderStroke(1.dp, statusColors.subtleBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Hide in games", style = MaterialTheme.typography.titleSmall)
                                    Text(
                                        text = "Uses app category only (keeps screen text reading off).",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.config.hideInGames,
                                    onCheckedChange = { checked ->
                                        onUpdateConfig { it.copy(hideInGames = checked) }
                                    },
                                )
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text("Hidden in chosen apps (${state.hiddenApps.size})", style = MaterialTheme.typography.titleSmall)
                                FilledTonalButton(
                                    onClick = {
                                        onRequestLoadApps()
                                        showHiddenAppsPicker = true
                                    },
                                ) {
                                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("Choose")
                                }
                            }

                            if (state.hiddenApps.isEmpty()) {
                                Text(
                                    text = "No apps excluded yet.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            } else {
                                state.hiddenApps.forEach { hidden ->
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Text(
                                            text = hidden.appLabel,
                                            style = MaterialTheme.typography.bodyMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        IconButton(onClick = { onRemoveHiddenApp(hidden.packageName) }) {
                                            Icon(Icons.Rounded.Close, contentDescription = "Remove ${hidden.appLabel}")
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    // Action picker dialog for a swipe slot
    editingSwipe?.let { swipe ->
        val actions = QuickActionType.entries.filter { it != QuickActionType.OPEN_MY_GOOD_LOCK }
        AlertDialog(
            onDismissRequest = { editingSwipe = null },
            title = { Text("${selectedSide.label} • ${swipe.label}") },
            text = {
                LazyColumn(
                    modifier = Modifier.height(340.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp),
                ) {
                    items(actions) { action ->
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable {
                                    if (action == QuickActionType.OPEN_APP) {
                                        editingSwipe = null
                                        onRequestLoadApps()
                                        pickAppForSwipe = swipe
                                    } else {
                                        onSaveBinding(selectedSide, swipe, action, null)
                                        editingSwipe = null
                                    }
                                }
                                .padding(horizontal = 6.dp, vertical = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Icon(
                                imageVector = action.icon,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(modifier = Modifier.width(12.dp))
                            Text(action.label, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { editingSwipe = null }) { Text("Cancel") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }

    pickAppForSwipe?.let { swipe ->
        AppPickerDialog(
            title = "Choose app to open",
            apps = state.installedApps,
            isLoading = state.isLoadingApps,
            onAppClick = { app ->
                onSaveBinding(selectedSide, swipe, QuickActionType.OPEN_APP, app)
                pickAppForSwipe = null
            },
            onDismiss = { pickAppForSwipe = null },
        )
    }

    if (showHiddenAppsPicker) {
        AppPickerDialog(
            title = "Hide gestures in apps",
            apps = state.installedApps,
            isLoading = state.isLoadingApps,
            selectedPackages = state.hiddenApps.map { it.packageName }.toSet(),
            multiSelect = true,
            onAppClick = onToggleHiddenApp,
            onDismiss = { showHiddenAppsPicker = false },
        )
    }
}

@Composable
private fun GesturePreviewCanvas(config: GestureConfig) {
    val outlineColor = MaterialTheme.colorScheme.outline
    val surfaceColor = MaterialTheme.colorScheme.background
    val alpha = (1f - config.transparencyPercent).coerceIn(0f, 1f)
    val baseColor = Color(config.handleColorHex)
    val handleColor = baseColor.copy(alpha = alpha)
    val guideColor = baseColor.copy(alpha = if (alpha <= 0.01f) 0.2f else 0.28f)

    Canvas(
        modifier = Modifier
            .width(120.dp)
            .height(210.dp),
    ) {
        drawRoundRect(
            color = surfaceColor,
            cornerRadius = CornerRadius(24f, 24f),
        )
        drawRoundRect(
            color = outlineColor,
            cornerRadius = CornerRadius(24f, 24f),
            style = Stroke(width = 3f),
        )
        // Phone punch-hole camera dot
        drawCircle(
            color = outlineColor,
            radius = 4f,
            center = Offset(size.width / 2f, 16f),
        )
        val heightFrac = (config.heightDp / 680f).coerceIn(0.12f, 0.55f)
        val handleH = size.height * heightFrac
        val handleW = (config.widthDp / 2f).coerceIn(6f, 20f)
        val topY = (size.height * config.verticalPositionPercent - handleH / 2f)
            .coerceIn(12f, size.height - handleH - 12f)
        val midY = topY + handleH / 2f
        val invisibleOutline = outlineColor.copy(alpha = 0.45f)

        if (config.leftEnabled) {
            if (alpha <= 0.01f) {
                drawRoundRect(
                    color = invisibleOutline,
                    topLeft = Offset(3f, topY),
                    size = Size(handleW, handleH),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 1.5f),
                )
            } else {
                drawRoundRect(
                    color = handleColor,
                    topLeft = Offset(3f, topY),
                    size = Size(handleW, handleH),
                    cornerRadius = CornerRadius(8f, 8f),
                )
            }
            // Straight, Diagonal Up (~26 deg), Diagonal Down (~26 deg) guides
            drawLine(guideColor, Offset(handleW + 6f, midY), Offset(handleW + 30f, midY), strokeWidth = 2f)
            drawLine(guideColor, Offset(handleW + 6f, midY), Offset(handleW + 28f, midY - 14f), strokeWidth = 2f)
            drawLine(guideColor, Offset(handleW + 6f, midY), Offset(handleW + 28f, midY + 14f), strokeWidth = 2f)
        }
        if (config.rightEnabled) {
            if (alpha <= 0.01f) {
                drawRoundRect(
                    color = invisibleOutline,
                    topLeft = Offset(size.width - handleW - 3f, topY),
                    size = Size(handleW, handleH),
                    cornerRadius = CornerRadius(8f, 8f),
                    style = Stroke(width = 1.5f),
                )
            } else {
                drawRoundRect(
                    color = handleColor,
                    topLeft = Offset(size.width - handleW - 3f, topY),
                    size = Size(handleW, handleH),
                    cornerRadius = CornerRadius(8f, 8f),
                )
            }
            drawLine(guideColor, Offset(size.width - handleW - 6f, midY), Offset(size.width - handleW - 30f, midY), strokeWidth = 2f)
            drawLine(guideColor, Offset(size.width - handleW - 6f, midY), Offset(size.width - handleW - 28f, midY - 14f), strokeWidth = 2f)
            drawLine(guideColor, Offset(size.width - handleW - 6f, midY), Offset(size.width - handleW - 28f, midY + 14f), strokeWidth = 2f)
        }
    }
}

@Composable
private fun SliderSettingRow(
    label: String,
    valueLabel: String,
    value: Float,
    valueRange: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(
                valueLabel,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary,
                fontWeight = FontWeight.SemiBold,
            )
        }
        Slider(
            value = value,
            onValueChange = onValueChange,
            valueRange = valueRange,
        )
    }
}
