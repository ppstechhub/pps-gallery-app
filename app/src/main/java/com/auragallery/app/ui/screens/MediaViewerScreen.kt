package com.auragallery.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.RotateRight
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.auragallery.app.data.model.MediaItem
import com.auragallery.app.ui.state.GalleryViewModel
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MediaViewerScreen(
    vm: GalleryViewModel,
    items: List<MediaItem>,
    initialIndex: Int,
    onBack: () -> Unit,
    onDelete: (MediaItem) -> Unit
) {
    val pagerState = rememberPagerState(
        initialPage = initialIndex.coerceIn(0, (items.size - 1).coerceAtLeast(0))
    ) { items.size }
    val favs by vm.favoriteIds.collectAsState()
    val context = LocalContext.current

    val activity = context as? Activity
    var isLandscapeView by remember { mutableStateOf(false) }

    fun setViewerLandscape(landscape: Boolean) {
        isLandscapeView = landscape
        activity?.requestedOrientation = if (landscape) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    var showChrome by remember { mutableStateOf(true) }
    var showDetails by remember { mutableStateOf(false) }
    var chromeTick by remember { mutableIntStateOf(0) }
    val rotations = remember { mutableStateMapOf<Long, Float>() }
    val scales = remember { mutableStateMapOf<Long, Float>() }

    val handleBack: () -> Unit = {
        if (isLandscapeView) {
            setViewerLandscape(false)
        } else {
            onBack()
        }
    }

    BackHandler {
        if (showDetails) showDetails = false else handleBack()
    }

    val current = items.getOrNull(pagerState.currentPage) ?: return
    val currentRotation = rotations[current.id] ?: 0f
    val currentScale = scales[current.id] ?: 1f
    var activePlayer by remember(current.id) { mutableStateOf<ExoPlayer?>(null) }

    LaunchedEffect(current.id, current.isVideo, showChrome, showDetails, chromeTick) {
        if (current.isVideo && showChrome && !showDetails) {
            delay(3_000L)
            showChrome = false
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = currentScale <= 1.02f,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            val pageRotation = rotations[item.id] ?: 0f
            var scale by remember(item.id) { mutableFloatStateOf(1f) }
            var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
            var boxSize by remember(item.id) { mutableStateOf(IntSize.Zero) }

            LaunchedEffect(scale) { scales[item.id] = scale }

            val transformModifier = Modifier
                .fillMaxSize()
                .pointerInput(item.id) {
                    detectTapGestures(
                        onTap = {
                            showChrome = !showChrome
                            chromeTick++
                        },
                        onDoubleTap = {
                            val next = when {
                                scale < 1.5f -> 2f
                                scale < 3.2f -> 4f
                                else -> 1f
                            }
                            scale = next
                            if (next == 1f) offset = Offset.Zero
                            chromeTick++
                        }
                    )
                }
                .pointerInput(item.id, boxSize) {
                    detectTransformGestures(panZoomLock = false) { _, pan, zoom, _ ->
                        val nextScale = (scale * zoom).coerceIn(1f, 6f)
                        scale = nextScale
                        if (nextScale <= 1.02f) {
                            offset = Offset.Zero
                        } else {
                            val maxX = ((boxSize.width * (nextScale - 1f)) / 2f).coerceAtLeast(600f)
                            val maxY = ((boxSize.height * (nextScale - 1f)) / 2f).coerceAtLeast(600f)
                            offset = Offset(
                                x = (offset.x + pan.x * nextScale).coerceIn(-maxX, maxX),
                                y = (offset.y + pan.y * nextScale).coerceIn(-maxY, maxY)
                            )
                        }
                        chromeTick++
                    }
                }
                .graphicsLayer(
                    scaleX = scale,
                    scaleY = scale,
                    translationX = offset.x,
                    translationY = offset.y,
                    rotationZ = pageRotation
                )

            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .onSizeChanged { boxSize = it }
            ) {
                if (item.isVideo) {
                    VideoPlayerPage(
                        uriString = item.uri.toString(),
                        isActive = page == pagerState.currentPage,
                        modifier = transformModifier,
                        onPlayerReady = { player ->
                            if (page == pagerState.currentPage) {
                                activePlayer = player
                            }
                        }
                    )
                } else {
                    AsyncImage(
                        model = item.uri,
                        contentDescription = item.displayName,
                        contentScale = ContentScale.Fit,
                        modifier = transformModifier
                    )
                }
            }
        }

        if (showChrome) {
            TopAppBar(
                title = { Text(current.displayName, maxLines = 1, color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Color.Black.copy(alpha = 0.55f)),
                modifier = Modifier.align(Alignment.TopCenter)
            )

            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
            ) {
                val player = activePlayer
                if (current.isVideo && player != null) {
                    VideoTransportControls(
                        player = player,
                        onInteract = { chromeTick++ }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceEvenly
                ) {
                    IconButton(onClick = { vm.toggleFavorite(current.id); chromeTick++ }) {
                        Icon(
                            if (current.id in favs) Icons.Default.Favorite else Icons.Default.FavoriteBorder,
                            "Favorite",
                            tint = if (current.id in favs) Color(0xFFFF4D6D) else Color.White
                        )
                    }
                    IconButton(onClick = {
                        rotations[current.id] = (currentRotation + 90f) % 360f
                        chromeTick++
                    }) {
                        Icon(Icons.AutoMirrored.Filled.RotateRight, "Rotate", tint = Color.White)
                    }
                    IconButton(onClick = {
                        setViewerLandscape(!isLandscapeView)
                        chromeTick++
                    }) {
                        Icon(
                            imageVector = Icons.Default.ScreenRotation,
                            contentDescription = if (isLandscapeView) "Switch to Portrait" else "Switch to Landscape",
                            tint = if (isLandscapeView) MaterialTheme.colorScheme.primary else Color.White
                        )
                    }
                    IconButton(onClick = { vm.shareSelected(context, listOf(current)) }) {
                        Icon(Icons.Default.Share, "Share", tint = Color.White)
                    }
                    IconButton(onClick = { showDetails = true }) {
                        Icon(Icons.Default.Info, "Details", tint = Color.White)
                    }
                    IconButton(onClick = { onDelete(current) }) {
                        Icon(Icons.Default.Delete, "Delete", tint = Color.White)
                    }
                }
            }
        }
    }

    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Name: ${current.displayName}")
                    Text("Type: ${current.mimeType}")
                    Text("Resolution: ${current.width} x${current.height}")
                    Text("Size: ${current.sizeBytes / 1024} KB")
                    Text("Album: ${current.bucketName}")
                    Text("Path: ${current.relativePath}")
                }
            },
            confirmButton = { TextButton(onClick = { showDetails = false }) { Text("Close") } }
        )
    }
}

