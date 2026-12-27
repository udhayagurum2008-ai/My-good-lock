package com.example.ui.mediacleaner

import android.net.Uri
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.core.CompressionResult
import com.example.core.DuplicateGroup
import com.example.core.MediaCleanerEngine
import com.example.ui.theme.LocalStatusColors
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaCleanerScreen(
    engine: MediaCleanerEngine,
    onBack: () -> Unit,
    onFeedback: (String) -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val statusColors = LocalStatusColors.current
    val scope = rememberCoroutineScope()

    var isScanning by remember { mutableStateOf(false) }
    var progressMessage by remember { mutableStateOf("") }
    var groups by remember { mutableStateOf<List<DuplicateGroup>>(emptyList()) }
    var hasScanned by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    val selectedForDelete = remember { mutableStateMapOf<Uri, Boolean>() }

    var qualityPercent by remember { mutableIntStateOf(75) }
    var maxDimPx by remember { mutableStateOf<Int?>(1920) }
    var isCompressing by remember { mutableStateOf(false) }
    var lastCompression by remember { mutableStateOf<CompressionResult?>(null) }

    val populateResults: (List<DuplicateGroup>) -> Unit = { found ->
        groups = found
        hasScanned = true
        selectedForDelete.clear()
        // Pre-select duplicates while keeping the first original untouched
        found.forEach { group ->
            group.items.drop(1).forEach { item ->
                if (item.canDeleteViaSaf || item.isMediaStoreItem) {
                    selectedForDelete[item.uri] = true
                }
            }
        }
    }

    var pendingMediaStoreDeleteUris by remember { mutableStateOf<Set<Uri>>(emptySet()) }

    val mediaStoreDeleteLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartIntentSenderForResult(),
    ) { result ->
        val targets = pendingMediaStoreDeleteUris
        pendingMediaStoreDeleteUris = emptySet()
        if (result.resultCode == android.app.Activity.RESULT_OK && targets.isNotEmpty()) {
            groups = groups.mapNotNull { g ->
                val kept = g.items.filterNot { it.uri in targets }
                if (kept.size > 1) g.copy(items = kept) else null
            }
            targets.forEach { selectedForDelete.remove(it) }
            onFeedback("Deleted ${targets.size} duplicate file(s) via system confirmation.")
        } else if (targets.isNotEmpty()) {
            onFeedback("Deletion cancelled.")
        }
    }

    val runMediaStoreScan: () -> Unit = {
        scope.launch {
            isScanning = true
            progressMessage = "Starting MediaStore scan…"
            val found = engine.scanMediaStore { msg -> progressMessage = msg }
            populateResults(found)
            isScanning = false
        }
    }

    val mediaStorePermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        if (grants.values.any { it }) {
            runMediaStoreScan()
        } else {
            onFeedback("Permission denied. You can still scan a folder with zero permissions.")
        }
    }

    val folderPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocumentTree(),
    ) { treeUri ->
        if (treeUri != null) {
            scope.launch {
                isScanning = true
                progressMessage = "Scanning folder…"
                val found = engine.scanSafTree(treeUri) { msg -> progressMessage = msg }
                populateResults(found)
                isScanning = false
            }
        }
    }

    val photoPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickMultipleVisualMedia(maxItems = 50),
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                isScanning = true
                progressMessage = "Checking selected media…"
                val found = engine.scanPickerUris(uris) { msg -> progressMessage = msg }
                populateResults(found)
                isScanning = false
            }
        }
    }

    val compressPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
    ) { uri ->
        if (uri != null) {
            scope.launch {
                isCompressing = true
                val result = engine.compressImageToPictures(
                    sourceUri = uri,
                    qualityPercent = qualityPercent,
                    maxDimensionPx = maxDimPx,
                )
                isCompressing = false
                if (result != null) {
                    lastCompression = result
                    onFeedback("Saved ${result.savedDisplayName} to Pictures/MyGoodLock.")
                } else {
                    onFeedback("Could not compress that image.")
                }
            }
        }
    }

    val deletableSelected = groups.flatMap { it.items }.filter {
        selectedForDelete[it.uri] == true && (it.canDeleteViaSaf || it.isMediaStoreItem)
    }
    val reclaimBytes = deletableSelected.sumOf { it.sizeBytes }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Duplicate media cleaner") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("media_cleaner_back_button")) {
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
                    .testTag("media_cleaner_list"),
                contentPadding = PaddingValues(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                // Duplicate finder card
                item(key = "scan_card") {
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
                            Text("Find duplicates (Size + partial SHA-256)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Stage 1 groups exact sizes; Stage 2 hashes the first 64 KB + last 64 KB. Deletions always confirm via Android.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Button(
                                onClick = {
                                    val perms = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.TIRAMISU) {
                                        arrayOf(
                                            android.Manifest.permission.READ_MEDIA_IMAGES,
                                            android.Manifest.permission.READ_MEDIA_VIDEO,
                                        )
                                    } else {
                                        arrayOf(android.Manifest.permission.READ_EXTERNAL_STORAGE)
                                    }
                                    val alreadyGranted = perms.any {
                                        androidx.core.content.ContextCompat.checkSelfPermission(
                                            context,
                                            it,
                                        ) == android.content.pm.PackageManager.PERMISSION_GRANTED
                                    }
                                    if (alreadyGranted) {
                                        runMediaStoreScan()
                                    } else {
                                        mediaStorePermissionLauncher.launch(perms)
                                    }
                                },
                                enabled = !isScanning,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("media_cleaner_scan_gallery_button"),
                            ) {
                                Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(6.dp))
                                Text("Scan gallery (MediaStore)")
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                OutlinedButton(
                                    onClick = { folderPicker.launch(null) },
                                    enabled = !isScanning,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .testTag("media_cleaner_pick_folder_button"),
                                ) {
                                    Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Scan folder")
                                }
                                OutlinedButton(
                                    onClick = {
                                        photoPicker.launch(
                                            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageAndVideo),
                                        )
                                    },
                                    enabled = !isScanning,
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.weight(1f),
                                ) {
                                    Icon(Icons.Rounded.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(6.dp))
                                    Text("Pick media")
                                }
                            }

                            if (isScanning) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp)
                                    Text(progressMessage, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                                }
                            }
                        }
                    }
                }

                // Image compressor card
                item(key = "compress_card") {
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
                            Text("Compress a photo locally", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Saves a smaller JPEG copy in Pictures/MyGoodLock while keeping your original untouched.",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )

                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(60, 75, 85).forEach { q ->
                                    FilterChip(
                                        selected = qualityPercent == q,
                                        onClick = { qualityPercent = q },
                                        label = { Text("$q% quality") },
                                        shape = RoundedCornerShape(50),
                                        colors = FilterChipDefaults.filterChipColors(
                                            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                            selectedLabelColor = MaterialTheme.colorScheme.primary,
                                        ),
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                listOf(1280 to "1280 px", 1920 to "1920 px", null to "Original").forEach { (dim, label) ->
                                    FilterChip(
                                        selected = maxDimPx == dim,
                                        onClick = { maxDimPx = dim },
                                        label = { Text(label) },
                                        shape = RoundedCornerShape(50),
                                    )
                                }
                            }

                            Button(
                                onClick = {
                                    compressPicker.launch(
                                        PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly),
                                    )
                                },
                                enabled = !isCompressing,
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .testTag("media_cleaner_compress_button"),
                            ) {
                                Icon(Icons.Rounded.Compress, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(if (isCompressing) "Compressing…" else "Choose photo to compress")
                            }

                            lastCompression?.let { res ->
                                val orig = Formatter.formatShortFileSize(context, res.originalBytes)
                                val comp = Formatter.formatShortFileSize(context, res.compressedBytes)
                                Text(
                                    text = "Last saved: ${res.savedDisplayName} ($orig → $comp)",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = statusColors.on,
                                )
                            }
                        }
                    }
                }

                // Duplicate results header & delete button
                if (hasScanned) {
                    if (groups.isEmpty()) {
                        item(key = "no_dupes") {
                            Surface(
                                color = statusColors.on.copy(alpha = 0.14f),
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, statusColors.on.copy(alpha = 0.35f)),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Row(
                                    modifier = Modifier.padding(16.dp),
                                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(Icons.Rounded.Info, contentDescription = null, tint = statusColors.on)
                                    Text(
                                        "No exact duplicates found in that selection.",
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurface,
                                    )
                                }
                            }
                        }
                    } else {
                        if (deletableSelected.isNotEmpty()) {
                            item(key = "delete_bar") {
                                Button(
                                    onClick = { showDeleteConfirm = true },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = statusColors.danger,
                                        contentColor = Color.Black,
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .testTag("media_cleaner_delete_button"),
                                ) {
                                    Icon(Icons.Rounded.DeleteOutline, contentDescription = null, modifier = Modifier.size(18.dp))
                                    Spacer(modifier = Modifier.width(8.dp))
                                    Text(
                                        "Delete ${deletableSelected.size} duplicate(s) • save ${Formatter.formatShortFileSize(context, reclaimBytes)}",
                                    )
                                }
                            }
                        }

                        items(groups, key = { it.sha256 }) { group ->
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, statusColors.cardBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier.padding(14.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        text = "${group.items.size} identical files • ${Formatter.formatShortFileSize(context, group.sizeBytes)} each",
                                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                                    )
                                    group.items.forEachIndexed { index, item ->
                                        val isFirstOriginal = index == 0
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            verticalAlignment = Alignment.CenterVertically,
                                        ) {
                                            if (item.canDeleteViaSaf || item.isMediaStoreItem) {
                                                Checkbox(
                                                    checked = selectedForDelete[item.uri] == true,
                                                    onCheckedChange = { checked -> selectedForDelete[item.uri] = checked },
                                                )
                                            }
                                            Text(
                                                text = item.name,
                                                style = MaterialTheme.typography.bodySmall,
                                                maxLines = 1,
                                                overflow = TextOverflow.Ellipsis,
                                                modifier = Modifier.weight(1f),
                                            )
                                            if (isFirstOriginal) {
                                                Surface(
                                                    color = statusColors.on.copy(alpha = 0.16f),
                                                    shape = RoundedCornerShape(50),
                                                ) {
                                                    Text(
                                                        "Keep",
                                                        style = MaterialTheme.typography.labelSmall,
                                                        color = statusColors.on,
                                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                                                    )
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
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("Delete ${deletableSelected.size} duplicate file(s)?") },
            text = {
                Text("This removes the selected copies via Android's system delete confirmation to reclaim ${Formatter.formatShortFileSize(context, reclaimBytes)}. Unchecked originals remain safe.")
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        val mediaTargets = deletableSelected.filter { it.isMediaStoreItem }.map { it.uri }
                        val safTargets = deletableSelected.filter { it.canDeleteViaSaf && !it.isMediaStoreItem }.map { it.uri }
                        if (mediaTargets.isNotEmpty()) {
                            val sender = engine.buildMediaStoreDeleteIntentSender(mediaTargets)
                            if (sender != null) {
                                pendingMediaStoreDeleteUris = mediaTargets.toSet()
                                mediaStoreDeleteLauncher.launch(
                                    androidx.activity.result.IntentSenderRequest.Builder(sender).build(),
                                )
                            } else {
                                onFeedback("Could not open system delete confirmation.")
                            }
                        }
                        if (safTargets.isNotEmpty()) {
                            scope.launch {
                                val (deleted, failed) = engine.deleteSafDocuments(safTargets)
                                onFeedback(
                                    if (failed > 0) "Deleted $deleted file(s); $failed could not be deleted."
                                    else "Deleted $deleted duplicate file(s).",
                                )
                                val targetSet = safTargets.toSet()
                                groups = groups.mapNotNull { g ->
                                    val kept = g.items.filterNot { it.uri in targetSet }
                                    if (kept.size > 1) g.copy(items = kept) else null
                                }
                                safTargets.forEach { selectedForDelete.remove(it) }
                            }
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = statusColors.danger, contentColor = Color.Black),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Delete") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("Cancel") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
        )
    }
}
