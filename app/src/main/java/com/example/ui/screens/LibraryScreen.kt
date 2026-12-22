package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.ContentCopy
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.Tag
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.CaptionGeneration
import com.example.data.CaptionItem
import com.example.data.FavoriteCaption
import com.example.data.SourceType
import com.example.data.UiState
import com.example.ui.components.CaptionDeckCard
import com.example.ui.components.InsightBanner
import com.example.ui.components.ScriptureQuoteBlock
import com.example.ui.components.SourceBadge
import com.example.ui.components.copyToClipboard
import com.example.ui.components.shareTextIntent

private enum class LibraryFilterTab { HISTORY, FAVORITES }

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    historyState: UiState<List<CaptionGeneration>>,
    favoritesState: UiState<List<FavoriteCaption>>,
    onToggleFavorite: (CaptionGeneration, CaptionItem) -> Unit,
    onRemoveFavorite: (FavoriteCaption) -> Unit,
    onDeleteGeneration: (String) -> Unit,
    onReuseInStudio: (CaptionGeneration) -> Unit,
    onGoToStudio: () -> Unit,
    onShowMessage: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var activeTab by remember { mutableStateOf(LibraryFilterTab.HISTORY) }
    var searchQuery by remember { mutableStateOf("") }
    var sourceFilter by remember { mutableStateOf<SourceType?>(null) }
    var selectedGenId by remember { mutableStateOf<String?>(null) }

    val historyList = (historyState as? UiState.Success)?.data.orEmpty()
    val favoritesList = (favoritesState as? UiState.Success)?.data.orEmpty()

    val selectedGeneration = remember(historyList, selectedGenId) {
        selectedGenId?.let { id -> historyList.firstOrNull { it.id == id } }
    }

    val filteredHistory = remember(historyList, searchQuery, sourceFilter) {
        val q = searchQuery.trim().lowercase()
        historyList.filter { gen ->
            val matchesSource = sourceFilter == null || gen.sourceTypeEnum == sourceFilter
            val matchesQuery = q.isEmpty() ||
                gen.sourceLabel.lowercase().contains(q) ||
                gen.tone.lowercase().contains(q) ||
                gen.audience.lowercase().contains(q) ||
                gen.occasion.lowercase().contains(q) ||
                gen.visualInsight.lowercase().contains(q) ||
                gen.captions.any { c ->
                    c.text.lowercase().contains(q) ||
                        c.hashtags.any { it.lowercase().contains(q) }
                }
            matchesSource && matchesQuery
        }
    }

    val filteredFavorites = remember(favoritesList, searchQuery, sourceFilter) {
        val q = searchQuery.trim().lowercase()
        favoritesList.filter { fav ->
            val matchesSource = sourceFilter == null || fav.sourceTypeEnum == sourceFilter
            val matchesQuery = q.isEmpty() ||
                fav.text.lowercase().contains(q) ||
                fav.angle.lowercase().contains(q) ||
                fav.tone.lowercase().contains(q) ||
                fav.audience.lowercase().contains(q) ||
                fav.occasion.lowercase().contains(q) ||
                fav.hashtags.any { it.lowercase().contains(q) }
            matchesSource && matchesQuery
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column {
                Text(
                    text = "Library",
                    style = MaterialTheme.typography.headlineLarge,
                    color = MaterialTheme.colorScheme.onBackground
                )
                Text(
                    text = "Cloud-synced history & starred favorites",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        // Toggle between History and Favorites
        item {
            Surface(
                shape = RoundedCornerShape(16.dp),
                color = MaterialTheme.colorScheme.surfaceVariant,
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(4.dp),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    LibrarySegment(
                        label = "History (${historyList.size})",
                        selected = activeTab == LibraryFilterTab.HISTORY,
                        onClick = { activeTab = LibraryFilterTab.HISTORY },
                        testTag = "library_tab_history",
                        modifier = Modifier.weight(1f)
                    )
                    LibrarySegment(
                        label = "Favorites (${favoritesList.size})",
                        selected = activeTab == LibraryFilterTab.FAVORITES,
                        onClick = { activeTab = LibraryFilterTab.FAVORITES },
                        testTag = "library_tab_favorites",
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }

        // Search
        item {
            OutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                placeholder = { Text("Search captions, occasions, #tags…") },
                leadingIcon = { Icon(Icons.Outlined.Search, contentDescription = null) },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedContainerColor = MaterialTheme.colorScheme.surface,
                    unfocusedBorderColor = MaterialTheme.colorScheme.outlineVariant
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .testTag("library_search_input")
            )
        }

        // Source Type Filter Chips
        item {
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(
                    selected = sourceFilter == null,
                    onClick = { sourceFilter = null },
                    label = { Text("All") }
                )
                SourceType.entries.forEach { type ->
                    FilterChip(
                        selected = sourceFilter == type,
                        onClick = { sourceFilter = if (sourceFilter == type) null else type },
                        label = { Text("${type.emoji} ${type.label}") }
                    )
                }
            }
        }

        val isLoading = (activeTab == LibraryFilterTab.HISTORY && historyState is UiState.Loading) ||
            (activeTab == LibraryFilterTab.FAVORITES && favoritesState is UiState.Loading)
        val errorMessage = if (activeTab == LibraryFilterTab.HISTORY) {
            (historyState as? UiState.Error)?.message
        } else {
            (favoritesState as? UiState.Error)?.message
        }

        if (isLoading) {
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(color = MaterialTheme.colorScheme.primary)
                }
            }
        } else if (errorMessage != null) {
            item {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = errorMessage,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(14.dp)
                    )
                }
            }
        } else if (activeTab == LibraryFilterTab.HISTORY) {
            if (filteredHistory.isEmpty()) {
                item {
                    EmptyLibraryCard(
                        title = if (historyList.isEmpty()) "Your deck archive is empty" else "No matching decks",
                        subtitle = if (historyList.isEmpty()) {
                            "Craft your first set of emoji-rich captions in the Studio and they'll sync right here."
                        } else {
                            "Try clearing your search or switching source filters."
                        },
                        showStudioCta = historyList.isEmpty(),
                        onGoToStudio = onGoToStudio
                    )
                }
            } else {
                items(filteredHistory, key = { it.id }) { gen ->
                    HistoryDeckRow(
                        gen = gen,
                        onClick = { selectedGenId = gen.id },
                        onDelete = { onDeleteGeneration(gen.id) }
                    )
                }
            }
        } else {
            if (filteredFavorites.isEmpty()) {
                item {
                    EmptyLibraryCard(
                        title = if (favoritesList.isEmpty()) "No favorites saved yet" else "No matching favorites",
                        subtitle = if (favoritesList.isEmpty()) {
                            "Tap the heart on any caption you love to pin it here for quick copy and reuse."
                        } else {
                            "Try clearing your search or switching source filters."
                        },
                        showStudioCta = favoritesList.isEmpty(),
                        onGoToStudio = onGoToStudio
                    )
                }
            } else {
                items(filteredFavorites, key = { it.id }) { fav ->
                    FavoriteCaptionCard(
                        fav = fav,
                        onCopy = {
                            copyToClipboard(context, fav.text, "Favorite caption")
                            onShowMessage("Caption copied!")
                        },
                        onCopyAll = {
                            copyToClipboard(context, fav.formattedWithHashtags(), "Favorite + hashtags")
                            onShowMessage("Caption + hashtags copied!")
                        },
                        onShare = { shareTextIntent(context, fav.formattedWithHashtags()) },
                        onCopyVerse = {
                            val copyStr = if (fav.scriptureText.isNotBlank()) {
                                "\"${fav.scriptureText}\" — ${fav.scriptureRef}"
                            } else fav.scriptureRef
                            copyToClipboard(context, copyStr, "Bible Verse")
                            onShowMessage("Verse copied!")
                        },
                        onRemove = { onRemoveFavorite(fav) }
                    )
                }
            }
        }

        item { Spacer(Modifier.height(16.dp)) }
    }

    // Detail Bottom Sheet for a Saved Generation Deck
    if (selectedGeneration != null) {
        val sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
        ModalBottomSheet(
            onDismissRequest = { selectedGenId = null },
            sheetState = sheetState,
            containerColor = MaterialTheme.colorScheme.background
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 28.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    SourceBadge(selectedGeneration.sourceTypeEnum)
                    Row {
                        OutlinedButton(
                            onClick = {
                                val target = selectedGeneration
                                selectedGenId = null
                                onReuseInStudio(target)
                            }
                        ) {
                            Icon(Icons.Outlined.AutoAwesome, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Re-craft")
                        }
                        IconButton(
                            onClick = {
                                val id = selectedGeneration.id
                                selectedGenId = null
                                onDeleteGeneration(id)
                            }
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.DeleteOutline,
                                contentDescription = "Delete generation",
                                tint = MaterialTheme.colorScheme.error
                            )
                        }
                    }
                }

                Text(
                    text = selectedGeneration.sourceLabel.ifBlank { "Saved Deck" },
                    style = MaterialTheme.typography.headlineMedium,
                    color = MaterialTheme.colorScheme.onBackground
                )

                val metaParts = listOfNotNull(
                    selectedGeneration.tone.takeIf { it.isNotBlank() },
                    "${selectedGeneration.emojiLevelEnum.emoji} ${selectedGeneration.emojiLevelEnum.label}",
                    selectedGeneration.lengthEnum.label,
                    selectedGeneration.occasion.takeIf { it.isNotBlank() },
                    selectedGeneration.audience.takeIf { it.isNotBlank() }
                )
                Text(
                    text = metaParts.joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )

                if (selectedGeneration.visualInsight.isNotBlank()) {
                    InsightBanner(
                        insight = selectedGeneration.visualInsight,
                        category = selectedGeneration.detectedCategory
                    )
                }

                selectedGeneration.captions.forEach { item ->
                    CaptionDeckCard(
                        item = item,
                        onToggleFavorite = { onToggleFavorite(selectedGeneration, item) },
                        onCopied = onShowMessage
                    )
                }
            }
        }
    }
}