@Composable
private fun VideoPlayerPage(
    uriString: String,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onPlayerReady: (ExoPlayer?) -> Unit
) {
    val context = LocalContext.current
    val player = remember(uriString) {
        ExoPlayer.Builder(context).build().apply {
            setMediaItem(ExoMediaItem.fromUri(uriString))
            prepare()
        }
    }

    LaunchedEffect(isActive, player) {
        player.playWhenReady = isActive
        if (isActive) {
            onPlayerReady(player)
        } else {
            onPlayerReady(null)
        }
    }

    DisposableEffect(player) {
        onDispose {
            onPlayerReady(null)
            player.release()
        }
    }

    AndroidView(
        factory = {
            PlayerView(it).apply {
                this.player = player
                useController = false
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
            }
        },
        modifier = modifier
    )
}

@Composable
private fun VideoTransportControls(
    player: ExoPlayer,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }
    var positionMs by remember(player) { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var durationMs by remember(player) { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var isScrubbing by remember { mutableStateOf(false) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
    var isMuted by remember(player) { mutableStateOf(player.volume == 0f) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                if (player.duration > 0) durationMs = player.duration
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    LaunchedEffect(player, isScrubbing) {
        while (true) {
            if (!isScrubbing) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
            }
            if (player.duration > 0) durationMs = player.duration
            isPlaying = player.isPlaying
            delay(250L)
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(horizontal = 12.dp, vertical = 8.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            Text(
                text = formatPlayerTime(if (isScrubbing) scrubMs else positionMs),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
            Slider(
                value = if (durationMs > 0L) {
                    ((if (isScrubbing) scrubMs else positionMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                } else 0f,
                onValueChange = { frac ->
                    isScrubbing = true
                    scrubMs = (frac * durationMs).toLong()
                    onInteract()
                },
                onValueChangeFinished = {
                    player.seekTo(scrubMs)
                    positionMs = scrubMs
                    isScrubbing = false
                    onInteract()
                },
                modifier = Modifier.weight(1f).padding(horizontal = 8.dp)
            )
            Text(
                text = formatPlayerTime(durationMs),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium
            )
        }

        Row(
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth()
        ) {
            IconButton(onClick = {
                val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                player.seekTo(target)
                positionMs = target
                onInteract()
            }) {
                Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds", tint = Color.White)
            }

            FilledIconButton(onClick = {
                if (player.isPlaying) player.pause() else player.play()
                isPlaying = player.isPlaying
                onInteract()
            }) {
                Icon(
                    imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                    contentDescription = if (isPlaying) "Pause" else "Play"
                )
            }

            IconButton(onClick = {
                val maxPos = if (durationMs > 0L) durationMs else player.currentPosition + 10_000L
                val target = (player.currentPosition + 10_000L).coerceAtMost(maxPos)
                player.seekTo(target)
                positionMs = target
                onInteract()
            }) {
                Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", tint = Color.White)
            }

            TextButton(onClick = {
                speed = when (speed) {
                    1f -> 1.25f
                    1.25f -> 1.5f
                    1.5f -> 2f
                    else -> 1f
                }
                player.setPlaybackSpeed(speed)
                onInteract()
            }) {
                Text("${speed}x", color = Color.White)
            }

            IconButton(onClick = {
                isMuted = !isMuted
                player.volume = if (isMuted) 0f else 1f
                onInteract()
            }) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (isMuted) "Unmute" else "Mute",
                    tint = Color.White
                )
            }
        }
    }
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}