package com.example.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.SearchOff
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.ModuleStatus
import com.example.data.model.ModuleUiItem
import com.example.ui.main.PendingPermissionPrompt
import com.example.ui.theme.LocalReduceMotion
import com.example.ui.theme.LocalStatusColors

@Composable
fun StatusPill(
    label: String,
    textColor: Color,
    containerColor: Color,
    modifier: Modifier = Modifier,
) {
    Surface(
        modifier = modifier,
        color = containerColor,
        shape = CircleShape, // 50% pill radius
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(5.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(5.dp)
                    .clip(CircleShape)
                    .background(textColor),
            )
            Text(
                text = label,
                style = MaterialTheme.typography.labelMedium,
                color = textColor,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
            )
        }
    }
}

@Composable
fun StatusBadge(
    status: ModuleStatus,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val (bgColor, fgColor) = when (status) {
        ModuleStatus.ON -> statusColors.onContainer to statusColors.on
        ModuleStatus.OFF -> statusColors.offContainer to statusColors.off
        ModuleStatus.NEEDS_PERMISSION -> statusColors.warningContainer to statusColors.warning
        ModuleStatus.NOT_SUPPORTED -> statusColors.dangerContainer to statusColors.danger
        ModuleStatus.PAUSED -> statusColors.dangerContainer to statusColors.danger
    }
    StatusPill(
        label = status.label,
        textColor = fgColor,
        containerColor = bgColor,
        modifier = modifier,
    )
}

@Composable
fun SafetyBanner(
    isPaused: Boolean,
    activeCount: Int,
    onTogglePause: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val reduceMotion = LocalReduceMotion.current
    val spec = if (reduceMotion) snap() else spring<Color>()

    val bgColor by animateColorAsState(
        targetValue = if (isPaused) statusColors.dangerContainer else MaterialTheme.colorScheme.surfaceContainer,
        animationSpec = spec,
        label = "safety_banner_bg",
    )
    val borderColor by animateColorAsState(
        targetValue = if (isPaused) statusColors.danger.copy(alpha = 0.55f) else statusColors.cardBorder,
        animationSpec = spec,
        label = "safety_banner_border",
    )
    val accent = if (isPaused) statusColors.danger else MaterialTheme.colorScheme.primary

    Surface(
        modifier = modifier.fillMaxWidth(),
        color = bgColor,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, borderColor),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(14.dp),
                color = accent.copy(alpha = 0.14f),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (isPaused) Icons.Rounded.PauseCircle else Icons.Rounded.Shield,
                        contentDescription = null,
                        tint = accent,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = if (isPaused) "All helpers paused" else "$activeCount module(s) active",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = if (isPaused) {
                        "Every overlay and hook is stopped."
                    } else {
                        "Tap Pause all to halt everything instantly."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            Spacer(modifier = Modifier.width(10.dp))
            Button(
                onClick = onTogglePause,
                modifier = Modifier.testTag("safety_banner_pause_button"),
                colors = ButtonDefaults.buttonColors(
                    containerColor = if (isPaused) MaterialTheme.colorScheme.primary else statusColors.danger,
                    contentColor = MaterialTheme.colorScheme.background,
                ),
                shape = RoundedCornerShape(14.dp),
            ) {
                Icon(
                    imageVector = if (isPaused) Icons.Rounded.PlayArrow else Icons.Rounded.PauseCircle,
                    contentDescription = null,
                    modifier = Modifier.size(18.dp),
                )
                Spacer(modifier = Modifier.width(4.dp))
                Text(
                    text = if (isPaused) "Resume" else "Pause all",
                    style = MaterialTheme.typography.labelLarge,
                    maxLines = 1,
                )
            }
        }
    }
}

/**
 * Edition 2.0 Dark Utility Studio Module Card:
 * - Left: 44dp rounded squircle icon badge (14% tint when ON, neutral charcoal when OFF)
 * - Center: Module name, 1-line description (ellipsis), compact status pill
 * - Right: Material 3 Switch with crisp thumb contrast
 */
