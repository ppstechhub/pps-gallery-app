package com.auragallery.app.ui.screens

import android.app.Activity
import android.content.pm.ActivityInfo
import android.os.SystemClock
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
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
import androidx.compose.ui.text.style.TextAlign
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
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.CaptionStyleCompat
import androidx.media3.ui.PlayerView
import coil.compose.AsyncImage
import com.auragallery.app.data.model.MediaItem
import com.auragallery.app.ui.state.GalleryViewModel
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import java.util.Locale

private data class AudioTrackOption(
    val label: String,
    val group: Tracks.Group,
    val trackIndex: Int
)

private enum class VideoFitMode(val label: String, val resizeMode: Int) {
    FIT("Fit", AspectRatioFrameLayout.RESIZE_MODE_FIT),
    FILL("Fill", AspectRatioFrameLayout.RESIZE_MODE_ZOOM),
    STRETCH("Stretch", AspectRatioFrameLayout.RESIZE_MODE_FILL)
}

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

    DisposableEffect(activity, view) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.apply {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }
        onDispose {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            window?.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    var showChrome by remember { mutableStateOf(true) }
    var isPlayerLocked by remember { mutableStateOf(false) }
    var showDetails by remember { mutableStateOf(false) }
    var showAudioDialog by remember { mutableStateOf(false) }
    var isScrubbingVideo by remember { mutableStateOf(false) }
    var chromeTick by remember { mutableIntStateOf(0) }
    var seekFeedback by remember { mutableStateOf<String?>(null) }
    var videoFitMode by remember { mutableStateOf(VideoFitMode.FIT) }
    var loopVideo by remember { mutableStateOf(false) }
    val scales = remember { mutableStateMapOf<Long, Float>() }

    val handleBack: () -> Unit = {
        if (isPlayerLocked) {
            isPlayerLocked = false
            showChrome = true
            chromeTick++
        } else if (isLandscapeView) {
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
    val currentScale = scales[current.id] ?: 1f
    var activePlayer by remember(current.id) { mutableStateOf<ExoPlayer?>(null) }

    // Keep screen awake only while a video is actively playing
    LaunchedEffect(current.id, current.isVideo, activePlayer) {
        val window = activity?.window ?: return@LaunchedEffect
        val player = activePlayer
        if (!current.isVideo || player == null) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            return@LaunchedEffect
        }

        fun syncKeepScreenOn(playing: Boolean) {
            if (playing) {
                window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            } else {
                window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
            }
        }

        syncKeepScreenOn(player.isPlaying)
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                syncKeepScreenOn(isPlaying)
            }
        }
        player.addListener(listener)
        try {
            awaitCancellation()
        } finally {
            player.removeListener(listener)
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
    }

    // Auto-hide controls (and the locked Unlock chip) after 3s unless scrubbing or in a dialog
    LaunchedEffect(
        current.id,
        current.isVideo,
        showChrome,
        isPlayerLocked,
        showDetails,
        showAudioDialog,
        isScrubbingVideo,
        chromeTick
    ) {
        if (
            current.isVideo &&
            showChrome &&
            !showDetails &&
            !showAudioDialog &&
            !isScrubbingVideo
        ) {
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
            userScrollEnabled = !isPlayerLocked && currentScale <= 1.02f,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            var scale by remember(item.id) { mutableFloatStateOf(1f) }
            var offset by remember(item.id) { mutableStateOf(Offset.Zero) }
            var boxSize by remember(item.id) { mutableStateOf(IntSize.Zero) }

            LaunchedEffect(scale) { scales[item.id] = scale }

            val transformModifier = Modifier
                .fillMaxSize()
                .pointerInput(item.id, item.isVideo, isPlayerLocked, boxSize) {
                    detectTapGestures(
                        onTap = {
                            if (isPlayerLocked) {
                                showChrome = true
                                chromeTick++
                            } else {
                                showChrome = !showChrome
                                chromeTick++
                            }
                        },
                        onDoubleTap = { tapOffset ->
                            if (isPlayerLocked) return@detectTapGestures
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
                .pointerInput(item.id, isPlayerLocked, boxSize) {
                    detectTransformGestures(panZoomLock = false) { _, pan, zoom, _ ->
                        if (isPlayerLocked) return@detectTransformGestures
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
                    translationY = offset.y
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
                        resizeMode = videoFitMode.resizeMode,
                        loopEnabled = loopVideo,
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

        if (seekFeedback != null && !isPlayerLocked) {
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

        // Floating Unlock button when player controls are locked (auto-hides after 3s)
        if (current.isVideo && isPlayerLocked && showChrome) {
            FilledTonalButton(
                onClick = {
                    isPlayerLocked = false
                    showChrome = true
                    chromeTick++
                },
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = Color.Black.copy(alpha = 0.72f),
                    contentColor = Color.White
                ),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(16.dp)
            ) {
                Icon(Icons.Default.LockOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Unlock")
            }
        }

        val playerForCenter = activePlayer
        if (current.isVideo && showChrome && !isPlayerLocked && playerForCenter != null) {
            VideoCenterTransport(
                player = playerForCenter,
                onInteract = { chromeTick++ },
                modifier = Modifier.align(Alignment.Center)
            )
        }

        if (showChrome && !isPlayerLocked) {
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
                            loopEnabled = loopVideo,
                            fitMode = videoFitMode,
                            onToggleLoop = {
                                loopVideo = !loopVideo
                                p.repeatMode = if (loopVideo) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
                                chromeTick++
                            },
                            onCycleFitMode = {
                                videoFitMode = when (videoFitMode) {
                                    VideoFitMode.FIT -> VideoFitMode.FILL
                                    VideoFitMode.FILL -> VideoFitMode.STRETCH
                                    VideoFitMode.STRETCH -> VideoFitMode.FIT
                                }
                                chromeTick++
                            },
                            onOpenAudioTracks = { showAudioDialog = true; chromeTick++ },
                            onLockToggle = {
                                isPlayerLocked = true
                                showChrome = true
                                chromeTick++
                            },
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
                    .navigationBarsPadding()
            ) {
                val player = activePlayer
                if (current.isVideo && player != null) {
                    VideoSlimProgressBar(
                        player = player,
                        onScrubStateChange = { scrubbing ->
                            isScrubbingVideo = scrubbing
                            chromeTick++
                        },
                        onInteract = { chromeTick++ }
                    )
                }
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.55f))
                        .padding(vertical = 4.dp),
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
    resizeMode: Int,
    loopEnabled: Boolean,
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
    var playerViewRef by remember { mutableStateOf<PlayerView?>(null) }

    LaunchedEffect(loopEnabled, player) {
        player.repeatMode = if (loopEnabled) Player.REPEAT_MODE_ONE else Player.REPEAT_MODE_OFF
    }

    LaunchedEffect(resizeMode, playerViewRef) {
        playerViewRef?.resizeMode = resizeMode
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
            playerViewRef = null
            onPlayerReady(null)
            player.release()
        }
    }

    AndroidView(
        factory = {
            PlayerView(it).apply {
                this.player = player
                useController = false
                this.resizeMode = resizeMode
                subtitleView?.setStyle(CaptionStyleCompat.DEFAULT)
                layoutParams = FrameLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.MATCH_PARENT
                )
                playerViewRef = this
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
                player.seekTo(target)
                onInteract()
            },
            colors = IconButtonDefaults.filledTonalIconButtonColors(
                containerColor = Color.Black.copy(alpha = 0.65f),
                contentColor = Color.White
            ),
            modifier = Modifier.size(56.dp)
        ) {
            Icon(Icons.Default.Forward10, contentDescription = "Forward 10 seconds", modifier = Modifier.size(30.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VideoSlimProgressBar(
    player: ExoPlayer,
    onScrubStateChange: (Boolean) -> Unit,
    onInteract: () -> Unit,
    modifier: Modifier = Modifier
) {
    var positionMs by remember(player) { mutableLongStateOf(player.currentPosition.coerceAtLeast(0L)) }
    var durationMs by remember(player) { mutableLongStateOf(player.duration.coerceAtLeast(0L)) }
    var isScrubbing by remember { mutableStateOf(false) }
    var resumeAfterScrub by remember { mutableStateOf(false) }
    var lastSeekWallMs by remember { mutableLongStateOf(0L) }
    var scrubMs by remember { mutableLongStateOf(0L) }
    var speed by remember(player) { mutableFloatStateOf(player.playbackParameters.speed) }
    var isMuted by remember(player) { mutableStateOf(player.volume == 0f) }

    val trackHeight by animateDpAsState(
        targetValue = if (isScrubbing) 6.dp else 3.dp,
        label = "seekTrackHeight"
    )
    val thumbSize by animateDpAsState(
        targetValue = if (isScrubbing) 16.dp else 10.dp,
        label = "seekThumbSize"
    )

    val timerMinWidth = if (durationMs >= 3_600_000L) 58.dp else 44.dp

    LaunchedEffect(player, isScrubbing) {
        while (true) {
            if (!isScrubbing) {
                positionMs = player.currentPosition.coerceAtLeast(0L)
            }
            if (player.duration > 0L) durationMs = player.duration
            delay(250L)
        }
    }

    DisposableEffect(player) {
        onDispose {
            if (isScrubbing && resumeAfterScrub) {
                player.play()
            }
        }
    }

    Column(
        modifier = modifier
            .fillMaxWidth()
            .background(Color.Black.copy(alpha = 0.72f))
            .padding(start = 12.dp, end = 12.dp, top = 8.dp, bottom = 0.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(24.dp)
        ) {
            Text(
                text = formatPlayerTime(if (isScrubbing) scrubMs else positionMs),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.End,
                modifier = Modifier.widthIn(min = timerMinWidth)
            )
            val fraction = if (durationMs > 0L) {
                ((if (isScrubbing) scrubMs else positionMs).toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
            } else 0f

            Slider(
                value = fraction,
                onValueChange = { frac ->
                    if (!isScrubbing) {
                        isScrubbing = true
                        resumeAfterScrub = player.isPlaying || player.playWhenReady
                        player.pause()
                        onScrubStateChange(true)
                    }
                    scrubMs = (frac * durationMs).toLong()
                    positionMs = scrubMs
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastSeekWallMs >= 90L) {
                        lastSeekWallMs = now
                        player.seekTo(scrubMs)
                    }
                    onInteract()
                },
                onValueChangeFinished = {
                    player.seekTo(scrubMs)
                    positionMs = scrubMs
                    val shouldResume = resumeAfterScrub
                    isScrubbing = false
                    resumeAfterScrub = false
                    lastSeekWallMs = 0L
                    onScrubStateChange(false)
                    if (shouldResume) {
                        player.play()
                    }
                    onInteract()
                },
                thumb = {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier.size(24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .size(thumbSize)
                                .background(Color.White, CircleShape)
                        )
                    }
                },
                track = { sliderState ->
                    Box(
                        contentAlignment = Alignment.CenterStart,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(24.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(trackHeight)
                                .background(Color.White.copy(alpha = 0.30f), CircleShape)
                        )
                        Box(
                            modifier = Modifier
                                .fillMaxWidth(sliderState.value.coerceIn(0f, 1f))
                                .height(trackHeight)
                                .background(Color.White, CircleShape)
                        )
                    }
                },
                modifier = Modifier.weight(1f).padding(horizontal = 6.dp).height(24.dp)
            )
            Text(
                text = formatPlayerTime(durationMs),
                color = Color.White,
                style = MaterialTheme.typography.labelSmall,
                textAlign = TextAlign.Start,
                modifier = Modifier.widthIn(min = timerMinWidth)
            )
        }

        Row(
            horizontalArrangement = Arrangement.End,
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.fillMaxWidth().height(30.dp)
        ) {
            if (isScrubbing) {
                Text(
                    text = "Paused • Seeking",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.weight(1f)
                )
            }

            TextButton(
                onClick = {
                    speed = when (speed) {
                        1f -> 1.25f
                        1.25f -> 1.5f
                        1.5f -> 2f
                        else -> 1f
                    }
                    player.setPlaybackSpeed(speed)
                    onInteract()
                },
                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp)
            ) {
                Text("${speed}x", color = Color.White, style = MaterialTheme.typography.labelMedium)
            }

            IconButton(
                onClick = {
                    isMuted = !isMuted
                    player.volume = if (isMuted) 0f else 1f
                    onInteract()
                },
                modifier = Modifier.size(30.dp)
            ) {
                Icon(
                    imageVector = if (isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                    contentDescription = if (isMuted) "Unmute" else "Mute",
                    tint = Color.White
                )
            }
        }
    }
}

@Composable
private fun VideoTracksActions(
    player: ExoPlayer,
    loopEnabled: Boolean,
    fitMode: VideoFitMode,
    onToggleLoop: () -> Unit,
    onCycleFitMode: () -> Unit,
    onOpenAudioTracks: () -> Unit,
    onLockToggle: () -> Unit,
    onInteract: () -> Unit
) {
    var captionsEnabled by remember(player) {
        mutableStateOf(!player.trackSelectionParameters.disabledTrackTypes.contains(C.TRACK_TYPE_TEXT))
    }

    IconButton(onClick = onLockToggle) {
        Icon(
            imageVector = Icons.Default.Lock,
            contentDescription = "Lock Player",
            tint = Color.White
        )
    }

    IconButton(onClick = onToggleLoop) {
        Icon(
            imageVector = Icons.Default.Repeat,
            contentDescription = if (loopEnabled) "Loop On" else "Loop Off",
            tint = if (loopEnabled) MaterialTheme.colorScheme.primary else Color.White
        )
    }

    TextButton(
        onClick = onCycleFitMode,
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 0.dp)
    ) {
        Text(fitMode.label, color = Color.White, style = MaterialTheme.typography.labelMedium)
    }

    IconButton(onClick = {
        val nextEnabled = !captionsEnabled
        captionsEnabled = nextEnabled
        player.trackSelectionParameters = player.trackSelectionParameters
            .buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_TEXT, !nextEnabled)
            .build()
        onInteract()
    }) {
        Icon(
            imageVector = if (captionsEnabled) Icons.Default.ClosedCaption else Icons.Default.ClosedCaptionOff,
            contentDescription = if (captionsEnabled) "Captions On" else "Captions Off",
            tint = if (captionsEnabled) MaterialTheme.colorScheme.primary else Color.White
        )
    }

    IconButton(onClick = onOpenAudioTracks) {
        Icon(
            imageVector = Icons.Default.Audiotrack,
            contentDescription = "Audio Tracks",
            tint = Color.White
        )
    }
}

@Composable
private fun AudioTrackPickerDialog(
    player: ExoPlayer,
    onDismiss: () -> Unit
) {
    val audioOptions = remember(player) {
        val list = mutableListOf<AudioTrackOption>()
        player.currentTracks.groups.forEach { group ->
            if (group.type == C.TRACK_TYPE_AUDIO) {
                for (i in 0 until group.length) {
                    val fmt = group.getTrackFormat(i)
                    val lang = fmt.language ?: "und"
                    val label = fmt.label ?: Locale.forLanguageTag(lang).displayLanguage.ifBlank { lang }
                    val ch = if (fmt.channelCount > 0) " (${fmt.channelCount}ch)" else ""
                    list.add(AudioTrackOption("$label$ch", group, i))
                }
            }
        }
        list
    }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Audio Track") },
        text = {
            if (audioOptions.isEmpty()) {
                Text("Default audio track")
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    audioOptions.forEach { opt ->
                        val selected = opt.group.isTrackSelected(opt.trackIndex)
                        TextButton(
                            onClick = {
                                player.trackSelectionParameters = player.trackSelectionParameters
                                    .buildUpon()
                                    .setOverrideForType(
                                        TrackSelectionOverride(opt.group.mediaTrackGroup, listOf(opt.trackIndex))
                                    )
                                    .build()
                                onDismiss()
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(opt.label)
                                if (selected) {
                                    Icon(Icons.Default.Check, contentDescription = null)
                                }
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Close") }
        }
    )
}

private fun formatPlayerTime(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", h, m, s)
    } else {
        String.format(Locale.US, "%02d:%02d", m, s)
    }
}
