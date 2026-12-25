package com.auragallery.app.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.Restore
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import com.auragallery.app.data.model.MediaItem

@OptIn(ExperimentalMaterial3Api::class, ExperimentalFoundationApi::class)
@Composable
fun RecentlyDeletedScreen(
    items: List<MediaItem>,
    onBack: () -> Unit,
    onRestore: (List<MediaItem>) -> Unit,
    onDeleteForever: (List<MediaItem>) -> Unit
) {
    val context = LocalContext.current
    var selectedIds by remember { mutableStateOf(setOf<Long>()) }
    val inSelection = selectedIds.isNotEmpty()
    val targets = remember(items, selectedIds) {
        if (inSelection) items.filter { it.id in selectedIds } else items
    }

    BackHandler {
        if (inSelection) selectedIds = emptySet() else onBack()
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(if (inSelection) "${selectedIds.size} selected" else "Recently Deleted")
                },
                navigationIcon = {
                    IconButton(onClick = {
                        if (inSelection) selectedIds = emptySet() else onBack()
                    }) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                    }
                }
            )
        },
        bottomBar = {
            if (items.isNotEmpty()) {
                BottomAppBar {
                    Row(
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        TextButton(onClick = {
                            onRestore(targets)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Default.Restore, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (inSelection) "Restore (${targets.size})" else "Restore All")
                        }
                        TextButton(onClick = {
                            onDeleteForever(targets)
                            selectedIds = emptySet()
                        }) {
                            Icon(Icons.Default.DeleteForever, contentDescription = null)
                            Spacer(Modifier.width(6.dp))
                            Text(if (inSelection) "Delete Forever" else "Empty Trash")
                        }
                    }
                }
            }
        }
    ) { padding ->
        if (items.isEmpty()) {
            Box(Modifier.padding(padding).fillMaxSize(), contentAlignment = Alignment.Center) {
                Text("No items in Recently Deleted")
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Fixed(3),
                contentPadding = PaddingValues(2.dp),
                horizontalArrangement = Arrangement.spacedBy(2.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
                modifier = Modifier.padding(padding).fillMaxSize()
            ) {
                items(items, key = { it.id }) { item ->
                    val selected = item.id in selectedIds
                    Box(
                        modifier = Modifier
                            .aspectRatio(1f)
                            .combinedClickable(
                                onClick = {
                                    if (inSelection) {
                                        selectedIds = if (selected) selectedIds - item.id else selectedIds + item.id
                                    }
                                },
                                onLongClick = {
                                    selectedIds = if (selected) selectedIds - item.id else selectedIds + item.id
                                }
                            )
                    ) {
                        AsyncImage(
                            model = ImageRequest.Builder(context)
                                .data(item.uri)
                                .decoderFactory(VideoFrameDecoder.Factory())
                                .size(360)
                                .build(),
                            contentDescription = item.displayName,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                        if (selected) {
                            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.35f)))
                            Icon(
                                Icons.Default.CheckCircle,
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