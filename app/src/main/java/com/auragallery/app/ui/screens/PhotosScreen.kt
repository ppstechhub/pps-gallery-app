package com.auragallery.app.ui.screens

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import coil.decode.VideoFrameDecoder
import coil.request.ImageRequest
import com.auragallery.app.data.model.MediaFilter
import com.auragallery.app.data.model.MediaItem
import com.auragallery.app.data.model.PhotosViewMode
import com.auragallery.app.data.model.SortOrder
import com.auragallery.app.ui.state.GalleryViewModel
import java.text.SimpleDateFormat
import java.util.*
import android.graphics.Bitmap
import android.os.Build
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private val videoThumbCache = object : LruCache<Long, Bitmap>(128) {}

@Composable
private fun VideoThumbnail(item: MediaItem, context: android.content.Context) {
    val cached = remember(item.id) { videoThumbCache.get(item.id) }
    val bitmap by produceState<Bitmap?>(initialValue = cached, key1 = item.id) {
        if (value != null) return@produceState
        value = withContext(Dispatchers.IO) {
            runCatching {
                val bmp = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    context.contentResolver.loadThumbnail(item.uri, Size(480, 480), null)
                } else {
                    null
                }
                if (bmp != null) {
                    videoThumbCache.put(item.id, bmp)
                }
                bmp
            }.getOrNull()
        }
    }

    if (bitmap != null) {
        Image(
            bitmap = bitmap!!.asImageBitmap(),
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    } else {
        AsyncImage(
            model = ImageRequest.Builder(context)
                .data(item.uri)
                .decoderFactory(VideoFrameDecoder.Factory())
                .size(360)
                .crossfade(true)
                .build(),
            contentDescription = item.displayName,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
fun PhotosScreen(
    vm: GalleryViewModel,
    onOpenMedia: (MediaItem) -> Unit,
    onOpenSettings: () -> Unit,
    onDeleteItems: (List<MediaItem>) -> Unit,
    onCopyOrMove: (List<MediaItem>, Boolean) -> Unit,
    onExitAlbum: (() -> Unit)? = null
) {
    val items by vm.filteredMedia.collectAsState()
    val albums by vm.albums.collectAsState()
    val selectedBucketId by vm.selectedBucketId.collectAsState()
    val activeSmartAlbum by vm.activeSmartAlbum.collectAsState()
    val selectedIds by vm.selectedIds.collectAsState()
    val filter by vm.activeFilter.collectAsState()
    val viewMode by vm.photosViewMode.collectAsState()
    val sortOrder by vm.sortOrder.collectAsState()
    val cols by vm.gridColumns.collectAsState()
    val searchQuery by vm.searchQuery.collectAsState()
    val context = LocalContext.current
    val inSelection = selectedIds.isNotEmpty()

    var showSearch by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }
    var pinchAccumulator by remember { mutableFloatStateOf(1f) }

    val titleText = activeSmartAlbum?.name
        ?: selectedBucketId?.let { id -> albums.firstOrNull { it.bucketId == id }?.name }
        ?: "Photos"

    val pinnedAlbums = remember(albums) {
        albums.filter { it.isManualPinned || it.isAutoPinned }.take(10)
    }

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
                        TextButton(onClick = { vm.selectAll(items.map { it.id }) }) { Text("All") }
                        IconButton(onClick = { vm.shareSelected(context, items.filter { it.id in selectedIds }) }) {
                            Icon(Icons.Default.Share, "Share")
                        }
                        IconButton(onClick = { onCopyOrMove(items.filter { it.id in selectedIds }, false) }) {
                            Icon(Icons.Default.ContentCopy, "Copy")
                        }
                        IconButton(onClick = { onCopyOrMove(items.filter { it.id in selectedIds }, true) }) {
                            Icon(Icons.Default.DriveFileMove, "Move")
                        }
                        IconButton(onClick = { onDeleteItems(items.filter { it.id in selectedIds }) }) {
                            Icon(Icons.Default.Delete, "Delete")
                        }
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
                            Text(titleText)
                        }
                    },
                    navigationIcon = {
                        if ((selectedBucketId != null || activeSmartAlbum != null) && onExitAlbum != null) {
                            IconButton(onClick = onExitAlbum) {
                                Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back")
                            }
                        }
                    },
                    actions = {
                        IconButton(onClick = {
                            vm.setPhotosViewMode(
                                if (viewMode == PhotosViewMode.BY_DATE) PhotosViewMode.IMMERSIVE else PhotosViewMode.BY_DATE
                            )
                        }) {
                            Icon(
                                if (viewMode == PhotosViewMode.BY_DATE) Icons.Default.Fullscreen else Icons.Default.CalendarViewMonth,
                                "View Mode"
                            )
                        }
                        Box {
                            IconButton(onClick = { showSortMenu = true }) {
                                Icon(Icons.AutoMirrored.Filled.Sort, "Sort")
                            }
                            DropdownMenu(expanded = showSortMenu, onDismissRequest = { showSortMenu = false }) {
                                SortOrder.entries.forEach { order ->
                                    DropdownMenuItem(
                                        text = { Text(order.name.replace('_', ' ')) },
                                        onClick = { vm.setSortOrder(order); showSortMenu = false }
                                    )
                                }
                            }
                        }
                        IconButton(onClick = {
                            showSearch = !showSearch
                            if (!showSearch) vm.setSearchQuery("")
                        }) { Icon(if (showSearch) Icons.Default.Close else Icons.Default.Search, "Search") }
                        IconButton(onClick = onOpenSettings) { Icon(Icons.Default.Settings, "Settings") }
                    }
                )
            }
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .padding(padding)
                .fillMaxSize()
                .pointerInput(cols) {
                    detectTransformGestures { _, _, zoom, _ ->
                        pinchAccumulator *= zoom
                        if (pinchAccumulator > 1.25f) {
                            vm.setGridColumns(cols - 1)
                            pinchAccumulator = 1f
                        } else if (pinchAccumulator < 0.80f) {
                            vm.setGridColumns(cols + 1)
                            pinchAccumulator = 1f
                        }
                    }
                }
        ) {
            if (viewMode == PhotosViewMode.BY_DATE) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(MediaFilter.entries) { f ->
                        FilterChip(
                            selected = filter == f,
                            onClick = { vm.setFilter(f) },
                            label = { Text(f.name.replace('_', ' ').lowercase().replaceFirstChar { it.uppercase() }) }
                        )
                    }
                }
            }

            // Pinned albums strip (visible on root Photos tab in both By Date and Immersive/Grid views)
            if (pinnedAlbums.isNotEmpty() && selectedBucketId == null && activeSmartAlbum == null) {
                LazyRow(
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(pinnedAlbums, key = { "pin_${it.bucketId}" }) { album ->
                        AssistChip(
                            onClick = { vm.selectAlbum(album.bucketId) },
                            label = { Text(album.name, maxLines = 1) },
                            leadingIcon = {
                                Icon(Icons.Default.PushPin, contentDescription = null, modifier = Modifier.size(16.dp))
                            }
                        )
                    }
                }
            }

            if (items.isEmpty()) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { Text("No media found") }
            } else {
                val grouped = remember(items, viewMode, sortOrder) {
                    if (viewMode == PhotosViewMode.IMMERSIVE) {
                        listOf("All" to items)
                    } else {
                        items.groupBy { dateBucketLabel(it.dateAddedSec) }.toList()
                    }
                }

                LazyVerticalGrid(
                    columns = GridCells.Fixed(cols),
                    contentPadding = PaddingValues(if (viewMode == PhotosViewMode.IMMERSIVE) 0.dp else 2.dp),
                    horizontalArrangement = Arrangement.spacedBy(if (viewMode == PhotosViewMode.IMMERSIVE) 1.dp else 2.dp),
                    verticalArrangement = Arrangement.spacedBy(if (viewMode == PhotosViewMode.IMMERSIVE) 1.dp else 2.dp)
                ) {
                    grouped.forEach { (label, groupItems) ->
                        if (viewMode == PhotosViewMode.BY_DATE) {
                            item(span = { GridItemSpan(maxLineSpan) }, key = "hdr_$label") {
                                Text(
                                    text = label,
                                    style = MaterialTheme.typography.titleSmall,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                )
                            }
                        }
                        items(groupItems, key = { it.id }) { item ->
                            val selected = item.id in selectedIds
                            Box(
                                modifier = Modifier
                                    .aspectRatio(1f)
                                    .clip(RoundedCornerShape(if (viewMode == PhotosViewMode.IMMERSIVE) 0.dp else 4.dp))
                                    .combinedClickable(
                                        onClick = {
                                            if (inSelection) vm.toggleSelection(item.id)
                                            else onOpenMedia(item)
                                        },
                                        onLongClick = { vm.toggleSelection(item.id) }
                                    )
                            ) {
                                if (item.isVideo) {
                                    VideoThumbnail(item = item, context = context)
                                } else {
                                    AsyncImage(
                                        model = ImageRequest.Builder(context)
                                            .data(item.uri)
                                            .size(480)
                                            .crossfade(true)
                                            .build(),
                                        contentDescription = item.displayName,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier.fillMaxSize()
                                    )
                                }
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
                                    Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.3f)))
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
}

private fun dateBucketLabel(epochSec: Long): String {
    val now = Calendar.getInstance()
    val target = Calendar.getInstance().apply { timeInMillis = epochSec * 1000 }
    val sameDay = now.get(Calendar.YEAR) == target.get(Calendar.YEAR) &&
            now.get(Calendar.DAY_OF_YEAR) == target.get(Calendar.DAY_OF_YEAR)
    if (sameDay) return "Today"
    val diffDays = ((now.timeInMillis - target.timeInMillis) / 86_400_000L)
    if (diffDays == 1L) return "Yesterday"
    if (diffDays in 2..7) return "This Week"
    return SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(target.time)
}

private fun formatDuration(ms: Long): String {
    val totalSec = (ms / 1000).coerceAtLeast(0)
    val h = totalSec / 3600
    val m = (totalSec % 3600) / 60
    val s = totalSec % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%d:%02d".format(m, s)
}