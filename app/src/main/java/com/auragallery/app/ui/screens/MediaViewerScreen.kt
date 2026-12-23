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
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.media3.common.C
import androidx.media3.common.MediaItem as ExoMediaItem
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.auragallery.app.data.model.MediaItem
import com.auragallery.app.ui.state.GalleryViewModel
import kotlinx.coroutines.delay
import java.util.Locale

private data class AudioTrackOption(
    val label: String,
    val group: androidx.media3.common.Tracks.Group,
    val trackIndex: Int
)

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
    val view = LocalView.current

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

    // Hide status bar & navigation bar while viewing photos/videos; restore on exit
    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    var showChrome by remember { mutableStateOf(true) }
    var showDetails by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var chromeTick by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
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
        if (showAudioDialog) showAudioDialog = false
        else if (showDetails) showDetails = false
        else handleBack()
    }

    val current = items.getOrNull(pagerState.currentPage) ?: return
    val currentRotation = rotations[current.id] ?: 0f
    val currentScale = scales[current.id] ?: 1f
    var activePlayer by remember(current.id) { mutableStateOf<ExoPlayer?>(null) }

    LaunchedEffect(current.id, current.isVideo, showChrome, showDetails, showAudioDialog, chromeTick) {
        if (current.isVideo && showChrome && !showDetails && !showAudioDialog) {
            delay(3_000L)
            showChrome = false
        }
    }

    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(700L)
            seekFeedback = null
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
                .pointerInput(item.id, item.isVideo, boxSize) {
                    detectTapGestures(
                        onTap = {
                            showChrome = !showChrome
                            chromeTick++
                        },
                        onDoubleTap = { tapOffset ->
                            if (item.isVideo) {
                                val player = if (page == pagerState.currentPage) activePlayer else null
                                val width = boxSize.width.toFloat().coerceAtLeast(1f)
                                if (player != null) {
                                    when {
                                        tapOffset.x < width * 0.35f -> {
                                            val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                                            player.seekTo(target)
                                            seekFeedback = "-10s"
                                        }
                                        tapOffset.x > width * 0.65f -> {
                                            val maxPos = if (player.duration > 0L) player.duration else player.currentPosition + 10_000L
                                            val target = (player.currentPosition + 10_000L).coerceAtMost(maxPos)
                                            player.seekTo(target)
                                            seekFeedback = "+10s"
                                        }
                                        else -> {
                                            if (player.isPlaying) player.pause() else player.play()
                                            showChrome = true
                                        }
                                    }
                                }
                                chromeTick++
                            } else {
                                val next = when {
                                    scale < 1.5f -> 2f
                                    scale < 3.2f -> 4f
                                    else -> 1f
                                }
                                scale = next
                                if (next == 1f) offset = Offset.Zero
                                chromeTick++
                            }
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

        // Brief left/right double-tap seek indicator
        if (seekFeedback != null) {
            val isBack = seekFeedback?.startsWith("-") == true
            Surface(
                color = Color.Black.copy(alpha = 0.65f),
                shape = MaterialTheme.shapes.large,
                modifier = Modifier
                    .align(if (isBack) Alignment.CenterStart else Alignment.CenterEnd)
                    .padding(horizontal = 32.dp)
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                ) {
                    Icon(
                        imageVector = if (isBack) Icons.Default.Replay10 else Icons.Default.Forward10,
                        contentDescription = null,
                        tint = Color.White
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(seekFeedback.orEmpty(), color = Color.White, style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        // Centered video transport controls (-10s, Play/Pause, +10s)
        val playerForCenter = activePlayer
        if (current.isVideo && showChrome && playerForCenter != null) {
            VideoCenterTransport(
                player = playerForCenter,
                onInteract = { chromeTick++ },
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (showChrome) {
            TopAppBar(
                title = { Text(current.displayName, maxLines = 1, color = Color.White) },
                navigationIcon = {
                    IconButton(onClick = handleBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, "Back", tint = Color.White)
                    }
                },
                actions = {
                    val p = activePlayer
                    if (current.isVideo && p != null) {
                        VideoTracksActions(
                            player = p,
                            onOpenAudioTracks = { showAudioDialog = true; chromeTick++ },
                            onInteract = { chromeTick++ }
                        )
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
                    VideoSlimProgressBar(
                        player = player,
                        onInteract = { chromeTick++ }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(vertical = 6.dp),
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

    if (showAudioDialog && activePlayer != null) {
        AudioTrackPickerDialog(
            player = activePlayer!!,
            onDismiss = { showAudioDialog = false }
        )
    }

    if (showDetails) {
        AlertDialog(
            onDismissRequest = { showDetails = false },
            title = { Text("Details") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text("Name: ${current.displayName}")
                    Text("Type: ${current.mimeType}")
                    Text("Resolution: ${current.width} x ${current.height}")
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
                subtitleView?.setStyle(CaptionStyleCompat.DEFAULT)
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
private fun VideoCenterTransport(
    player: ExoPlayer,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    var isPlaying by remember(player) { mutableStateOf(player.isPlaying) }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }
        }
        player.addListener(listener)
        onDispose { player.removeListener(listener) }
    }

    Row(
        horizontalArrangement = Arrangement.spacedBy(28.dp),
        verticalAlignment = Alignment.CenterVertically,
        modifier = modifier
    ) {
        FilledTonalIconButton(
            onClick = {
                val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                player.seekTo(target)
                onInteract()
            },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White
            ),
            modifier = Modifier.size(56.dp)
        ) {
            Icon(Icons.Default.Replay10, contentDescription = "Back 10 seconds", modifier = Modifier.size(30.dp))
        }

        FilledIconButton(
            onClick = {
                if (player.isPlaying) player.pause() else player.play()
                isPlaying = player.isPlaying
                onInteract()
            },
            colors = IconButtonDefaults.filledIconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.72f),
                contentColor = Color.White
            ),
            modifier = Modifier.size(72.dp)
        ) {
            Icon(
                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = if (isPlaying) "Pause" else "Play",
                modifier = Modifier.size(40.dp)
            )
        }

        FilledTonalIconButton(
            onClick = {
                val maxPos = if (player.duration > 0L) player.duration else player.currentPosition + 10_000L
                val target = (player.currentPosition + 10_000L).coerceAtMost(maxPos)
                player.seekTo(target