@Composable
fun ModuleCard(
    item: ModuleUiItem,
    onToggle: (Boolean) -> Unit,
    onCardClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val def = item.definition
    val isActive = item.status == ModuleStatus.ON

    val badgeBg = when (item.status) {
        ModuleStatus.ON -> MaterialTheme.colorScheme.primaryContainer
        ModuleStatus.NEEDS_PERMISSION -> statusColors.warningContainer
        ModuleStatus.NOT_SUPPORTED, ModuleStatus.PAUSED -> statusColors.dangerContainer
        ModuleStatus.OFF -> MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val iconTint = when (item.status) {
        ModuleStatus.ON -> MaterialTheme.colorScheme.primary
        ModuleStatus.NEEDS_PERMISSION -> statusColors.warning
        ModuleStatus.NOT_SUPPORTED, ModuleStatus.PAUSED -> statusColors.danger
        ModuleStatus.OFF -> MaterialTheme.colorScheme.onSurfaceVariant
    }

    Surface(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .clickable(onClick = onCardClick)
            .testTag("module_card_${def.id}"),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (isActive) {
                MaterialTheme.colorScheme.primary.copy(alpha = 0.35f)
            } else {
                statusColors.cardBorder
            },
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp, vertical = 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Surface(
                modifier = Modifier.size(44.dp),
                shape = RoundedCornerShape(14.dp),
                color = badgeBg,
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = def.icon,
                        contentDescription = null,
                        tint = iconTint,
                        modifier = Modifier.size(22.dp),
                    )
                }
            }
            Spacer(modifier = Modifier.width(12.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = def.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = def.description,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    StatusBadge(status = item.status)
                    if (!item.lastError.isNullOrBlank() && !item.isEnabled) {
                        StatusPill(
                            label = "Isolated fault",
                            textColor = statusColors.danger,
                            containerColor = statusColors.dangerContainer,
                        )
                    } else if (!def.isImplemented) {
                        StatusPill(
                            label = "Phase ${def.phase}",
                            textColor = statusColors.secondaryAccent,
                            containerColor = statusColors.secondaryAccentContainer,
                        )
                    }
                }
            }
            Spacer(modifier = Modifier.width(8.dp))
            Switch(
                checked = item.isEnabled,
                onCheckedChange = onToggle,
                enabled = item.unsupportedReason == null,
                modifier = Modifier
                    .testTag("module_switch_${def.id}")
                    .semantics {
                        contentDescription = "Toggle ${def.name}"
                    },
                colors = SwitchDefaults.colors(
                    checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                    checkedTrackColor = MaterialTheme.colorScheme.primary,
                    uncheckedThumbColor = MaterialTheme.colorScheme.onSurfaceVariant,
                    uncheckedTrackColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    uncheckedBorderColor = statusColors.cardBorder,
                ),
            )
        }
    }
}

@Composable
fun PermissionRationaleDialog(
    prompt: PendingPermissionPrompt,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
            )
        },
        title = {
            Text(
                text = prompt.title,
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    text = prompt.explanation,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Surface(
                    color = statusColors.onContainer,
                    shape = RoundedCornerShape(12.dp),
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        Text(
                            text = "What it never touches",
                            style = MaterialTheme.typography.labelLarge,
                            color = statusColors.on,
                        )
                        Text(
                            text = prompt.neverTouchesNote,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                }
                Text(
                    text = "If a switch is greyed out, check Help for 'Allow restricted settings'.",
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColors.warning,
                )
            }
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("permission_rationale_confirm"),
                shape = RoundedCornerShape(14.dp),
            ) {
                Text(if (prompt.requestRuntimePostNotifications) "Continue" else "Open settings")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onDismiss,
                modifier = Modifier.testTag("permission_rationale_dismiss"),
            ) {
                Text("Not now")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
    )
}

