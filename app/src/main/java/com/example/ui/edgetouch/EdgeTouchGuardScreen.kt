package com.example.ui.edgetouch

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EdgeTouchGuardConfig
import com.example.data.model.InstalledAppInfo
import com.example.ui.components.AppPickerDialog
import com.example.ui.theme.LocalStatusColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EdgeTouchGuardScreen(
    state: EdgeTouchGuardUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onUpdateConfig: ((EdgeTouchGuardConfig) -> EdgeTouchGuardConfig) -> Unit,
    onRequestLoadApps: () -> Unit,
    onToggleExcludedApp: (InstalledAppInfo, Boolean) -> Unit,
    onRemoveExcludedApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    var showAppPicker by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Edge touch guard") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("edge_touch_guard_back_button")) {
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
                    .widthIn(max = 720.dp)
                    .testTag("edge_touch_guard_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "master") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Enable edge touch guard", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        state.isPaused -> "Currently paused by Pause all."
                                        state.isEnabled && !state.canDrawStrips -> "Needs Accessibility or Draw over other apps."
                                        state.isEnabled -> "Absorbs accidental palm & grip touches along edges."
                                        else -> "Off by default. Pause all removes strips instantly."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("edge_touch_guard_master_switch"),
                            )
                        }
                    }
                }

                if (!state.canDrawStrips) {
                    item(key = "perm_warning") {
                        Surface(
                            color = statusColors.warning.copy(alpha = 0.14f),
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(14.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Rounded.WarningAmber, contentDescription = null, tint = statusColors.warning)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Setup needed", style = MaterialTheme.typography.titleSmall, color = statusColors.warning)
                                    Text(
                                        "Allow Accessibility service OR Draw over other apps to draw bezel strips.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onOpenPermissions,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("edge_touch_guard_fix_perm_button"),
                                ) { Text("Fix") }
                            }
                        }
                    }
                }

                item(key = "edges") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Active edges", style = MaterialTheme.typography.titleMedium)
                            GuardSwitchRow(
                                title = "Left edge strip",
                                subtitle = "Protects against left-hand palm touches.",
                                checked = state.config.leftEnabled,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(leftEnabled = v) } },
                            )
                            GuardSwitchRow(
                                title = "Right edge strip",
                                subtitle = "Protects against right-hand grip touches.",
                                checked = state.config.rightEnabled,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(rightEnabled = v) } },
                            )
                            GuardSwitchRow(
                                title = "Show positioning outline",
                                subtitle = "Makes strips faintly cyan while tuning size, then turn off.",
                                checked = state.config.showDebugTint,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(showDebugTint = v) } },
                            )
                            GuardSwitchRow(
                                title = "Auto-hide in landscape",
                                subtitle = "Recommended for games and full-screen video.",
                                checked = state.config.hideInLandscape,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(hideInLandscape = v) } },
                            )
                        }
                    }
                }

                item(key = "geometry") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            Text("Strip size & position", style = MaterialTheme.typography.titleMedium)

                            EdgeTouchGuardPreviewCard(config = state.config)

                            LabeledSlider(
                                label = "Strip width",
                                valueText = "${state.config.stripWidthDp.roundToInt()} dp",
                                value = state.config.stripWidthDp,
                                range = 4f..28f,
                                onValueChange = { v -> onUpdateConfig { it.copy(stripWidthDp = v) } },
                            )
                            LabeledSlider(
                                label = "Strip height",
                                valueText = "${(state.config.heightPercent * 100).roundToInt()}%",
                                value = state.config.heightPercent,
                                range = 0.25f..1.0f,
                                onValueChange = { v -> onUpdateConfig { it.copy(heightPercent = v) } },
                            )
                            LabeledSlider(
                                label = "Vertical position",
                                valueText = "${(state.config.verticalPositionPercent * 100).roundToInt()}%",
                                value = state.config.verticalPositionPercent,
                                range = 0.15f..0.85f,
                                onValueChange = { v -> onUpdateConfig { it.copy(verticalPositionPercent = v) } },
                            )
                        }
                    }
                }

                item(key = "exclusions") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Icon(Icons.Rounded.Block, contentDescription = null, tint = MaterialTheme.colorScheme.secondary, modifier = Modifier.size(20.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = "Pause in apps (${state.excludedApps.size})",
                                    style = MaterialTheme.typography.titleMedium,
                                    modifier = Modifier.weight(1f),
                                )
                                OutlinedButton(
                                    onClick = {
                                        onRequestLoadApps()
                                        showAppPicker = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("edge_touch_guard_exclude_button"),
                                ) { Text("Manage") }
                            }
                            Text(
                                text = "Requires Accessibility service to detect the foreground app automatically.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (state.excludedApps.isNotEmpty()) {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(4.dp),
                                ) {
                                    state.excludedApps.forEach { app ->
                                        InputChip(
                                            selected = false,
                                            onClick = { onRemoveExcludedApp(app.packageName) },
                                            label = { Text(app.appLabel, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                            trailingIcon = {
                                                Icon(
                                                    Icons.Rounded.Close,
                                                    contentDescription = "Remove ${app.appLabel}",
                                                    modifier = Modifier.size(16.dp),
                                                )
                                            },
                                            shape = RoundedCornerShape(50),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "safety") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainerHigh,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Row(
                            modifier = Modifier.padding(14.dp),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Icon(Icons.Rounded.Security, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Tip: keep strip width between 8–14 dp so it does not interfere with back swipes or Edge gestures. Tap the Pause all quick tile anytime to clear strips immediately.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }

    if (showAppPicker) {
        AppPickerDialog(
            title = "Pause Edge touch guard in",
            apps = state.installedApps,
            isLoading = state.isLoadingApps,
            selectedPackages = state.excludedApps.map { it.packageName }.toSet(),
            multiSelect = true,
            onAppClick = { app ->
                val currentlyExcluded = state.excludedApps.any { it.packageName == app.packageName }
                onToggleExcludedApp(app, !currentlyExcluded)
            },
            onDismiss = { showAppPicker = false },
        )
    }
}

@Composable
private fun GuardSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onCheckedChange)
    }
}

@Composable
private fun LabeledSlider(
    label: String,
    valueText: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    onValueChange: (Float) -> Unit,
) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodyMedium)
            Text(valueText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onValueChange, valueRange = range)
    }
}

