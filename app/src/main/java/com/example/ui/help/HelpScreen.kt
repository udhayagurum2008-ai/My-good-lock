package com.example.ui.help

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AccountBalance
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.theme.LocalStatusColors

@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
fun HelpScreen(
    onOpenAppDetails: () -> Unit,
    onOpenSecuritySettings: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val scrollBehavior = androidx.compose.material3.TopAppBarDefaults.exitUntilCollapsedScrollBehavior(
        androidx.compose.material3.rememberTopAppBarState(),
    )

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        androidx.compose.material3.LargeTopAppBar(
            title = {
                Column {
                    Text(text = "Help & Troubleshooting", maxLines = 1)
                    if (scrollBehavior.state.collapsedFraction < 0.5f) {
                        Text(
                            text = "One UI 9 & Android 17 setup guides — no root, no Shizuku.",
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColors.mutedText,
                            maxLines = 1,
                        )
                    }
                }
            },
            colors = androidx.compose.material3.TopAppBarDefaults.topAppBarColors(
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
                    .testTag("help_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "restricted_settings") {
                    HelpGuideCard(
                        title = "Greyed-out Accessibility or Notification toggle",
                        subtitle = "Allow restricted settings",
                        icon = Icons.Rounded.LockOpen,
                        accent = statusColors.warning,
                        initiallyExpanded = true,
                        steps = listOf(
                            "Open Settings > Apps > My Good Lock.",
                            "Tap the 3-dot menu (⋮) in the top-right corner.",
                            "Tap \"Allow restricted settings\" and confirm with your PIN or fingerprint.",
                            "Go back to Permission Center and enable Accessibility or Notification access.",
                        ),
                        actionLabel = "Open App Info",
                        onAction = onOpenAppDetails,
                        testTag = "help_card_restricted",
                    )
                }

                item(key = "android17_apm") {
                    HelpGuideCard(
                        title = "Android 17 Advanced Protection Mode",
                        subtitle = "Blocks non-assistive Accessibility Services",
                        icon = Icons.Rounded.Shield,
                        accent = statusColors.secondaryAccent,
                        initiallyExpanded = false,
                        steps = listOf(
                            "If you turned on Android 17's Advanced Protection Mode, the OS blocks non-assistive Accessibility Services automatically.",
                            "This affects Edge Gestures, Side Panel, and Screenshot Tool (all use the shared Accessibility helper).",
                            "You can either disable Advanced Protection in Security settings or keep using modules that do not rely on Accessibility.",
                        ),
                        actionLabel = "Open Security settings",
                        onAction = onOpenSecuritySettings,
                        testTag = "help_card_apm",
                    )
                }

                item(key = "never_sleeping") {
                    HelpGuideCard(
                        title = "Keep helpers alive on One UI 9",
                        subtitle = "Add to \"Never sleeping apps\"",
                        icon = Icons.Rounded.BatteryChargingFull,
                        accent = statusColors.on,
                        initiallyExpanded = false,
                        steps = listOf(
                            "Open Settings > Battery > Background usage limits.",
                            "Tap \"Never sleeping apps\" and tap the + button.",
                            "Select My Good Lock and tap Add.",
                            "Optionally open App Info > Battery and select Unrestricted.",
                        ),
                        actionLabel = "Open App Info",
                        onAction = onOpenAppDetails,
                        testTag = "help_card_battery",
                    )
                }

                item(key = "banking_upi") {
                    HelpGuideCard(
                        title = "Banking & UPI app notice",
                        subtitle = "Fast workaround with the Pause all tile",
                        icon = Icons.Rounded.AccountBalance,
                        accent = statusColors.danger,
                        initiallyExpanded = false,
                        steps = listOf(
                            "Some banking, UPI, and payment apps detect active Accessibility Services and ask you to pause or disable them before opening.",
                            "My Good Lock never reads screen text, OTPs, passwords, or PINs (canRetrieveWindowContent=false).",
                            "Fast workaround: pull down Quick Settings and tap the \"Pause all\" tile. If a bank still requires the service toggle off, disable My Good Lock Core in Accessibility settings.",
                            "In Notification History, exclude your banking, UPI, and authenticator apps when prompted on first enable.",
                        ),
                        actionLabel = null,
                        onAction = null,
                        testTag = "help_card_banking",
                    )
                }

            item(key = "pause_all_tile") {
                HelpGuideCard(
                    title = "Add the \"Pause all\" Quick Tile",
                    subtitle = "Master safety switch in your shade",
                    icon = Icons.Rounded.PauseCircle,
                    accent = MaterialTheme.colorScheme.primary,
                    initiallyExpanded = false,
                    steps = listOf(
                        "Swipe down twice from the top of your screen to open Quick Settings.",
                        "Tap the Edit (pencil) button and choose Full.",
                        "Drag the \"Pause all\" tile into your active tiles.",
                        "Tap anytime to instantly remove every overlay and stop active hooks.",
                    ),
                    actionLabel = null,
                    onAction = null,
                    testTag = "help_card_tile",
                )
            }
        }
    }
    }
}

@Composable
private fun HelpGuideCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    accent: Color,
    initiallyExpanded: Boolean,
    steps: List<String>,
    actionLabel: String?,
    onAction: (() -> Unit)?,
    testTag: String,
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    val statusColors = LocalStatusColors.current

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .testTag(testTag),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, statusColors.cardBorder),
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    modifier = Modifier.size(40.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = accent.copy(alpha = 0.14f),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }
                Spacer(modifier = Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Icon(
                    imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) "Collapse" else "Expand",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }

            AnimatedVisibility(visible = expanded) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    steps.forEachIndexed { index, step ->
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            verticalAlignment = Alignment.Top,
                        ) {
                            Text(
                                text = "${index + 1}.",
                                style = MaterialTheme.typography.labelLarge,
                                color = accent,
                            )
                            Text(
                                text = step,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    if (actionLabel != null && onAction != null) {
                        Spacer(modifier = Modifier.height(4.dp))
                        FilledTonalButton(
                            onClick = onAction,
                            shape = RoundedCornerShape(14.dp),
                        ) {
                            Text(actionLabel)
                        }
                    }
                }
            }
        }
    }
}