@Composable
fun RestoreAllConfirmDialog(
    savedSettingsCount: Int,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = {
            Icon(
                imageVector = Icons.Rounded.WarningAmber,
                contentDescription = null,
                tint = statusColors.warning,
            )
        },
        title = {
            Text(
                text = "Restore all defaults?",
                style = MaterialTheme.typography.titleLarge,
            )
        },
        text = {
            Text(
                text = if (savedSettingsCount > 0) {
                    "This turns off every module, clears active overlays, and restores $savedSettingsCount saved system setting(s) back to their original values."
                } else {
                    "This turns off every module, resets accent preference, and clears any active safety notification. No system settings have been changed yet."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        },
        confirmButton = {
            Button(
                onClick = onConfirm,
                modifier = Modifier.testTag("restore_all_confirm"),
                shape = RoundedCornerShape(14.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = statusColors.warning,
                    contentColor = Color.Black,
                ),
            ) {
                Text("Restore all")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModuleDetailsSheet(
    item: ModuleUiItem,
    onDismiss: () -> Unit,
    onOpenPermissions: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val def = item.definition

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 24.dp)
                .padding(bottom = 32.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    modifier = Modifier.size(48.dp),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer,
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = def.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(24.dp),
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = def.name,
                        style = MaterialTheme.typography.headlineSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = "${def.category.label} • Phase ${def.phase}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                StatusBadge(status = item.status)
            }

            Text(
                text = def.description,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )

            if (!item.lastError.isNullOrBlank()) {
                Surface(
                    color = statusColors.dangerContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = statusColors.danger)
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                text = "Fault isolated (only this module was paused)",
                                style = MaterialTheme.typography.labelLarge,
                                color = statusColors.danger,
                            )
                            Text(
                                text = item.lastError,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        }
                    }
                }
            } else if (item.unsupportedReason != null) {
                Surface(
                    color = statusColors.dangerContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = null, tint = statusColors.danger)
                        Text(
                            text = item.unsupportedReason,
                            style = MaterialTheme.typography.bodyMedium,
                            color = statusColors.danger,
                        )
                    }
                }
            } else if (!def.isImplemented) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(14.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "Planned for Phase ${def.phase}",
                            style = MaterialTheme.typography.labelLarge,
                            color = statusColors.secondaryAccent,
                        )
                        Text(
                            text = "Stays strictly Off until built. Zero fake toggles or placeholder metrics.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            if (def.requiredPermissions.isNotEmpty()) {
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        text = "PERMISSIONS NEEDED",
                        style = MaterialTheme.typography.titleSmall,
                        color = statusColors.mutedText,
                    )
                    def.requiredPermissions.forEach { perm ->
                        val isMissing = item.missingPermissions.contains(perm)
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                imageVector = if (isMissing) Icons.Rounded.WarningAmber else Icons.Rounded.CheckCircle,
                                contentDescription = null,
                                tint = if (isMissing) statusColors.warning else statusColors.on,
                                modifier = Modifier.size(18.dp),
                            )
                            Text(
                                text = "${perm.title} — ${if (isMissing) "Missing" else "Granted"}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }

            if (def.searchableSettings.isNotEmpty()) {
                Text(
                    text = "Planned options: ${def.searchableSettings.joinToString(" • ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = statusColors.mutedText,
                )
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (item.missingPermissions.isNotEmpty()) {
                    Button(
                        onClick = {
                            onDismiss()
                            onOpenPermissions()
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp),
                    ) {
                        Text("Permission Center")
                    }
                }
                OutlinedButton(
                    onClick = onDismiss,
                    modifier = if (item.missingPermissions.isEmpty()) Modifier.fillMaxWidth() else Modifier.weight(0.6f),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text("Close")
                }
            }
        }
    }
}

@Composable
fun EmptySearchState(
    query: String,
    onClearSearch: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 40.dp, horizontal = 24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Icon(
            imageVector = Icons.Rounded.SearchOff,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(44.dp),
        )
        Text(
            text = "No matches for \"$query\"",
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
        )
        Text(
            text = "Try gestures, side panel, screenshot, edge glow, sound modes, QR share, or backup.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        TextButton(onClick = onClearSearch) {
            Text("Clear search")
        }
    }
}
