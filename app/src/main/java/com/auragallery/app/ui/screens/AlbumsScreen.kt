package com.auragallery.app.ui.screens

import androidx.compose.foundation.clickable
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.auragallery.app.data.model.MediaFilter
import com.auragallery.app.data.model.SmartAlbumType
import com.auragallery.app.ui.state.GalleryViewModel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AlbumsScreen(
    vm: GalleryViewModel,
    onOpenAlbum: (String) -> Unit,
    onOpenSmartAlbum: (SmartAlbumType) -> Unit
) {
    val albums by vm.albums.collectAsState()
    val smartAlbums by vm.smartAlbums.collectAsState()
    val filter by vm.activeFilter.collectAsState()
    val status by vm.statusMessage.collectAsState()

    var showManageDialog by remember { mutableStateOf(false) }
    var showNewAlbumDialog by remember { mutableStateOf(false) }
    var newFolderName by remember { mutableStateOf("") }

    val pinnedCount = albums.count { it.isManualPinned || it.isAutoPinned }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Albums ($pinnedCount/10 pinned)") },
                actions = {
                    IconButton(onClick = { showNewAlbumDialog = true }) {
                        Icon(Icons.Default.CreateNewFolder, "New Album")
                    }
                    IconButton(onClick = { showManageDialog = true }) {
                        Icon(Icons.Default.Tune, "Manage Albums")
                    }
                }
            )
        }
    ) { padding ->
        Column(Modifier.padding(padding).fillMaxSize()) {
            // Built-in smart albums
            LazyRow(
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(smartAlbums, key = { it.type.name }) { smart ->
                    Card(
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier.width(136.dp).clickable { onOpenSmartAlbum(smart.type) }
                    ) {
                        Column(Modifier.padding(10.dp)) {
                            Text(smart.title, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                            Text("${smart.count} items", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            LazyVerticalGrid(
                columns = GridCells.Fixed(2),
                contentPadding = PaddingValues(12.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(albums, key = { it.bucketId }) { album ->
                    Column(Modifier.clickable { onOpenAlbum(album.bucketId) }) {
                        Box {
                            AsyncImage(
                                model = album.coverUri,
                                contentDescription = album.name,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(16.dp))
                            )
                            IconButton(
                                onClick = { vm.toggleAlbumPin(album.bucketId) },
                                modifier = Modifier.align(Alignment.TopEnd)
                            ) {
                                Icon(
                                    imageVector = if (album.isManualPinned) Icons.Default.PushPin else Icons.Default.OutlinedFlag,
                                    contentDescription = if (album.isManualPinned) "Unpin" else "Pin",
                                    tint = if (album.isManualPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(album.name, style = MaterialTheme.typography.titleSmall, maxLines = 1)
                        val tag = when {
                            album.isManualPinned -> "Pinned"
                            album.isAutoPinned -> "Auto-pinned (${album.usageCount})"
                            else -> "${album.count} items"
                        }
                        Text(tag, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
    }

    if (showNewAlbumDialog) {
        AlertDialog(
            onDismissRequest = { showNewAlbumDialog = false },
            title = { Text("New Album") },
            text = {
                OutlinedTextField(
                    value = newFolderName,
                    onValueChange = { newFolderName = it },
                    label = { Text("Album name") },
                    singleLine = true
                )
            },
            confirmButton = {
                Button(onClick = {
                    if (newFolderName.isNotBlank()) {
                        vm.createAlbum(newFolderName)
                        newFolderName = ""
                    }
                    showNewAlbumDialog = false
                }) { Text("Create") }
            },
            dismissButton = { TextButton(onClick = { showNewAlbumDialog = false }) { Text("Cancel") } }
        )
    }

    if (showManageDialog) {
        AlertDialog(
            onDismissRequest = { showManageDialog = false },
            title = { Text("Manage Albums") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Filter media inside albums:")
                    MediaFilter.entries.forEach { f ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            RadioButton(selected = filter == f, onClick = { vm.setFilter(f) })
                            Text(f.name.replace('_', ' '))
                        }
                    }
                    Text("Pinned cap: 10 max (manual pins always override auto-pinned).")
                }
            },
            confirmButton = { TextButton(onClick = { showManageDialog = false }) { Text("Done") } }
        )
    }

    status?.let { msg ->
        AlertDialog(
            onDismissRequest = { vm.consumeStatus() },
            title = { Text("Albums") },
            text = { Text(msg) },
            confirmButton = { TextButton(onClick = { vm.consumeStatus() }) { Text("OK") } }
        )
    }
}