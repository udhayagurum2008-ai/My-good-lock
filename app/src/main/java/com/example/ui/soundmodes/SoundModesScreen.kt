package com.example.ui.soundmodes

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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bedtime
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.School
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.data.local.SoundModeProfileEntity
import com.example.data.model.RingerModeHelper
import com.example.data.model.SoundModeIconKeys
import com.example.ui.theme.LocalStatusColors
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SoundModesScreen(
    state: SoundModesUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onApplyProfile: (SoundModeProfileEntity) -> Unit,
    onRevertPrevious: () -> Unit,
    onSaveProfile: (SoundModeProfileEntity?, String, String, Int, Int, Int, Int, Int) -> Unit,
    onDeleteCustomProfile: (String) -> Unit,
    onResetBuiltIns: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    var editingProfile by remember { mutableStateOf<SoundModeProfileEntity?>(null) }
    var showEditor by remember { mutableStateOf(false) }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Sound modes") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("sound_modes_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    TextButton(
                        onClick = onResetBuiltIns,
                        modifier = Modifier.testTag("sound_modes_reset_button"),
                    ) { Text("Reset") }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingProfile = null
                    showEditor = true
                },
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
                shape = RoundedCornerShape(16.dp),
                modifier = Modifier.testTag("sound_modes_add_fab"),
            ) {
                Icon(Icons.Rounded.Add, contentDescription = "New sound profile")
            }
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
                    .testTag("sound_modes_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 96.dp),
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
                                Text("Enable sound modes", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = when {
                                        state.isPaused -> "Currently paused by Pause all."
                                        state.activeSnapshot != null -> "Previous volumes backed up. Ready to revert."
                                        else -> "Saves your original volume levels before switching."
                                    },
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = onToggleEnabled,
                                modifier = Modifier.testTag("sound_modes_master_switch"),
                            )
                        }
                    }
                }

                if (!state.dndGranted) {
                    item(key = "dnd_warning") {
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
                                    Text("Do Not Disturb access optional", style = MaterialTheme.typography.titleSmall, color = statusColors.warning)
                                    Text(
                                        "Needed only if a profile uses Silent mode. Without it, Sleep falls back to Vibrate.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onOpenPermissions,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("sound_modes_fix_dnd_button"),
                                ) { Text("Allow") }
                            }
                        }
                    }
                }

                // Active snapshot banner with one-tap Revert
                state.activeSnapshot?.let { snapshot ->
                    val activeName = state.profiles.firstOrNull { it.id == snapshot.appliedModeId }?.name ?: "Sound mode"
                    item(key = "active_banner") {
                        Surface(
                            color = MaterialTheme.colorScheme.primaryContainer,
                            shape = RoundedCornerShape(20.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)),
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                modifier = Modifier.padding(16.dp),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                Icon(Icons.Rounded.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                                Column(modifier = Modifier.weight(1f)) {
                                    Text("$activeName is active", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        "Original ringer (${RingerModeHelper.label(snapshot.ringerMode)}) and levels are saved.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                FilledTonalButton(
                                    onClick = onRevertPrevious,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("sound_modes_revert_button"),
                                ) {
                                    Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Revert")
                                }
                            }
                        }
                    }
                }

                items(state.profiles, key = { it.id }) { profile ->
                    val isActive = state.activeSnapshot?.appliedModeId == profile.id
                    SoundModeCard(
                        profile = profile,
                        isActive = isActive,
                        onApply = { onApplyProfile(profile) },
                        onEdit = {
                            editingProfile = profile
                            showEditor = true
                        },
                        onDelete = if (!profile.isBuiltIn) {
                            { onDeleteCustomProfile(profile.id) }
                        } else {
                            null
                        },
                    )
                }
            }
        }
    }

    if (showEditor) {
        SoundModeEditorDialog(
            initial = editingProfile,
            onDismiss = { showEditor = false },
            onSave = { name, iconKey, media, ring, notif, alarm, ringerMode ->
                showEditor = false
                onSaveProfile(editingProfile, name, iconKey, media, ring, notif, alarm, ringerMode)
            },
        )
    }
}

