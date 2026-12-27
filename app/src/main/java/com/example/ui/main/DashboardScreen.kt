package com.example.ui.main

import androidx.compose.animation.AnimatedVisibility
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.HelpOutline
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberTopAppBarState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.BuildConfig
import com.example.data.model.ModuleCategory
import com.example.data.model.ModuleUiItem
import com.example.ui.components.EmptySearchState
import com.example.ui.components.ModuleCard
import com.example.ui.components.SafetyBanner
import com.example.ui.theme.LocalStatusColors

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DashboardScreen(
    state: MainUiState,
    onSearchQueryChange: (String) -> Unit,
    onSelectCategory: (ModuleCategory?) -> Unit,
    onTogglePauseAll: () -> Unit,
    onModuleToggle: (ModuleUiItem, Boolean) -> Unit,
    onModuleCardTap: (ModuleUiItem) -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHelp: () -> Unit,
    onOpenRestoreAll: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val statusColors = LocalStatusColors.current
    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior(rememberTopAppBarState())
    val grouped = ModuleCategory.entries.mapNotNull { cat ->
        val items = state.filteredModules.filter { it.definition.category == cat }
        if (items.isEmpty()) null else cat to items
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
    ) {
        LargeTopAppBar(
            title = {
                Column {
                    Text(
                        text = "My Good Lock",
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (scrollBehavior.state.collapsedFraction < 0.5f) {
                        Text(
                            text = "Personal utility studio • v${BuildConfig.VERSION_NAME}",
                            style = MaterialTheme.typography.bodySmall,
                            color = statusColors.mutedText,
                            maxLines = 1,
                        )
                    }
                }
            },
            actions = {
                IconButton(
                    onClick = onOpenPermissions,
                    modifier = Modifier.testTag("header_permissions_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.VerifiedUser,
                        contentDescription = "Permission Center",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenRestoreAll,
                    modifier = Modifier.testTag("header_restore_all_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Restore,
                        contentDescription = "Restore all defaults",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                IconButton(
                    onClick = onOpenHelp,
                    modifier = Modifier.testTag("header_help_button"),
                ) {
                    Icon(
                        imageVector = Icons.Rounded.HelpOutline,
                        contentDescription = "Help & Troubleshooting",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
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
                    .testTag("modules_list"),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 32.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                item(key = "safety_banner") {
                    androidx.compose.animation.AnimatedVisibility(visible = state.anyModuleEnabledOrPaused) {
                        SafetyBanner(
                            isPaused = state.isPaused,
                            activeCount = state.activeModuleCount,
                            onTogglePause = onTogglePauseAll,
                        )
                    }
                }

                item(key = "search_bar") {
                    OutlinedTextField(
                        value = state.searchQuery,
                        onValueChange = onSearchQueryChange,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("module_search_input"),
                        placeholder = {
                            Text(
                                text = "Search modules or settings…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Rounded.Search,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        trailingIcon = {
                            if (state.searchQuery.isNotEmpty()) {
                                IconButton(
                                    onClick = { onSearchQueryChange("") },
                                    modifier = Modifier.testTag("module_search_clear"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.Close,
                                        contentDescription = "Clear search",
                                    )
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
                    )
                }

                item(key = "category_chips") {
                    LazyRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        contentPadding = PaddingValues(vertical = 2.dp),
                    ) {
                        item {
                            FilterChip(
                                selected = state.selectedCategory == null,
                                onClick = { onSelectCategory(null) },
                                label = { Text("All") },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("filter_chip_all"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                        items(ModuleCategory.entries) { category ->
                            FilterChip(
                                selected = state.selectedCategory == category,
                                onClick = {
                                    onSelectCategory(if (state.selectedCategory == category) null else category)
                                },
                                label = { Text(category.label) },
                                shape = RoundedCornerShape(50),
                                modifier = Modifier.testTag("filter_chip_${category.name.lowercase()}"),
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                                    selectedLabelColor = MaterialTheme.colorScheme.primary,
                                ),
                            )
                        }
                    }
                }

                if (grouped.isEmpty()) {
                    item(key = "empty_search") {
                        EmptySearchState(
                            query = state.searchQuery,
                            onClearSearch = {
                                onSearchQueryChange("")
                                onSelectCategory(null)
                            },
                        )
                    }
                } else {
                    grouped.forEach { (category, items) ->
                        item(key = "section_${category.name}") {
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = category.label.uppercase(),
                                style = MaterialTheme.typography.titleSmall,
                                color = statusColors.mutedText,
                                modifier = Modifier.padding(start = 4.dp, bottom = 2.dp),
                            )
                        }
                        items(items, key = { it.definition.id }) { item ->
                            ModuleCard(
                                item = item,
                                onToggle = { checked -> onModuleToggle(item, checked) },
                                onCardClick = { onModuleCardTap(item) },
                            )
                        }
                    }
                }
            }
        }
    }
}
