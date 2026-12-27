package com.example.ui.quicktiles

import android.app.StatusBarManager
import android.content.ComponentName
import android.graphics.drawable.Icon
import android.os.Build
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PauseCircle
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ViewSidebar
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.services.LockScreenTileService
import com.example.services.PauseAllTileService
import com.example.services.ScreenshotTileService
import com.example.services.SidePanelTileService
import com.example.services.SoundModeTileService
import com.example.services.TorchTileService
import com.example.ui.main.MainUiState
import com.example.ui.theme.LocalStatusColors

private data class QuickTileDescriptor(
    val id: String,
    val label: String,
    val description: String,
    val icon: ImageVector,
    val iconRes: Int,
    val serviceClass: Class<*>,
    val statusText: String,
    val isReady: Boolean,
    val needsAccessibility: Boolean = false,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QuickTilesScreen(
    state: MainUiState,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val statusColors = LocalStatusColors.current
    val accConnected = state.accessibilityConnected
    val supportsAddPrompt = Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU

    val tiles = remember(accConnected, state.isPaused) {
        listOf(
            QuickTileDescriptor(
                id = "pause_all",
                label = "Pause all",
                description = "Emergency switch that removes every overlay and stops active hooks immediately.",
                icon = Icons.Rounded.PauseCircle,
                iconRes = R.drawable.ic_pause_tile,
                serviceClass = PauseAllTileService::class.java,
                statusText = if (state.isPaused) "Paused" else "Ready",
                isReady = true,
            ),
            QuickTileDescriptor(
                id = "torch",
                label = "Torch",
                description = "One-tap rear flashlight toggle synced live with CameraManager.",
                icon = Icons.Rounded.FlashlightOn,
                iconRes = R.drawable.ic_tile_torch,
                serviceClass = TorchTileService::class.java,
                statusText = "Ready",
                isReady = true,
            ),
            QuickTileDescriptor(
                id = "screenshot",
                label = "Screenshot",
                description = "Dismisses the shade and saves a PNG directly to Pictures/MyGoodLock.",
                icon = Icons.Rounded.Screenshot,
                iconRes = R.drawable.ic_tile_screenshot,
                serviceClass = ScreenshotTileService::class.java,
                statusText = if (accConnected) "Ready" else "Needs Accessibility",
                isReady = accConnected,
                needsAccessibility = true,
            ),
            QuickTileDescriptor(
                id = "lock_screen",
                label = "Lock screen",
                description = "Locks the phone while keeping fingerprint unlock working (no Device Admin).",
                icon = Icons.Rounded.Lock,
                iconRes = R.drawable.ic_tile_lock,
                serviceClass = LockScreenTileService::class.java,
                statusText = if (accConnected) "Ready" else "Needs Accessibility",
                isReady = accConnected,
                needsAccessibility = true,
            ),
            QuickTileDescriptor(
                id = "side_panel",
                label = "Side panel",
                description = "Collapses the shade and opens your translucent slide-out launcher drawer.",
                icon = Icons.Rounded.ViewSidebar,
                iconRes = R.drawable.ic_tile_side_panel,
                serviceClass = SidePanelTileService::class.java,
                statusText = when {
                    state.isPaused -> "Paused"
                    accConnected -> "Ready"
                    else -> "Needs Accessibility"
                },
                isReady = accConnected && !state.isPaused,
                needsAccessibility = true,
            ),
            QuickTileDescriptor(
                id = "sound_mode",
                label = "Sound mode",
                description = "Cycles Class → Home → Sleep → custom profiles → Default (restores prior levels).",
                icon = Icons.Rounded.Tune,
                iconRes = R.drawable.ic_tile_sound_mode,
                serviceClass = SoundModeTileService::class.java,
                statusText = if (state.isPaused) "Paused" else "Ready",
                isReady = !state.isPaused,
            ),
        )
    }

    val requestAddTile: (QuickTileDescriptor) -> Unit = { tile ->
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val sbm = context.getSystemService(StatusBarManager::class.java)
            if (sbm == null) {
                onFeedback("Pull down Quick Settings, tap Edit, and drag '${tile.label}' into your panel.")
            } else {
                sbm.requestAddTileService(
                    ComponentName(context, tile.serviceClass),
                    tile.label,
                    Icon.createWithResource(context, tile.iconRes),
                    context.mainExecutor,
                ) { result ->
                    when (result) {
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ADDED ->
                            onFeedback("'${tile.label}' added to Quick Settings.")
                        StatusBarManager.TILE_ADD_REQUEST_RESULT_TILE_ALREADY_ADDED ->
                            onFeedback("'${tile.label}' is already in your Quick Settings panel.")
                        else -> Unit
                    }
                }
            }
        } else {
            onFeedback("Pull down Quick Settings, tap Edit, and drag '${tile.label}' into your panel.")
        }
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Quick Settings tiles") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("quick_tiles_back_button")) {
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
                    .testTag("quick_tiles_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "intro") {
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
                                text = if (supportsAddPrompt) {
                                    "Tap Add to pin any tile directly into One UI's Quick Settings shade, or drag them manually via the shade's Edit button."
                                } else {
                                    "On Android 11–12, pull down Quick Settings, tap Edit, and drag any My Good Lock tile into your active panel."
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }

                items(tiles, key = { it.id }) { tile ->
                    QuickTileCard(
                        tile = tile,
                        onAddClick = { requestAddTile(tile) },
                        onFixPermission = onOpenPermissions,
                    )
                }
            }
        }
    }
}

@Composable
private fun QuickTileCard(
    tile: QuickTileDescriptor,
    onAddClick: () -> Unit,
    onFixPermission: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val badgeColor: Color = if (tile.isReady) statusColors.on else statusColors.warning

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
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier.size(44.dp),
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = tile.icon,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                Column(modifier = Modifier.weight(1f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Text(
                            text = tile.label,
                            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        )
                        Surface(
                            color = badgeColor.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(50),
                        ) {
                            Text(
                                text = tile.statusText,
                                style = MaterialTheme.typography.labelSmall,
                                color = badgeColor,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                    Text(
                        text = tile.description,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Button(
                    onClick = onAddClick,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("add_tile_${tile.id}"),
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("Add to Quick Settings")
                }
                if (tile.needsAccessibility && !tile.isReady && tile.statusText == "Needs Accessibility") {
                    FilledTonalButton(
                        onClick = onFixPermission,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.testTag("fix_tile_${tile.id}"),
                    ) { Text("Fix") }
                }
            }
        }
    }
}
