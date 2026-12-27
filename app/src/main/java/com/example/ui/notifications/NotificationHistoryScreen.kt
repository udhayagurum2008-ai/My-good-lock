package com.example.ui.notifications

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.hardware.biometrics.BiometricManager
import android.hardware.biometrics.BiometricPrompt
import android.os.CancellationSignal
import android.text.format.DateUtils
import android.view.WindowManager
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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Block
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.DeleteSweep
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.WarningAmber
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.InputChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.NotificationHistoryEntity
import com.example.data.model.InstalledAppInfo
import com.example.data.model.RetentionDays
import com.example.ui.components.AppPickerDialog
import com.example.ui.theme.LocalStatusColors
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun NotificationHistoryScreen(
    state: NotificationHistoryUiState,
    onBack: () -> Unit,
    onToggleEnabled: (Boolean) -> Unit,
    onOpenPermissions: () -> Unit,
    onSetRetentionDays: (Int) -> Unit,
    onSetBiometricLock: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSelectAppFilter: (String?) -> Unit,
    onDeleteEntry: (Long) -> Unit,
    onClearAll: () -> Unit,
    onRequestLoadApps: () -> Unit,
    onToggleExcludedApp: (InstalledAppInfo, Boolean) -> Unit,
    onRemoveExcludedApp: (String) -> Unit,
    onAcceptBankingExclusions: (List<InstalledAppInfo>) -> Unit,
    onSkipBankingPrompt: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }

    var showExclusionPicker by remember { mutableStateOf(false) }
    var showClearDialog by remember { mutableStateOf(false) }
    var isUnlocked by remember(state.biometricLockEnabled) { mutableStateOf(!state.biometricLockEnabled) }
    var authError by remember { mutableStateOf<String?>(null) }

    // Apply FLAG_SECURE while viewing Notification History with biometric lock active
    DisposableEffect(activity, state.biometricLockEnabled) {
        if (state.biometricLockEnabled) {
            activity?.window?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
        onDispose {
            activity?.window?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }

    var activeCancellation by remember { mutableStateOf<CancellationSignal?>(null) }

    DisposableEffect(Unit) {
        onDispose {
            activeCancellation?.cancel()
            activeCancellation = null
        }
    }

    val launchBiometricPrompt: () -> Unit = {
        authError = null
        activeCancellation?.cancel()
        val cancellation = CancellationSignal()
        activeCancellation = cancellation
        runCatching {
            val prompt = BiometricPrompt.Builder(context)
                .setTitle("Unlock notification history")
                .setSubtitle("Verify with fingerprint or screen lock")
                .setAllowedAuthenticators(
                    BiometricManager.Authenticators.BIOMETRIC_WEAK or
                        BiometricManager.Authenticators.DEVICE_CREDENTIAL,
                )
                .build()
            prompt.authenticate(
                cancellation,
                context.mainExecutor,
                object : BiometricPrompt.AuthenticationCallback() {
                    override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult?) {
                        isUnlocked = true
                        authError = null
                    }

                    override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) {
                        if (errorCode != BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED) {
                            authError = errString?.toString() ?: "Verification failed."
                        }
                    }

                    override fun onAuthenticationFailed() {
                        authError = "Not recognized. Try again."
                    }
                },
            )
        }.onFailure {
            authError = "Biometric prompt unavailable on this device."
        }
    }

    LaunchedEffect(state.biometricLockEnabled) {
        if (state.biometricLockEnabled && !isUnlocked && state.biometricAvailable) {
            launchBiometricPrompt()
        }
    }

    val groupedEntries = remember(state.filteredEntries) {
        groupEntriesByDate(state.filteredEntries)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = { Text("Notification history") },
                navigationIcon = {
                    IconButton(onClick = onBack, modifier = Modifier.testTag("notif_history_back_button")) {
                        Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
                    }
                },
                actions = {
                    if (isUnlocked && state.entries.isNotEmpty()) {
                        IconButton(
                            onClick = { showClearDialog = true },
                            modifier = Modifier.testTag("notif_history_clear_button"),
                        ) {
                            Icon(
                                imageVector = Icons.Rounded.DeleteSweep,
                                contentDescription = "Clear all history",
                                tint = statusColors.danger,
                            )
                        }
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
            if (!isUnlocked && state.biometricLockEnabled) {
                LockedHistoryView(
                    errorMessage = authError,
                    onUnlock = launchBiometricPrompt,
                )
            } else {
                LazyColumn(
                    modifier = Modifier
                        .fillMaxSize()
                        .widthIn(max = 720.dp)
                        .testTag("notif_history_list"),
                    contentPadding = PaddingValues(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    // Master switch card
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
                                    Text("Keep notification history", style = MaterialTheme.typography.titleMedium)
                                    Text(
                                        text = when {
                                            state.isPaused -> "Currently paused by Pause all."
                                            state.isEnabled && !state.listenerReady -> "Needs Notification access turned on."
                                            state.isEnabled -> "Saving locally for ${state.retentionDays} days."
                                            else -> "Off by default. Banking apps can be excluded."
                                        },
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                                Switch(
                                    checked = state.isEnabled,
                                    onCheckedChange = onToggleEnabled,
                                    modifier = Modifier.testTag("notif_history_master_switch"),
                                )
                            }
                        }
                    }

                    // Permission recovery banner
                    if (!state.listenerReady) {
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
                                        Text("Notification access missing", style = MaterialTheme.typography.titleSmall, color = statusColors.warning)
                                        Text(
                                            "Turn on Notification access in settings to capture incoming and swiped alerts.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurface,
                                        )
                                    }
                                    FilledTonalButton(
                                        onClick = onOpenPermissions,
                                        shape = RoundedCornerShape(14.dp),
                                        modifier = Modifier.testTag("notif_history_fix_perm_button"),
                                    ) { Text("Fix") }
                                }
                            }
                        }
                    }

                    // Controls: Retention + Fingerprint lock + Exclusions
                    item(key = "controls") {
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
                                    Text("Auto-delete after", style = MaterialTheme.typography.titleMedium)
                                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        RetentionDays.entries.forEach { option ->
                                            FilterChip(
                                                selected = state.retentionDays == option.days,
                                                onClick = { onSetRetentionDays(option.days) },
                                                label = { Text(option.label) },
                                                shape = RoundedCornerShape(50),
                                                modifier = Modifier.testTag("retention_chip_${option.days}"),
                                                colors = FilterChipDefaults.filterChipColors(
                                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                                ),
                                            )
                                        }
                                    }
                                }

                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    verticalAlignment = Alignment.CenterVertically,
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Fingerprint,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.size(22.dp),
                                    )
                                    Spacer(modifier = Modifier.width(12.dp))
                                    Column(modifier = Modifier.weight(1f)) {
                                        Text("Fingerprint & screen lock", style = MaterialTheme.typography.titleMedium)
                                        Text(
                                            text = if (state.biometricAvailable) {
                                                "Also enables FLAG_SECURE to hide previews."
                                            } else {
                                                "Unavailable (${state.biometricStatusLabel})."
                                            },
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    }
                                    Switch(
                                        checked = state.biometricLockEnabled,
                                        onCheckedChange = { checked ->
                                            if (checked && !state.biometricAvailable) return@Switch
                                            onSetBiometricLock(checked)
                                            if (!checked) isUnlocked = true
                                        },
                                        enabled = state.biometricAvailable || state.biometricLockEnabled,
                                        modifier = Modifier.testTag("notif_biometric_switch"),
                                    )
                                }

                                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Row(
                                        modifier = Modifier.fillMaxWidth(),
                                        verticalAlignment = Alignment.CenterVertically,
                                    ) {
                                        Icon(
                                            imageVector = Icons.Rounded.Block,
                                            contentDescription = null,
                                            tint = MaterialTheme.colorScheme.secondary,
                                            modifier = Modifier.size(20.dp),
                                        )
                                        Spacer(modifier = Modifier.width(8.dp))
                                        Text(
                                            text = "Excluded apps (${state.excludedApps.size})",
                                            style = MaterialTheme.typography.titleMedium,
                                            modifier = Modifier.weight(1f),
                                        )
                                        OutlinedButton(
                                            onClick = {
                                                onRequestLoadApps()
                                                showExclusionPicker = true
                                            },
                                            shape = RoundedCornerShape(14.dp),
                                            modifier = Modifier.testTag("notif_exclude_apps_button"),
                                        ) {
                                            Text("Manage")
                                        }
                                    }
                                    if (state.excludedApps.isEmpty()) {
                                        Text(
                                            "Exclude banking, UPI, and authenticator apps to keep them out of history.",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        )
                                    } else {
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
                                                            contentDescription = "Stop excluding ${app.appLabel}",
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

                    // Search bar
                    item(key = "search") {
                        OutlinedTextField(
                            value = state.searchQuery,
                            onValueChange = onSearchQueryChange,
                            placeholder = { Text("Search keywords, text, or apps…") },
                            leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                            trailingIcon = {
                                if (state.searchQuery.isNotEmpty()) {
                                    IconButton(onClick = { onSearchQueryChange("") }) {
                                        Icon(Icons.Rounded.Close, contentDescription = "Clear search")
                                    }
                                }
                            },
                            singleLine = true,
                            shape = RoundedCornerShape(14.dp),
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                unfocusedContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                                focusedBorderColor = MaterialTheme.colorScheme.primary,
                                unfocusedBorderColor = statusColors.cardBorder,
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("notif_search_input"),
                        )
                    }

                    // App filter chips
                    if (state.appFilterOptions.isNotEmpty()) {
                        item(key = "app_filters") {
                            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                item {
                                    FilterChip(
                                        selected = state.selectedAppPackage == null,
                                        onClick = { onSelectAppFilter(null) },
                                        label = { Text("All apps") },
                                        shape = RoundedCornerShape(50),
                                    )
                                }
                                items(state.appFilterOptions, key = { it.first }) { (pkg, label) ->
                                    FilterChip(
                                        selected = state.selectedAppPackage == pkg,
                                        onClick = {
                                            onSelectAppFilter(if (state.selectedAppPackage == pkg) null else pkg)
                                        },
                                        label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                                        shape = RoundedCornerShape(50),
                                    )
                                }
                            }
                        }
                    }

                    if (groupedEntries.isEmpty()) {
                        item(key = "empty") {
                            Surface(
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                shape = RoundedCornerShape(20.dp),
                                border = BorderStroke(1.dp, statusColors.cardBorder),
                                modifier = Modifier.fillMaxWidth(),
                            ) {
                                Column(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .padding(28.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(8.dp),
                                ) {
                                    Icon(
                                        Icons.Rounded.History,
                                        contentDescription = null,
                                        tint = statusColors.mutedText,
                                        modifier = Modifier.size(34.dp),
                                    )
                                    Text(
                                        text = if (state.searchQuery.isNotBlank()) "No matching notifications" else "No notifications saved yet",
                                        style = MaterialTheme.typography.titleMedium,
                                    )
                                    Text(
                                        text = "New alerts posted while Notification history is On will appear here. Android hides redacted lock-screen text.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                }
                            }
                        }
                    } else {
                        groupedEntries.forEach { (dateLabel, rows) ->
                            item(key = "date_$dateLabel") {
                                Text(
                                    text = dateLabel.uppercase(),
                                    style = MaterialTheme.typography.titleSmall,
                                    color = statusColors.mutedText,
                                    modifier = Modifier.padding(start = 4.dp, top = 4.dp),
                                )
                            }
                            items(rows, key = { it.id }) { entry ->
                                NotificationEntryCard(
                                    entry = entry,
                                    onDelete = { onDeleteEntry(entry.id) },
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showExclusionPicker) {
        AppPickerDialog(
            title = "Exclude apps from history",
            apps = state.installedApps,
            isLoading = state.isLoadingApps,
            selectedPackages = state.excludedApps.map { it.packageName }.toSet(),
            multiSelect = true,
            onAppClick = { app ->
                val currentlyExcluded = state.excludedApps.any { it.packageName == app.packageName }
                onToggleExcludedApp(app, !currentlyExcluded)
            },
            onDismiss = { showExclusionPicker = false },
        )
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear notification history?") },
            text = { Text("All saved notifications on this phone will be permanently removed.") },
            confirmButton = {
                Button(
                    onClick = {
                        showClearDialog = false
                        onClearAll()
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = statusColors.danger, contentColor = Color.Black),
                    shape = RoundedCornerShape(14.dp),
                ) { Text("Clear all") }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(24.dp),
        )
    }

    if (state.showBankingPrompt) {
        BankingExclusionPromptDialog(
            detectedApps = state.detectedSensitiveApps,
            onExcludeSelected = onAcceptBankingExclusions,
            onSkip = onSkipBankingPrompt,
        )
    }
}

@Composable
private fun NotificationEntryCard(
    entry: NotificationHistoryEntity,
    onDelete: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    val timeText = remember(entry.postedAt) {
        SimpleDateFormat("h:mm a", Locale.getDefault()).format(Date(entry.postedAt))
    }

    Surface(
        color = MaterialTheme.colorScheme.surfaceContainer,
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, statusColors.cardBorder),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 6.dp),
            verticalAlignment = Alignment.Top,
        ) {
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = entry.appLabel,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false),
                    )
                    Surface(
                        color = if (entry.wasDismissed) {
                            statusColors.off.copy(alpha = 0.22f)
                        } else {
                            statusColors.on.copy(alpha = 0.16f)
                        },
                        shape = RoundedCornerShape(50),
                    ) {
                        Text(
                            text = if (entry.wasDismissed) "Dismissed" else "Active",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (entry.wasDismissed) MaterialTheme.colorScheme.onSurfaceVariant else statusColors.on,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp),
                        )
                    }
                    Text(
                        text = timeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = statusColors.mutedText,
                    )
                }
                if (entry.title.isNotBlank()) {
                    Text(
                        text = entry.title,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
                if (entry.text.isNotBlank()) {
                    Text(
                        text = entry.text,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 4,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
            IconButton(
                onClick = onDelete,
                modifier = Modifier.testTag("delete_notif_${entry.id}"),
            ) {
                Icon(
                    imageVector = Icons.Rounded.DeleteOutline,
                    contentDescription = "Delete notification",
                    tint = statusColors.mutedText,
                )
            }
        }
    }
}

@Composable
private fun LockedHistoryView(
    errorMessage: String?,
    onUnlock: () -> Unit,
) {
    val statusColors = LocalStatusColors.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Surface(
            color = MaterialTheme.colorScheme.primaryContainer,
            shape = RoundedCornerShape(24.dp),
            modifier = Modifier.size(64.dp),
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    imageVector = Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp),
                )
            }
        }
        Spacer(modifier = Modifier.height(16.dp))
        Text("History locked", style = MaterialTheme.typography.headlineSmall)
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = errorMessage ?: "Use your fingerprint or screen lock to view saved notifications.",
            style = MaterialTheme.typography.bodySmall,
            color = if (errorMessage != null) statusColors.danger else MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(modifier = Modifier.height(20.dp))
        Button(
            onClick = onUnlock,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier.testTag("notif_unlock_button"),
        ) {
            Icon(Icons.Rounded.Fingerprint, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("Unlock")
        }
    }
}

