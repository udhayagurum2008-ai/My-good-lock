package com.example.ui.edgeglow

import androidx.compose.animation.core.animateFloat
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.EdgeGlowConfig
import com.example.data.model.EdgeGlowPalette
import com.example.data.model.EdgeGlowSpeed
import com.example.data.model.InstalledAppInfo
import com.example.ui.components.AppPickerDialog
import com.example.ui.theme.LocalStatusColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun EdgeGlowScreen(
    state: EdgeGlowUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onUpdateConfig: ((EdgeGlowConfig) -> EdgeGlowConfig) -> Unit,
    onTestGlow: () -> Unit,
    onRequestLoadApps: () -> Unit,
    onToggleSelectedApp: (InstalledAppInfo, Boolean) -> Unit,
    onRemoveSelectedApp: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    var showAppPicker by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Edge glow") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("edge_glow_back_button")) {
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
                    .testTag("edge_glow_list"),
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
                                Text("Enable edge glow", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        state.isPaused -> "Currently paused by Pause all."
                                        state.isEnabled && !state.listenerReady -> "Needs Notification access turned on."
                                        state.isEnabled && !state.canDrawGlow -> "Needs Accessibility or Draw over other apps."
                                        state.isEnabled -> "Pulses screen edges when alerts arrive (screen-on only)."
                                        else -> "Off by default. Never wakes the screen."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("edge_glow_master_switch"),
                            )
                        }
                    }
                }

                if (!state.listenerReady || !state.canDrawGlow) {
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
                                        text = when {
                                            !state.listenerReady -> "Allow Notification access so Edge glow knows when alerts arrive."
                                            else -> "Allow Accessibility service OR Draw over other apps to draw the glow."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onOpenPermissions,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("edge_glow_fix_perm_button"),
                                ) { Text("Fix") }
                            }
                        }
                    }
                }

                item(key = "preview") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            EdgeGlowMiniPreview(config = state.config)
                            Button(
                                onClick = onTestGlow,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("edge_glow_test_button"),
                            ) {
                                Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text("Test glow now")
                            }
                        }
                    }
                }

                item(key = "color") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text("Glow color", style = MaterialTheme.typography.titleMedium)
                            FlowRow(
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                EdgeGlowPalette.presets.forEach { (name, hex) ->
                                    val selected = state.config.colorHex == hex
                                    val swatchColor = Color(hex)
                                    Box(
                                        modifier = Modifier
                                            .minimumInteractiveComponentSize()
                                            .size(44.dp)
                                            .clip(CircleShape)
                                            .background(swatchColor)
                                            .border(
                                                width = if (selected) 3.dp else 1.dp,
                                                color = if (selected) Color.White else statusColors.cardBorder,
                                                shape = CircleShape,
                                            )
                                            .clickable {
                                                onUpdateConfig { it.copy(colorHex = hex) }
                                            }
                                            .testTag("glow_color_${name.lowercase()}"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        if (selected) {
                                            Icon(
                                                imageVector = Icons.Rounded.Check,
                                                contentDescription = "$name selected",
                                                tint = Color.Black,
                                                modifier = Modifier.size(20.dp),
                                            )
                                        }
                                    }
                                }
                            }

                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Auto-match app icon color", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Samples the notifying app's icon color locally; falls back to the preset above.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.config.autoMatchAppIcon,
                                    onCheckedChange = { checked ->
                                        onUpdateConfig { it.copy(autoMatchAppIcon = checked) }
                                    },
                                    modifier = Modifier.testTag("edge_glow_auto_color_switch"),
                                )
                            }
                        }
                    }
                }

                item(key = "style") {
                    Surface(
                        color = MaterialTheme.colorScheme.surfaceContainer,
                        shape = RoundedCornerShape(20.dp),
                        border = BorderStroke(1.dp, statusColors.cardBorder),
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Column(
                            modifier = Modifier.padding(16.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                ) {
                                    Text("Border thickness", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "${state.config.thicknessDp.roundToInt()} dp",
                                        style = MaterialTheme.typography.labelLarge,
                                        color = MaterialTheme.colorScheme.primary,
                                    )
                                }
                                Slider(
                                    value = state.config.thicknessDp,
                                    onValueChange = { v -> onUpdateConfig { it.copy(thicknessDp = v) } },
                                    valueRange = 3f..14f,
                                    steps = 10,
                                    modifier = Modifier.testTag("edge_glow_thickness_slider"),
                                )
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Animation speed", style = MaterialTheme.typography.titleMedium)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    EdgeGlowSpeed.entries.forEachIndexed { index, speed ->
                                        SegmentedButton(
                                            selected = state.config.speed == speed,
                                            onClick = { onUpdateConfig { it.copy(speed = speed) } },
                                            shape = SegmentedButtonDefaults.itemShape(
                                                index = index,
                                                count = EdgeGlowSpeed.entries.size,
                                            ),
                                            modifier = Modifier.testTag("glow_speed_${speed.name.lowercase()}"),
                                        ) {
                                            Text(speed.label)
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                item(key = "app_filter") {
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
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("Only selected apps", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        if (state.config.onlySelectedApps) {
                                            "Glows only for the apps picked below."
                                        } else {
                                            "Glows for all non-excluded apps."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.config.onlySelectedApps,
                                    onCheckedChange = { checked ->
                                        onUpdateConfig { it.copy(onlySelectedApps = checked) }
                                    },
                                    modifier = Modifier.testTag("edge_glow_only_selected_switch"),
                                )
                            }

                            if (state.config.onlySelectedApps) {
                                OutlinedButton(
                                    onClick = {
                                        onRequestLoadApps()
                                        showAppPicker = true
                                    },
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("edge_glow_pick_apps_button"),
                                ) {
                                    Text("Choose apps (${state.selectedApps.size})")
                                }
                                if (state.selectedApps.isNotEmpty()) {
                                    FlowRow(
                                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                                        verticalArrangement = Arrangement.spacedBy(4.dp),
                                    ) {
                                        state.selectedApps.forEach { app ->
                                            InputChip(
                                                selected = true,
                                                onClick = { onRemoveSelectedApp(app.packageName) },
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
                }

                item(key = "battery_note") {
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
                            Icon(
                                Icons.Rounded.Info,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "Screen-on only: Edge glow never wakes the screen, never holds wake locks, stops immediately when Pause all is tapped, and honors Android's Remove animations setting.",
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
            title = "Select Edge glow apps",
            apps = state.installedApps,
            isLoading = state.isLoadingApps,
            selectedPackages = state.selectedApps.map { it.packageName }.toSet(),
            multiSelect = true,
            onAppClick = { app ->
                val currentlySelected = state.selectedApps.any { it.packageName == app.packageName }
                onToggleSelectedApp(app, !currentlySelected)
            },
            onDismiss = { showAppPicker = false },
        )
    }
}

@Composable
private fun EdgeGlowMiniPreview(config: EdgeGlowConfig) {
    val reduceMotion = com.example.ui.theme.LocalReduceMotion.current
    val baseColor = Color(config.colorHex)
    val screenBg = MaterialTheme.colorScheme.background
    val transition = androidx.compose.animation.core.rememberInfiniteTransition(label = "edge_glow_preview")
    val angle = if (reduceMotion) {
        0f
    } else {
        transition.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = androidx.compose.animation.core.infiniteRepeatable(
                animation = androidx.compose.animation.core.tween(
                    durationMillis = config.speed.durationMs.toInt().coerceAtLeast(800),
                    easing = androidx.compose.animation.core.LinearEasing,
                ),
            ),
            label = "edge_glow_sweep_angle",
        ).value
    }

    androidx.compose.foundation.Canvas(
        modifier = Modifier.size(width = 116.dp, height = 196.dp),
    ) {
        val strokePx = config.thicknessDp.dp.toPx().coerceIn(3f, 14f) * 0.72f
        val inset = strokePx
        val cr = androidx.compose.ui.geometry.CornerRadius(24f, 24f)
        drawRoundRect(color = screenBg, cornerRadius = cr)

        val colors = intArrayOf(
            android.graphics.Color.argb(255, (baseColor.red * 255).toInt(), (baseColor.green * 255).toInt(), (baseColor.blue * 255).toInt()),
            android.graphics.Color.rgb(0x81, 0x8C, 0xF8),
            android.graphics.Color.argb(40, (baseColor.red * 255).toInt(), (baseColor.green * 255).toInt(), (baseColor.blue * 255).toInt()),
            android.graphics.Color.argb(255, (baseColor.red * 255).toInt(), (baseColor.green * 255).toInt(), (baseColor.blue * 255).toInt()),
        )
        val sweep = android.graphics.SweepGradient(
            size.width / 2f,
            size.height / 2f,
            colors,
            floatArrayOf(0f, 0.30f, 0.65f, 1f),
        )
        val matrix = android.graphics.Matrix().apply {
            setRotate(angle, size.width / 2f, size.height / 2f)
        }
        sweep.setLocalMatrix(matrix)

        drawRoundRect(
            brush = androidx.compose.ui.graphics.ShaderBrush(sweep),
            topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
            size = androidx.compose.ui.geometry.Size(size.width - inset * 2f, size.height - inset * 2f),
            cornerRadius = cr,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = strokePx),
        )
        drawRoundRect(
            color = Color(0xFF272C3A),
            topLeft = androidx.compose.ui.geometry.Offset(1.5f, 1.5f),
            size = androidx.compose.ui.geometry.Size(size.width - 3f, size.height - 3f),
            cornerRadius = cr,
            style = androidx.compose.ui.graphics.drawscope.Stroke(width = 2f),
        )
        drawCircle(
            color = Color(0xFF272C3A),
            radius = 4f,
            center = androidx.compose.ui.geometry.Offset(size.width / 2f, 16f),
        )
    }
}
