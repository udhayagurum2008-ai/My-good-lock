package com.example.ui.permissions

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.PermissionStatusItem
import com.example.ui.components.StatusPill
import com.example.ui.main.MainUiState
import com.example.ui.theme.LocalStatusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun PermissionCenterScreen(
    state: MainUiState,
    onRefresh: () -> Unit,
    onPermissionAction: (PermissionStatusItem) -> Unit,
    onOpenHelp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        LargeTopAppBar(
            title = {
                Column {
                    Text(text = "Permission Center", maxLines = 1)
                    if (scrollBehavior.state.collapsedFraction < 0.5f) {
                        Text(
                            text = "Requested just-in-time — only when a module needs it.",
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColors.mutedText,
                            maxLines = 1,
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = onRefresh,
                    modifier = Modifier.testTag("refresh_permissions_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Refresh,
                        contentDescription = "Refresh permission statuses",
                        tint = MaterialTheme.colorScheme.primary,
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.background,
                scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                titleContentColor = MaterialTheme.colorScheme.onBackground,
            ),
            scrollBehavior = scrollBehavior,
        )

        Box(
            modifier = Modifier
                .fillMaxSize()
                .weight(1f),
            contentAlignment = Alignment.TopCenter,
        ) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp)
                    .testTag("permission_center_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {

            item(key = "summary") {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, statusColors.cardBorder),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        Text(
                            text = "${state.grantedPermissionCount} of ${state.totalPermissionCount} granted or ready",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                        Text(
                            text = "Statuses refresh automatically when you return from Settings.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            item(key = "restricted_note") {
                Surface(
                    color = statusColors.warningContainer,
                    shape = RoundedCornerShape(20.dp),
                    border = BorderStroke(1.dp, statusColors.warning.copy(alpha = 0.35f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier.padding(14.dp),
                        verticalAlignment = Alignment.Top,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.Info,
                            contentDescription = null,
                            tint = statusColors.warning,
                            modifier = Modifier.size(20.dp),
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "Switch greyed out?",
                                style = MaterialTheme.typography.titleMedium,
                                color = statusColors.warning,
                            )
                            Text(
                                text = "Settings > Apps > My Good Lock > 3-dot menu > Allow restricted settings.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                            TextButton(
                                onClick = onOpenHelp,
                                contentPadding = PaddingValues(horizontal = 0.dp, vertical = 2.dp),
                            ) {
                                Text("Open Help guide", color = statusColors.warning)
                            }
                        }
                    }
                }
            }

            items(state.permissions, key = { it.id.name }) { item ->
                PermissionStatusCard(
                    item = item,
                    onActionClick = { onPermissionAction(item) },
                )
            }
        }
    }
    }
}

@Composable
private fun PermissionStatusCard(
    item: PermissionStatusItem,
    onActionClick: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val (fgColor, bgColor) = when {
        item.isGranted -> statusColors.on to statusColors.onContainer
        !item.isSystemConfigurable -> statusColors.secondaryAccent to statusColors.secondaryAccentContainer
        item.isOptional -> statusColors.off to statusColors.offContainer
        else -> statusColors.warning to statusColors.warningContainer
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .testTag("permission_card_${item.id.name.lowercase()}"),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(
            width = 1.dp,
            color = if (item.isGranted) statusColors.on.copy(alpha = 0.25f) else statusColors.cardBorder,
        ),
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Icon(
                    imageVector = if (item.isGranted) Icons.Rounded.CheckCircle else Icons.Rounded.WarningAmber,
                    contentDescription = null,
                    tint = fgColor,
                    modifier = Modifier.size(22.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = item.id.title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(modifier = Modifier.height(3.dp))
                    StatusPill(
                        label = item.statusText,
                        textColor = fgColor,
                        containerColor = bgColor,
                    )
                }
                FilledTonalButton(
                    onClick = onActionClick,
                    modifier = Modifier.testTag("permission_fix_${item.id.name.lowercase()}"),
                    shape = RoundedCornerShape(14.dp),
                ) {
                    Text(item.actionLabel)
                }
            }
            Text(
                text = item.id.shortReason,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = "Privacy: ${item.id.neverTouchesNote}",
                style = MaterialTheme.typography.bodySmall,
                color = statusColors.on.copy(alpha = 0.9f),
            )
            Text(
                text = item.usedBySummary,
                style = MaterialTheme.typography.bodySmall,
                color = statusColors.mutedText,
            )
        }
    }
}