@Composable
private fun BankingExclusionPromptDialog(
    detectedApps: List<InstalledAppInfo>,
    onExcludeSelected: (List<InstalledAppInfo>) -> Unit,
    onSkip: () -> Unit,
) {
    val selections = remember(detectedApps) {
        mutableStateMapOf<String, Boolean>().apply {
            detectedApps.forEach { put(it.packageName, true) }
        }
    }

    AlertDialog(
        onDismissRequest = onSkip,
        icon = { Icon(Icons.Rounded.Shield, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = { Text("Exclude sensitive apps?") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    text = if (detectedApps.isNotEmpty()) {
                        "We noticed these banking, UPI, or authenticator apps. Exclude them so OTPs and alerts are never saved:"
                    } else {
                        "For privacy, we recommend excluding banking, UPI, and authenticator apps using the Excluded apps manager."
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                LazyColumn(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(minOf(240, (detectedApps.size * 48).coerceAtLeast(48)).dp),
                ) {
                    items(detectedApps, key = { it.packageName }) { app ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Checkbox(
                                checked = selections[app.packageName] == true,
                                onCheckedChange = { checked -> selections[app.packageName] = checked },
                            )
                            Text(
                                text = app.label,
                                style = MaterialTheme.typography.bodyMedium,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val chosen = detectedApps.filter { selections[it.packageName] == true }
                    onExcludeSelected(chosen)
                },
                shape = RoundedCornerShape(14.dp),
                modifier = Modifier.testTag("banking_prompt_exclude_button"),
            ) {
                Text(if (detectedApps.isNotEmpty()) "Exclude selected" else "Got it")
            }
        },
        dismissButton = {
            TextButton(
                onClick = onSkip,
                modifier = Modifier.testTag("banking_prompt_skip_button"),
            ) {
                Text("Skip")
            }
        },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(24.dp),
    )
}

private fun groupEntriesByDate(entries: List<NotificationHistoryEntity>): List<Pair<String, List<NotificationHistoryEntity>>> {
    val dateFormat = SimpleDateFormat("EEE, MMM d", Locale.getDefault())
    val todayCal = Calendar.getInstance()
    val yesterdayCal = Calendar.getInstance().apply { add(Calendar.DAY_OF_YEAR, -1) }
    val itemCal = Calendar.getInstance()

    return entries.groupBy { entry ->
        itemCal.timeInMillis = entry.postedAt
        when {
            DateUtils.isToday(entry.postedAt) -> "Today"
            itemCal.get(Calendar.YEAR) == yesterdayCal.get(Calendar.YEAR) &&
                itemCal.get(Calendar.DAY_OF_YEAR) == yesterdayCal.get(Calendar.DAY_OF_YEAR) -> "Yesterday"
            itemCal.get(Calendar.YEAR) == todayCal.get(Calendar.YEAR) -> dateFormat.format(Date(entry.postedAt))
            else -> SimpleDateFormat("MMM d, yyyy", Locale.getDefault()).format(Date(entry.postedAt))
        }
    }.toList()
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}