@Composable
private fun EdgeTouchGuardPreviewCard(config: EdgeTouchGuardConfig) {
    val outlineColor = MaterialTheme.colorScheme.outline
    val screenBg = MaterialTheme.colorScheme.background
    val tintFill = MaterialTheme.colorScheme.primary.copy(alpha = if (config.showDebugTint) 0.42f else 0.24f)
    val tintStroke = MaterialTheme.colorScheme.primary.copy(alpha = if (config.showDebugTint) 0.95f else 0.65f)

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Canvas(
            modifier = Modifier
                .width(124.dp)
                .size(width = 124.dp, height = 216.dp),
        ) {
            val cr = androidx.compose.ui.geometry.CornerRadius(24f, 24f)
            drawRoundRect(color = screenBg, cornerRadius = cr)
            drawRoundRect(
                color = outlineColor,
                cornerRadius = cr,
                style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3f),
            )
            // Tiny top camera notch hint
            drawCircle(
                color = outlineColor,
                radius = 4f,
                center = androidx.compose.ui.geometry.Offset(size.width / 2f, 14f),
            )

            val stripH = size.height * config.heightPercent.coerceIn(0.25f, 1f)
            val stripW = (config.stripWidthDp / 28f * 26f).coerceIn(5f, 26f)
            val topY = (size.height * config.verticalPositionPercent.coerceIn(0.15f, 0.85f) - stripH / 2f)
                .coerceIn(6f, size.height - stripH - 6f)

            if (config.leftEnabled) {
                drawRoundRect(
                    color = tintFill,
                    topLeft = androidx.compose.ui.geometry.Offset(3f, topY),
                    size = androidx.compose.ui.geometry.Size(stripW, stripH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                )
                drawRoundRect(
                    color = tintStroke,
                    topLeft = androidx.compose.ui.geometry.Offset(3f, topY),
                    size = androidx.compose.ui.geometry.Size(stripW, stripH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f),
                )
            }
            if (config.rightEnabled) {
                drawRoundRect(
                    color = tintFill,
                    topLeft = androidx.compose.ui.geometry.Offset(size.width - stripW - 3f, topY),
                    size = androidx.compose.ui.geometry.Size(stripW, stripH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                )
                drawRoundRect(
                    color = tintStroke,
                    topLeft = androidx.compose.ui.geometry.Offset(size.width - stripW - 3f, topY),
                    size = androidx.compose.ui.geometry.Size(stripW, stripH),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(6f, 6f),
                    style = androidx.compose.ui.graphics.drawscope.Stroke(width = 1.6f),
                )
            }
        }
    }
}
