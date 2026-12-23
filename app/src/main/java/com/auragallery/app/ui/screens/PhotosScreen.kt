package com.auragallery.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.request.ImageRequest
import com.auragallery.app.data.model.MediaFilter
import com.auragallery.app.data.model.MediaItem
import com.auragallery.app.ui.state.GalleryViewModel

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    vm: GalleryViewModel,
    onOpenMedia: (MediaItem) -> Unit,
    onOpenSettings: () -> Unit,
    onDeleteItems: (List<MediaItem>) -> Unit,
    onCopyOrMove: (List<MediaItem>, Boolean) -> Unit
) {
    val items by vm.filteredMedia.collectAsState()
    val selectedIds by vm.selectedIds.collectAsState()
    val filter by vm.activeFilter.collectAsState()
    val cols by vm.gridColumns.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val context = LocalContext.current
    val inSelection = selectedIds.isNotEmpty()
    var showSearch by remember { mutableStateOf(false) }

    Scaffold(
        topBar = {
            if (inSelection) {
                TopAppBar(
                    title = { Text("${selectedIds.size} selected") },
                    navigationIcon = {
                        IconButton(onClick = { vm.clearSelection() }) {
                            Icon(Icons.Default.Close, "Cancel")
                        }
                    },
                    actions = {
                        TextButton(onClick = { vm.selectAll(items.map { it.id }) }) {
                            Text("All")
                        }
                        IconButton(onClick = {
                            vm.shareSelected(context, items.filter { it.id in selectedIds })
                        }) { Icon(Icons.Default.Share, "Share") }
                        IconButton(onClick = {
                            onCopyOrMove(items.filter { it.id in selectedIds }, false)
                        }) { Icon(Icons.Default.ContentCopy, "Copy") }
                        IconButton(onClick = {
                            onCopyOrMove(items.filter { it.id in selectedIds }, true)
                        }) { Icon(Icons.Default.DriveFileMove, "Move") }
                        IconButton(onClick = {
                            onDeleteItems(items.filter { it.id in selectedIds })
                        }) { Icon(Icons.Default.Delete, "Delete") }
                    }
                )
            } else {
                TopAppBar(
                    title = {
                        if (showSearch) {
                            OutlinedTextField(
                                value = searchQuery,
                                onValueChange = { vm.setSearchQuery(it) },
                                placeholder = { Text("Search filename or album") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                        } else {
                            Text("Photos")
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            showSearch = !showSearch
                            if (!showSearch) vm.setSearchQuery("")
                        }) { Icon(if (showSearch) Icons.Default.Close else Icons.Default.Search, "Search") }
                        IconButton(onClick = { vm.refresh() }) { Icon(Icons.Default.Refresh, "Refresh") }
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Settings") }
                    }
                )
            }
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                items(MediaFilter.entries) { f ->
                    FilterChip(
                        selected = filter == f,
                        onClick = { vm.setFilter(f) },
                        label = { Text(f.name.lowercase().replaceFirstChar { it.uppercase() }) }
                    )
                }
            }

            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("No media found")
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    contentPadding = PaddingValues(2.dp),
                    horizontalArrangement = Arrangement.spacedBy(2.dp),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    items(items, key = { it.id }) { item ->
                        val selected = item.id in selectedIds
                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(4.dp))
                                .combinedClickable(
                                    onClick = {
                                        if (inSelection) vm.toggleSelection(item.id)
                                        else onOpenMedia(item)
                                    },
                                    onLongClick = { vm.toggleSelection(item.id) }
                                )
                        ) {
                            AsyncImage(
                                model = ImageRequest.Builder(context)
                                    .data(item.uri)
                                    .size(360)
                                    .crossfade(true)
                                    .build(),
                                contentDescription = item.displayName,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier.fillMaxSize()
                            )
                            if (item.isVideo) {
                                Text(
                                    text = formatDuration(item.durationMs),
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .padding(4.dp)
                                        .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(4.dp))
                                        .padding(horizontal = 4.dp, vertical = 1.dp)
                                )
                            }
                            if (selected) {
                                Box(
                                    Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f))
                                )
                                Icon(
                                    imageVector = Icons.Default.CheckCircle,
                                    contentDescription = "Selected",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.align(Alignment.TopEnd).padding(4.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

private fun formatDuration(ms: Long): String {
    val totalSec = ms / 1000
    val m = totalSec / 60
    val s = totalSec % 60
    return "%d:%02d".format(m, s)
}
