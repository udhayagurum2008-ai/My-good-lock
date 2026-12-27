package com.example.ui.volume

import android.media.AudioManager
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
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
import androidx.compose.material.icons.rounded.Alarm
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RingVolume
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.model.GestureSide
import com.example.data.model.VolumePanelConfig
import com.example.data.model.VolumePanelDismissDelay
import com.example.ui.theme.LocalStatusColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VolumePanelScreen(
    state: VolumePanelUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onUpdateConfig: ((VolumePanelConfig) -> VolumePanelConfig) -> Unit,
    onSetStreamVolume: (Int, Int) -> Unit,
    onSetRingerMode: (Int) -> Unit,
    onPreviewPanel: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Custom volume panel") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("volume_panel_back_button")) {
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
                    .testTag("volume_panel_list"),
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
                                Text("Enable custom volume panel", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        state.isPaused -> "Currently paused by Pause all."
                                        state.isEnabled && !state.canShowOverlay -> "Needs Accessibility or Draw over other apps."
                                        state.isEnabled -> "Opens from Side panel or Edge gestures."
                                        else -> "Off by default. Falls back to Android's native panel."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("volume_panel_master_switch"),
                            )
                        }
                    }
                }

                if (!state.canShowOverlay) {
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
                                    Text("Overlay setup needed", style = MaterialTheme.typography.titleSmall, color = statusColors.warning)
                                    Text(
                                        "Allow Accessibility service OR Draw over other apps to display the floating sliders.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onOpenPermissions,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("volume_panel_fix_perm_button"),
                                ) { Text("Fix") }
                            }
                        }
                    }
                }

                item(key = "preview") {
                    Button(
                        onClick = onPreviewPanel,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("volume_panel_preview_button"),
                    ) {
                        Icon(Icons.Rounded.GraphicEq, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("Open floating volume panel")
                    }
                }

                // Live stream sliders directly usable inside the app too
                item(key = "live_levels") {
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
                            Text("Live device volumes", style = MaterialTheme.typography.titleMedium)

                            LiveSliderRow(
                                icon = Icons.Rounded.MusicNote,
                                label = "Media",
                                value = state.levels.media,
                                min = state.levels.mediaMin,
                                max = state.levels.mediaMax,
                                onChange = { onSetStreamVolume(AudioManager.STREAM_MUSIC, it) },
                            )
                            LiveSliderRow(
                                icon = Icons.Rounded.RingVolume,
                                label = "Ring",
                                value = state.levels.ring,
                                min = state.levels.ringMin,
                                max = state.levels.ringMax,
                                onChange = { onSetStreamVolume(AudioManager.STREAM_RING, it) },
                            )
                            LiveSliderRow(
                                icon = Icons.Rounded.Notifications,
                                label = "Notifications",
                                value = state.levels.notification,
                                min = state.levels.notificationMin,
                                max = state.levels.notificationMax,
                                onChange = { onSetStreamVolume(AudioManager.STREAM_NOTIFICATION, it) },
                            )
                            LiveSliderRow(
                                icon = Icons.Rounded.Alarm,
                                label = "Alarm",
                                value = state.levels.alarm,
                                min = state.levels.alarmMin,
                                max = state.levels.alarmMax,
                                onChange = { onSetStreamVolume(AudioManager.STREAM_ALARM, it) },
                            )

                            val modes = listOf(
                                AudioManager.RINGER_MODE_NORMAL to "Sound",
                                AudioManager.RINGER_MODE_VIBRATE to "Vibrate",
                                AudioManager.RINGER_MODE_SILENT to "Silent",
                            )
                            SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                modes.forEachIndexed { index, (mode, label) ->
                                    SegmentedButton(
                                        selected = state.levels.ringerMode == mode,
                                        onClick = { onSetRingerMode(mode) },
                                        shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                                        modifier = Modifier.testTag("volume_ringer_${label.lowercase()}"),
                                    ) {
                                        Text(label)
                                    }
                                }
                            }
                            if (!state.dndGranted) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Text(
                                        text = "Silent mode requires Do Not Disturb access.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = statusColors.warning,
                                        modifier = Modifier.weight(1f),
                                    )
                                    androidx.compose.material3.TextButton(onClick = onOpenPermissions) {
                                        Text("Allow", color = statusColors.warning)
                                    }
                                }
                            }
                        }
                    }
                }

                // Floating panel layout settings
                item(key = "layout") {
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
                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Panel side", style = MaterialTheme.typography.titleMedium)
                                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                                    GestureSide.entries.forEachIndexed { index, side ->
                                        SegmentedButton(
                                            selected = state.config.side == side,
                                            onClick = { onUpdateConfig { it.copy(side = side) } },
                                            shape = SegmentedButtonDefaults.itemShape(index, GestureSide.entries.size),
                                        ) { Text(side.label) }
                                    }
                                }
                            }

                            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                Text("Auto-hide after", style = MaterialTheme.typography.titleMedium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    VolumePanelDismissDelay.entries.forEach { delay ->
                                        FilterChip(
                                            selected = state.config.autoDismissMs == delay.durationMs,
                                            onClick = { onUpdateConfig { it.copy(autoDismissMs = delay.durationMs) } },
                                            label = { Text(delay.label) },
                                            shape = RoundedCornerShape(50),
                                            colors = FilterChipDefaults.filterChipColors(
                                                selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                selectedLabelColor = MaterialTheme.colorScheme.primary,
                                            ),
                                        )
                                    }
                                }
                            }

                            ToggleRow(
                                title = "Show stream names",
                                subtitle = "Displays Media, Ring, Notifications & Alarm labels.",
                                checked = state.config.showStreamLabels,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(showStreamLabels = v) } },
                            )
                            ToggleRow(
                                title = "Show ringer cycle button",
                                subtitle = "Tap to cycle Sound / Vibrate / Silent.",
                                checked = state.config.showRingerToggle,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(showRingerToggle = v) } },
                            )
                            ToggleRow(
                                title = "Show mute media button",
                                subtitle = "One-tap mute & restore for media audio.",
                                checked = state.config.showQuickMuteButton,
                                onCheckedChange = { v -> onUpdateConfig { it.copy(showQuickMuteButton = v) } },
                            )
                        }
                    }
                }

                item(key = "caveat") {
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
                            Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                            Text(
                                text = "Honest Android note: standard apps without root cannot replace One UI's built-in panel on hardware volume key presses. Use this custom panel from the Side panel, an Edge gesture, or the button above.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveSliderRow(
    icon: ImageVector,
    label: String,
    value: Int,
    min: Int = 0,
    max: Int,
    onChange: (Int) -> Unit,
) {
    val span = (max - min).coerceAtLeast(1)
    val pct = (((value - min).coerceAtLeast(0) * 100f) / span).roundToInt()
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(label, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
            Text("$pct%", style = MaterialTheme.typography.labelLarge, color = LocalStatusColors.current.mutedText)
        }
        Slider(
            value = value.toFloat().coerceIn(min.toFloat(), max.toFloat()),
            onValueChange = { onChange(it.roundToInt()) },
            valueRange = min.toFloat()..max.toFloat().coerceAtLeast(min.toFloat() + 1f),
        )
    }
}

@Composable
private fun ToggleRow(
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
