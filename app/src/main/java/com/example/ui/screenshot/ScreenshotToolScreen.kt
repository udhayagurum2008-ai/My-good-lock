package com.example.ui.screenshot

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Screenshot
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Timer
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.model.SavedScreenshot
import com.example.ui.theme.LocalStatusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenshotToolScreen(
    state: ScreenshotUiState,
    viewModel: ScreenshotViewModel,
    onBack: () -> Unit,
    onOpenPermissions: () -> Unit,
    pendingAction: Pair<String, String>? = null,
    onConsumePendingAction: () -> Unit = {},
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val context = LocalContext.current
    val snackbarHostState = remember { SnackbarHostState() }

    val deleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            viewModel.onDeleteConfirmed()
        }
    }

    LaunchedEffect(Unit) {
        viewModel.events.collect { msg ->
            snackbarHostState.showSnackbar(msg)
        }
    }

    LaunchedEffect(pendingAction) {
        val action = pendingAction ?: return@LaunchedEffect
        val parsedUri = runCatching { android.net.Uri.parse(action.second) }.getOrNull()
        onConsumePendingAction()
        if (parsedUri != null) {
            when (action.first) {
                com.example.MainActivity.EXTRA_OPEN_SCREENSHOT_CROP_URI -> {
                    viewModel.startCropByUri(parsedUri)
                }
                com.example.MainActivity.EXTRA_OPEN_SCREENSHOT_DELETE_URI -> {
                    val sender = viewModel.buildDeleteIntentSender(parsedUri)
                    if (sender != null) {
                        deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                    } else {
                        viewModel.deleteDirectlyFallback(parsedUri)
                    }
                }
            }
        }
    }

    // If cropping a screenshot, render the interactive crop screen full-bleed
    val targetBitmap = state.cropBitmap
    if (state.cropTarget != null && targetBitmap != null) {
        ScreenshotCropScreen(
            bitmap = targetBitmap,
            fileName = state.cropTarget.displayName,
            isSaving = state.isSavingCrop,
            onCancel = viewModel::cancelCrop,
            onSaveCrop = viewModel::saveCroppedRegion,
        )
        return
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        snackbarHost = { SnackbarHost(snackbarHostState) },
        topBar = {
            TopAppBar(
                title = { Text("Screenshot tool") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("screenshot_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    IconButton(onClick = viewModel::refreshGallery) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "Refresh screenshots")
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
            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 720.dp),
                contentPadding = PaddingValues(16.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(span = { GridItemSpan(2) }, key = "master") {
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
                                Text("Enable screenshot tool", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Saves PNGs to Pictures/MyGoodLock with no storage permission.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                            Switch(
                                checked = state.isEnabled,
                                onCheckedChange = viewModel::setEnabled,
                                modifier = Modifier.testTag("screenshot_master_switch"),
                            )
                        }
                    }
                }

                if (!state.accessibilityReady) {
                    item(span = { GridItemSpan(2) }, key = "warning") {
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
                                        "Turn on My Good Lock Core to use takeScreenshot.",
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

                item(span = { GridItemSpan(2) }, key = "capture_actions") {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Button(
                            onClick = { viewModel.captureNow(delaySeconds = 0) },
                            enabled = state.accessibilityReady && !state.isPaused && state.countdownSeconds == null,
                            modifier = Modifier
                                .weight(1f)
                                .testTag("capture_now_button"),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Screenshot, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Capture now")
                        }
                        FilledTonalButton(
                            onClick = { viewModel.captureNow(delaySeconds = 3) },
                            enabled = state.accessibilityReady && !state.isPaused && state.countdownSeconds == null,
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                        ) {
                            Icon(Icons.Rounded.Timer, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text(
                                state.countdownSeconds?.let { "In ${it}s…" } ?: "In 3 seconds",
                            )
                        }
                    }
                }

                item(span = { GridItemSpan(2) }, key = "gallery_header") {
                    Text(
                        text = "Pictures/MyGoodLock (${state.screenshots.size})",
                        style = MaterialTheme.typography.titleSmall,
                        modifier = Modifier.padding(top = 6.dp),
                    )
                }

                if (state.screenshots.isEmpty() && !state.isLoading) {
                    item(span = { GridItemSpan(2) }, key = "empty") {
                        Surface(
                            color = MaterialTheme.colorScheme.surfaceContainer,
                            shape = MaterialTheme.shapes.medium,
                            border = BorderStroke(1.dp, statusColors.subtleBorder),
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 36.dp, horizontal = 24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Image,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(40.dp),
                                )
                                Text("No screenshots yet", style = MaterialTheme.typography.titleMedium)
                                Text(
                                    text = "Use Capture now, an edge gesture, or the Side Panel screenshot tool.",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                            }
                        }
                    }
                } else {
                    items(state.screenshots, key = { it.id }) { shot ->
                        ScreenshotGridTile(
                            shot = shot,
                            viewModel = viewModel,
                            onClick = { viewModel.openPreview(shot) },
                        )
                    }
                }
            }
        }
    }

    // Preview dialog with Share, Crop, and Delete
    state.selectedPreview?.let { shot ->
        var fullBitmap by remember(shot.id) { mutableStateOf<Bitmap?>(null) }
        LaunchedEffect(shot.id) {
            fullBitmap = viewModel.loadThumbnail(shot.uri)
        }

        AlertDialog(
            onDismissRequest = viewModel::dismissPreview,
            title = {
                Text(
                    text = shot.displayName,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(280.dp)
                            .clip(RoundedCornerShape(12.dp))
                            .background(MaterialTheme.colorScheme.background),
                        contentAlignment = Alignment.Center,
                    ) {
                        val bmp = fullBitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = shot.displayName,
                                contentScale = ContentScale.Fit,
                                modifier = Modifier.fillMaxSize(),
                            )
                        } else {
                            Icon(Icons.Rounded.Image, contentDescription = null)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                    ) {
                        FilledTonalButton(
                            onClick = {
                                val share = Intent.createChooser(
                                    viewModel.buildShareIntent(shot.uri, shot.displayName),
                                    "Share screenshot",
                                )
                                runCatching { context.startActivity(share) }
                            },
                        ) {
                            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Share")
                        }
                        FilledTonalButton(onClick = { viewModel.startCrop(shot) }) {
                            Icon(Icons.Rounded.Crop, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(modifier = Modifier.width(4.dp))
                            Text("Crop")
                        }
                        Button(
                            onClick = {
                                val sender = viewModel.buildDeleteIntentSender(shot.uri)
                                if (sender != null) {
                                    deleteLauncher.launch(IntentSenderRequest.Builder(sender).build())
                                } else {
                                    viewModel.deleteDirectlyFallback(shot.uri)
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = statusColors.danger,
                                contentColor = MaterialTheme.colorScheme.background,
                            ),
                        ) {
                            Icon(Icons.Rounded.DeleteOutline, contentDescription = "Delete", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = viewModel::dismissPreview) { Text("Close") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        )
    }
}

@Composable
private fun ScreenshotGridTile(
    shot: SavedScreenshot,
    viewModel: ScreenshotViewModel,
    onClick: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    var thumb by remember(shot.id) { mutableStateOf<Bitmap?>(null) }

    LaunchedEffect(shot.id) {
        thumb = viewModel.loadThumbnail(shot.uri)
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .aspectRatio(0.72f)
            .clip(MaterialTheme.shapes.medium)
            .clickable(onClick = onClick),
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = MaterialTheme.shapes.medium,
        border = BorderStroke(1.dp, statusColors.subtleBorder),
    ) {
        Box(modifier = Modifier.fillMaxSize()) {
            val bmp = thumb
            if (bmp != null) {
                Image(
                    bitmap = bmp.asImageBitmap(),
                    contentDescription = shot.displayName,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            } else {
                Icon(
                    imageVector = Icons.Rounded.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.align(Alignment.Center),
                )
            }
            Surface(
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.78f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .fillMaxWidth(),
            ) {
                Text(
                    text = shot.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 5.dp),
                )
            }
        }
    }
}