@Composable
private fun SoundModeCard(
    profile: SoundModeProfileEntity,
    isActive: Boolean,
    onApply: () -> Unit,
    onEdit: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val statusColors = LocalStatusColors.current
    val icon = iconForKey(profile.iconKey)

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) MaterialTheme.colorScheme.primary else statusColors.cardBorder,
        ),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = if (isActive) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = if (isActive) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(profile.name, style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold))
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainerHigh,
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = RingerModeHelper.label(profile.ringerMode),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = "Media ${profile.mediaPercent}% • Ring ${profile.ringPercent}% • Notif ${profile.notificationPercent}% • Alarm ${profile.alarmPercent}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (isActive) {
                    OutlinedButton(
                        onClick = onApply,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.weight(1f),
                    ) { Text("Re-apply") }
                } else {
                    Button(
                        onClick = onApply,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .weight(1f)
                            .testTag("apply_sound_mode_${profile.id}"),
                    ) { Text("Apply") }
                }
                IconButton(
                    onClick = onEdit,
                    modifier = Modifier.testTag("edit_sound_mode_${profile.id}"),
                ) {
                    Icon(Icons.Rounded.Edit, contentDescription = "Edit ${profile.name}")
                }
                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.testTag("delete_sound_mode_${profile.id}"),
                    ) {
                        Icon(
                            Icons.Rounded.DeleteOutline,
                            contentDescription = "Delete ${profile.name}",
                            tint = statusColors.danger,
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun SoundModeEditorDialog(
    initial: SoundModeProfileEntity?,
    onDismiss: () -> Unit,
    onSave: (String, String, Int, Int, Int, Int, Int) -> Unit,
) {
    var name by remember { mutableStateOf(initial?.name ?: "") }
    var iconKey by remember { mutableStateOf(initial?.iconKey ?: SoundModeIconKeys.CUSTOM) }
    var media by remember { mutableFloatStateOf((initial?.mediaPercent ?: 40).toFloat()) }
    var ring by remember { mutableFloatStateOf((initial?.ringPercent ?: 50).toFloat()) }
    var notif by remember { mutableFloatStateOf((initial?.notificationPercent ?: 50).toFloat()) }
    var alarm by remember { mutableFloatStateOf((initial?.alarmPercent ?: 80).toFloat()) }
    var ringerMode by remember { mutableIntStateOf(initial?.ringerMode ?: AudioManager.RINGER_MODE_NORMAL) }

    val modes = listOf(
        AudioManager.RINGER_MODE_NORMAL to "Sound",
        AudioManager.RINGER_MODE_VIBRATE to "Vibrate",
        AudioManager.RINGER_MODE_SILENT to "Silent",
    )

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "New sound profile" else "Edit ${initial.name}") },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Profile name") },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
                Text("Ringer mode", style = MaterialTheme.typography.labelLarge)
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    modes.forEachIndexed { index, (mode, label) ->
                        SegmentedButton(
                            selected = ringerMode == mode,
                            onClick = { ringerMode = mode },
                            shape = SegmentedButtonDefaults.itemShape(index, modes.size),
                        ) { Text(label) }
                    }
                }
                PercentSlider("Media", media) { media = it }
                PercentSlider("Ring", ring) { ring = it }
                PercentSlider("Notifications", notif) { notif = it }
                PercentSlider("Alarm", alarm) { alarm = it }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    onSave(
                        name.ifBlank { "Custom" },
                        iconKey,
                        media.roundToInt(),
                        ring.roundToInt(),
                        notif.roundToInt(),
                        alarm.roundToInt(),
                        ringerMode,
                    )
                },
                shape = RoundedCornerShape(14.dp),
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
    )
}

@Composable
private fun PercentSlider(label: String, value: Float, onChange: (Float) -> Unit) {
    Column {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(label, style = MaterialTheme.typography.bodySmall)
            Text("${value.roundToInt()}%", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
        }
        Slider(value = value, onValueChange = onChange, valueRange = 0f..100f)
    }
}

private fun iconForKey(key: String): ImageVector = when (key) {
    SoundModeIconKeys.CLASS -> Icons.Rounded.School
    SoundModeIconKeys.HOME -> Icons.Rounded.Home
    SoundModeIconKeys.SLEEP -> Icons.Rounded.Bedtime
    SoundModeIconKeys.WORK -> Icons.Rounded.Work
    else -> Icons.Rounded.Tune
}