@Composable
private fun LibrarySegment(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = if (selected) MaterialTheme.colorScheme.surface else MaterialTheme.colorScheme.surfaceVariant,
        border = if (selected) BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        modifier = modifier
            .minimumInteractiveComponentSize()
            .clickable(onClick = onClick)
            .testTag(testTag)
    ) {
        Box(
            modifier = Modifier.padding(vertical = 11.dp, horizontal = 8.dp),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = label,
                style = MaterialTheme.typography.labelLarge,
                color = if (selected) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1
            )
        }
    }
}

@Composable
private fun HistoryDeckRow(
    gen: CaptionGeneration,
    onClick: () -> Unit,
    onDelete: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    SourceBadge(gen.sourceTypeEnum)
                    Text(
                        text = gen.tone,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onDelete) {
                    Icon(
                        imageVector = Icons.Outlined.DeleteOutline,
                        contentDescription = "Delete deck",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Spacer(Modifier.height(4.dp))
            Text(
                text = gen.sourceLabel.ifBlank { "Untitled deck" },
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )

            gen.captions.firstOrNull()?.let { first ->
                Spacer(Modifier.height(4.dp))
                Text(
                    text = first.text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Spacer(Modifier.height(8.dp))
            Text(
                text = "${gen.captions.size} captions · ${gen.captions.count { it.favorited }} starred" +
                    if (gen.occasion.isNotBlank()) " · ${gen.occasion}" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.primary
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FavoriteCaptionCard(
    fav: FavoriteCaption,
    onCopy: () -> Unit,
    onCopyAll: () -> Unit,
    onShare: () -> Unit,
    onCopyVerse: () -> Unit,
    onRemove: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    SourceBadge(fav.sourceTypeEnum)
                    Text(
                        text = fav.angle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                IconButton(onClick = onRemove) {
                    Icon(
                        imageVector = Icons.Filled.Favorite,
                        contentDescription = "Remove favorite",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp)
                    )
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(
                text = fav.text,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
            if (fav.scriptureRef.isNotBlank() || fav.scriptureText.isNotBlank()) {
                Spacer(Modifier.height(10.dp))
                ScriptureQuoteBlock(
                    reference = fav.scriptureRef,
                    verseText = fav.scriptureText,
                    onCopyVerse = onCopyVerse
                )
            }
            if (fav.hashtags.isNotEmpty()) {
                Spacer(Modifier.height(10.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    fav.hashtags.forEach { rawTag ->
                        val tag = if (rawTag.startsWith("#")) rawTag else "#$rawTag"
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                        ) {
                            Text(
                                text = tag,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onPrimaryContainer,
                                modifier = Modifier.padding(horizontal = 9.dp, vertical = 4.dp)
                            )
                        }
                    }
                }
            }
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Spacer(Modifier.height(4.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    IconButton(onClick = onCopy) {
                        Icon(Icons.Outlined.ContentCopy, contentDescription = "Copy caption", modifier = Modifier.size(20.dp))
                    }
                    IconButton(onClick = onCopyAll) {
                        Icon(Icons.Outlined.Tag, contentDescription = "Copy caption with hashtags", modifier = Modifier.size(20.dp))
                    }
                }
                IconButton(onClick = onShare) {
                    Icon(Icons.Outlined.Share, contentDescription = "Share favorite", modifier = Modifier.size(20.dp))
                }
            }
        }
    }
}

@Composable
private fun EmptyLibraryCard(
    title: String,
    subtitle: String,
    showStudioCta: Boolean,
    onGoToStudio: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(id = R.drawable.img_empty_library),
                contentDescription = "Empty caption library illustration",
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(160.dp)
                    .clip(RoundedCornerShape(16.dp))
            )
            Spacer(Modifier.height(16.dp))
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
                textAlign = TextAlign.Center
            )
            Spacer(Modifier.height(6.dp))
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
            if (showStudioCta) {
                Spacer(Modifier.height(16.dp))
                Button(onClick = onGoToStudio) {
                    Text("Open Studio")
                }
            }
        }
    }
}
