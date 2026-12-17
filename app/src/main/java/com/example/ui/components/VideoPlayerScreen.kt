package com.example.ui.components

import android.content.pm.ActivityInfo
import android.net.Uri
import android.view.ViewGroup
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.FullscreenExit
import androidx.compose.material.icons.filled.HighQuality
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.example.auth.findActivity
import com.example.data.SecurityUtils
import com.example.data.VideoAsset
import com.example.data.VideoResolution
import com.example.data.VideoSourceType
import com.example.media.AdaptiveBitrateController
import com.example.ui.theme.CinemaBorder
import com.example.ui.theme.CinemaElevated
import com.example.ui.theme.CinemaSlate
import com.example.ui.theme.CrimsonAlert
import com.example.ui.theme.ElectricCyan
import com.example.ui.theme.EmeraldReady
import com.example.ui.theme.ObsidianBlack
import com.example.ui.theme.StudioAmber
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale

@androidx.annotation.OptIn(UnstableApi::class)
@kotlin.OptIn(ExperimentalLayoutApi::class)
@Composable
fun VideoPlayerScreen(
    video: VideoAsset,
    isOwner: Boolean,
    canDownload: Boolean = isOwner || video.allowDownload,
    resolvePlayableUri: (VideoAsset, VideoResolution) -> Uri?,
    prepareLocalResolution: suspend (VideoAsset, VideoResolution, (Int) -> Unit) -> Uri?,
    onResolutionSwitched: (String) -> Unit = {},
    onDownloadClick: ((VideoResolution) -> Unit)? = null,
    onOpenShareSettings: (() -> Unit)?,
    onClose: () -> Unit
) {
    val context = LocalContext.current
    val activity = remember(context) { context.findActivity() }
    val scope = rememberCoroutineScope()

    val abrController = remember(context) { AdaptiveBitrateController(context) }
    val trackSelector = remember(abrController) { abrController.createAbrTrackSelector() }

    val player = remember(video.id) {
        ExoPlayer.Builder(context)
            .setTrackSelector(trackSelector)
            .build()
    }

    var isAutoAbr by remember(video.id) { mutableStateOf(true) }
    val abrCandidates = remember(video.id, video.variants) {
        video.readyResolutions().ifEmpty { VideoResolution.entries }
    }
    var activeResolution by remember(video.id) {
        mutableStateOf(
            abrController.pickOptimalResolution(
                availableResolutions = abrCandidates,
                estimatedBandwidthKbps = abrController.estimateDownstreamBandwidthKbps(),
                stallCount = 0
            )
        )
    }
    var bandwidthKbps by remember(video.id) {
        mutableIntStateOf(abrController.estimateDownstreamBandwidthKbps())
    }
    var stallCount by remember(video.id) { mutableIntStateOf(0) }

    var isPlaying by remember { mutableStateOf(false) }
    var isBuffering by remember { mutableStateOf(true) }
    var playbackError by remember { mutableStateOf<String?>(null) }

    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var totalDurationMs by remember { mutableLongStateOf(video.durationMs.coerceAtLeast(0L)) }
    var isSeeking by remember { mutableStateOf(false) }
    var seekFraction by remember { mutableFloatStateOf(0f) }

    var showControls by remember { mutableStateOf(true) }
    var showQualityMenu by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isLandscape by remember { mutableStateOf(false) }

    var isPreparingResolution by remember { mutableStateOf(false) }
    var preparingResolutionLabel by remember { mutableStateOf("") }
    var preparingPercent by remember { mutableIntStateOf(0) }
    var currentLoadedUri by remember(video.id) { mutableStateOf<Uri?>(null) }

    fun switchPlayerMediaUri(targetUri: Uri) {
        if (currentLoadedUri == targetUri) return
        val resumePos = player.currentPosition.coerceAtLeast(0L)
        val shouldPlay = player.playWhenReady || isPlaying
        currentLoadedUri = targetUri
        playbackError = null
        player.setMediaItem(MediaItem.fromUri(targetUri))
        player.prepare()
        if (resumePos > 0L) {
            player.seekTo(resumePos)
        }
        player.playWhenReady = shouldPlay
    }

    fun selectManualResolution(resolution: VideoResolution) {
        showQualityMenu = false
        isAutoAbr = false
        activeResolution = resolution
        onResolutionSwitched(resolution.label)
        if (video.parsedSourceType == VideoSourceType.REMOTE_STREAM) {
            abrController.applyTrackSelectorCap(trackSelector, resolution)
            val remoteUri = resolvePlayableUri(video, resolution)
            if (remoteUri != null) {
                switchPlayerMediaUri(remoteUri)
            }
        } else {
            scope.launch {
                isPreparingResolution = true
                preparingResolutionLabel = resolution.label
                preparingPercent = 0
                val uri = try {
                    prepareLocalResolution(video, resolution) { pct ->
                        preparingPercent = pct
                    }
                } catch (_: Exception) {
                    resolvePlayableUri(video, resolution)
                } finally {
                    isPreparingResolution = false
                }
                if (uri != null) {
                    switchPlayerMediaUri(uri)
                } else {
                    playbackError = "ไม่พบไฟล์วิดีโอสำหรับความละเอียด ${resolution.label}"
                }
            }
        }
    }

    fun selectAutoAbr() {
        showQualityMenu = false
        isAutoAbr = true
        onResolutionSwitched("AUTO_ABR")
        val estKbps = abrController.estimateDownstreamBandwidthKbps()
        bandwidthKbps = estKbps
        val picked = abrController.pickOptimalResolution(
            availableResolutions = abrCandidates,
            estimatedBandwidthKbps = estKbps,
            stallCount = stallCount
        )
        activeResolution = picked
        if (video.parsedSourceType == VideoSourceType.REMOTE_STREAM) {
            abrController.applyTrackSelectorCap(trackSelector, null)
        }
        val uri = resolvePlayableUri(video, picked)
        if (uri != null) {
            switchPlayerMediaUri(uri)
        }
    }

    BackHandler {
        onClose()
    }

    DisposableEffect(player) {
        val listener = object : Player.Listener {
            override fun onIsPlayingChanged(playing: Boolean) {
                isPlaying = playing
            }

            override fun onPlaybackStateChanged(playbackState: Int) {
                isBuffering = playbackState == Player.STATE_BUFFERING
                if (playbackState == Player.STATE_BUFFERING && currentLoadedUri != null) {
                    stallCount += 1
                }
                if (playbackState == Player.STATE_READY && player.duration > 0L) {
                    totalDurationMs = player.duration
                }
            }

            override fun onPlayerError(error: PlaybackException) {
                isBuffering = false
                playbackError = "ไม่สามารถเล่นวิดีโอได้ (${error.errorCodeName})"
            }
        }
        player.addListener(listener)

        val initialUri = resolvePlayableUri(video, activeResolution)
        if (initialUri != null) {
            currentLoadedUri = initialUri
            player.setMediaItem(MediaItem.fromUri(initialUri))
            player.prepare()
            player.playWhenReady = true
        } else {
            isBuffering = false
            playbackError = "ไม่พบแหล่งไฟล์วิดีโอสำหรับสตรีม"
        }

        onDispose {
            player.removeListener(listener)
            player.release()
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
    }

    // Periodic progress & ABR telemetry monitor
    LaunchedEffect(player, isAutoAbr) {
        var tick = 0
        while (true) {
            if (!isSeeking && player.duration > 0L) {
                currentPositionMs = player.currentPosition.coerceAtLeast(0L)
                totalDurationMs = player.duration.coerceAtLeast(0L)
            }
            if (tick % 10 == 0) {
                val est = abrController.estimateDownstreamBandwidthKbps()
                bandwidthKbps = est
                if (isAutoAbr) {
                    val optimal = abrController.pickOptimalResolution(
                        availableResolutions = abrCandidates,
                        estimatedBandwidthKbps = est,
                        stallCount = stallCount
                    )
                    if (optimal != activeResolution) {
                        activeResolution = optimal
                        if (video.parsedSourceType == VideoSourceType.LOCAL_VAULT) {
                            val candidate = resolvePlayableUri(video, optimal)
                            if (candidate != null && candidate != currentLoadedUri) {
                                switchPlayerMediaUri(candidate)
                            }
                        }
                    }
                }
            }
            tick += 1
            delay(300L)
        }
    }

    // Auto-hide controls while playing
    LaunchedEffect(showControls, isPlaying, showQualityMenu, isPreparingResolution) {
        if (showControls && isPlaying && !showQualityMenu && !isPreparingResolution) {
            delay(4000L)
            showControls = false
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ObsidianBlack)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null
            ) {
                showControls = !showControls
                if (!showControls) showQualityMenu = false
            }
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    this.player = player
                    useController = false
                    resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                    layoutParams = FrameLayout.LayoutParams(
                        ViewGroup.LayoutParams.MATCH_PARENT,
                        ViewGroup.LayoutParams.MATCH_PARENT
                    )
                }
            },
            update = { view ->
                if (view.player !== player) {
                    view.player = player
                }
            },
            modifier = Modifier.fillMaxSize()
        )

        AnimatedVisibility(
            visible = showControls || isBuffering || playbackError != null || isPreparingResolution,
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            colors = listOf(
                                ObsidianBlack.copy(alpha = 0.8f),
                                Color.Transparent,
                                ObsidianBlack.copy(alpha = 0.88f)
                            )
                        )
                    )
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                // Top Bar
                Row(
                    modifier = Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = onClose,
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_back_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "ปิดตัวเล่นวิดีโอ",
                            tint = Color.White
                        )
                    }
                    Column(modifier = Modifier.weight(1f).padding(horizontal = 6.dp)) {
                        Text(
                            text = video.title,
                            style = MaterialTheme.typography.titleMedium,
                            color = Color.White,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        val mbps = String.format(Locale.US, "%.1f Mbps", bandwidthKbps / 1000.0)
                        val abrBadgeText = if (isAutoAbr) {
                            "ABR อัตโนมัติ • ${activeResolution.label} • $mbps"
                        } else {
                            "เลือกความคมชัด ${activeResolution.label} • $mbps"
                        }
                        Text(
                            text = abrBadgeText,
                            style = MaterialTheme.typography.labelSmall,
                            color = ElectricCyan,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (canDownload && onDownloadClick != null) {
                        IconButton(
                            onClick = { onDownloadClick(activeResolution) },
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("player_download_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Download,
                                contentDescription = "ดาวน์โหลดวิดีโอ",
                                tint = EmeraldReady
                            )
                        }
                    } else if (!canDownload) {
                        Surface(
                            color = StudioAmber.copy(alpha = 0.16f),
                            shape = RoundedCornerShape(8.dp),
                            border = BorderStroke(1.dp, StudioAmber.copy(alpha = 0.45f)),
                            modifier = Modifier.padding(end = 4.dp)
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Lock,
                                    contentDescription = "ดูอย่างเดียว",
                                    tint = StudioAmber,
                                    modifier = Modifier.size(12.dp)
                                )
                                Spacer(Modifier.width(4.dp))
                                Text(
                                    text = "ดูอย่างเดียว",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = StudioAmber
                                )
                            }
                        }
                    }
                    if (isOwner && onOpenShareSettings != null) {
                        IconButton(
                            onClick = onOpenShareSettings,
                            modifier = Modifier
                                .size(48.dp)
                                .testTag("player_share_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Share,
                                contentDescription = "จัดการสิทธิ์และแชร์",
                                tint = ElectricCyan
                            )
                        }
                    }
                    IconButton(
                        onClick = {
                            val nextLandscape = !isLandscape
                            isLandscape = nextLandscape
                            activity?.requestedOrientation = if (nextLandscape) {
                                ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                            } else {
                                ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
                            }
                        },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("player_fullscreen_button")
                    ) {
                        Icon(
                            imageVector = if (isLandscape) Icons.Filled.FullscreenExit else Icons.Filled.Fullscreen,
                            contentDescription = if (isLandscape) "ออกจากโหมดแนวนอน" else "ขยายแนวนอน",
                            tint = Color.White
                        )
                    }
                }

                // Center Playback Controls / Preparing Overlay / Error
                Box(
                    modifier = Modifier.align(Alignment.Center),
                    contentAlignment = Alignment.Center
                ) {
                    when {
                        playbackError != null -> {
                            Surface(
                                color = CinemaSlate.copy(alpha = 0.94f),
                                shape = MaterialTheme.shapes.large,
                                border = BorderStroke(1.dp, CrimsonAlert.copy(alpha = 0.5f)),
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(20.dp)
                                ) {
                                    Text(
                                        text = playbackError!!,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = CrimsonAlert
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    Surface(
                                        color = ElectricCyan,
                                        shape = RoundedCornerShape(10.dp),
                                        modifier = Modifier
                                            .clip(RoundedCornerShape(10.dp))
                                            .clickable {
                                                playbackError = null
                                                player.prepare()
                                                player.play()
                                            }
                                            .minimumInteractiveComponentSize()
                                    ) {
                                        Text(
                                            text = "ลองเล่นอีกครั้ง",
                                            style = MaterialTheme.typography.labelLarge,
                                            color = ObsidianBlack,
                                            modifier = Modifier.padding(horizontal = 16.dp, vertical = 10.dp)
                                        )
                                    }
                                }
                            }
                        }

                        isPreparingResolution -> {
                            Surface(
                                color = CinemaSlate.copy(alpha = 0.94f),
                                shape = MaterialTheme.shapes.large,
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.5f)),
                                modifier = Modifier.padding(horizontal = 24.dp)
                            ) {
                                Column(
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    modifier = Modifier.padding(20.dp)
                                ) {
                                    Text(
                                        text = "กำลังปรับความคมชัดเป็น $preparingResolutionLabel ($preparingPercent%)",
                                        style = MaterialTheme.typography.titleSmall,
                                        color = Color.White
                                    )
                                    Spacer(Modifier.height(10.dp))
                                    LinearProgressIndicator(
                                        progress = { (preparingPercent / 100f).coerceIn(0f, 1f) },
                                        color = ElectricCyan,
                                        trackColor = CinemaElevated,
                                        modifier = Modifier.width(220.dp).height(6.dp)
                                    )
                                }
                            }
                        }

                        isBuffering -> {
                            CircularProgressIndicator(
                                color = ElectricCyan,
                                modifier = Modifier.size(48.dp)
                            )
                        }

                        else -> {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(24.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                IconButton(
                                    onClick = {
                                        val target = (player.currentPosition - 10_000L).coerceAtLeast(0L)
                                        player.seekTo(target)
                                        currentPositionMs = target
                                    },
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(ObsidianBlack.copy(alpha = 0.55f))
                                        .testTag("player_replay_10s_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Replay10,
                                        contentDescription = "ย้อนหลัง 10 วินาที",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        if (player.isPlaying) {
                                            player.pause()
                                        } else {
                                            if (player.playbackState == Player.STATE_ENDED) {
                                                player.seekTo(0L)
                                            }
                                            player.play()
                                        }
                                    },
                                    modifier = Modifier
                                        .size(68.dp)
                                        .clip(CircleShape)
                                        .background(ElectricCyan.copy(alpha = 0.92f))
                                        .testTag("player_play_pause_button")
                                ) {
                                    Icon(
                                        imageVector = if (isPlaying) Icons.Filled.Pause else Icons.Filled.PlayArrow,
                                        contentDescription = if (isPlaying) "หยุดชั่วคราว" else "เล่นวิดีโอ",
                                        tint = ObsidianBlack,
                                        modifier = Modifier.size(36.dp)
                                    )
                                }

                                IconButton(
                                    onClick = {
                                        val dur = player.duration.takeIf { it > 0L } ?: totalDurationMs
                                        val target = (player.currentPosition + 10_000L).coerceAtMost(dur.coerceAtLeast(0L))
                                        player.seekTo(target)
                                        currentPositionMs = target
                                    },
                                    modifier = Modifier
                                        .size(54.dp)
                                        .clip(CircleShape)
                                        .background(ObsidianBlack.copy(alpha = 0.55f))
                                        .testTag("player_forward_10s_button")
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.Forward10,
                                        contentDescription = "เดินหน้า 10 วินาที",
                                        tint = Color.White,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                        }
                    }
                }

                // Bottom Controls + Viewer Quality Switcher
                Column(
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 12.dp)
                ) {
                    if (showQualityMenu) {
                        Surface(
                            color = CinemaSlate.copy(alpha = 0.96f),
                            shape = MaterialTheme.shapes.large,
                            border = BorderStroke(1.dp, CinemaBorder),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(bottom = 10.dp)
                        ) {
                            Column(
                                modifier = Modifier.padding(14.dp),
                                verticalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Text(
                                    text = "เลือกความคมชัด (360p – 1080p)",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = Color.White
                                )
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    QualityChoiceChip(
                                        label = "อัตโนมัติ (ABR)",
                                        selected = isAutoAbr,
                                        accent = EmeraldReady,
                                        testTag = "quality_chip_auto",
                                        onClick = { selectAutoAbr() }
                                    )
                                    VideoResolution.entries.forEach { res ->
                                        QualityChoiceChip(
                                            label = res.badgeTitle,
                                            selected = !isAutoAbr && activeResolution == res,
                                            accent = ElectricCyan,
                                            testTag = "quality_chip_${res.label}",
                                            onClick = { selectManualResolution(res) }
                                        )
                                    }
                                }
                            }
                        }
                    }

                    val progressFraction = if (totalDurationMs > 0L) {
                        if (isSeeking) seekFraction else (currentPositionMs.toFloat() / totalDurationMs.toFloat()).coerceIn(0f, 1f)
                    } else 0f

                    Slider(
                        value = progressFraction,
                        onValueChange = { fraction ->
                            isSeeking = true
                            seekFraction = fraction
                        },
                        onValueChangeFinished = {
                            if (totalDurationMs > 0L) {
                                val targetMs = (seekFraction * totalDurationMs).toLong()
                                player.seekTo(targetMs)
                                currentPositionMs = targetMs
                            }
                            isSeeking = false
                        },
                        colors = SliderDefaults.colors(
                            thumbColor = ElectricCyan,
                            activeTrackColor = ElectricCyan,
                            inactiveTrackColor = Color.White.copy(alpha = 0.25f)
                        ),
                        modifier = Modifier.fillMaxWidth().testTag("player_seek_slider")
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        val displayPos = if (isSeeking && totalDurationMs > 0L) {
                            (seekFraction * totalDurationMs).toLong()
                        } else {
                            currentPositionMs
                        }
                        Text(
                            text = "${SecurityUtils.formatDuration(displayPos)} / ${SecurityUtils.formatDuration(totalDurationMs)}",
                            style = MaterialTheme.typography.labelMedium,
                            color = Color.White
                        )

                        Row(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            // Playback speed cycler
                            val speeds = listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f)
                            Surface(
                                color = CinemaElevated.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, CinemaBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable {
                                        val idx = speeds.indexOfFirst { kotlin.math.abs(it - playbackSpeed) < 0.05f }
                                        val next = speeds[(idx + 1) % speeds.size]
                                        playbackSpeed = next
                                        player.playbackParameters = PlaybackParameters(next)
                                    }
                                    .minimumInteractiveComponentSize()
                                    .testTag("player_speed_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp)
                                ) {
                                    Icon(Icons.Filled.Speed, contentDescription = "ความเร็วในการเล่น", tint = StudioAmber, modifier = Modifier.size(16.dp))
                                    Spacer(Modifier.width(4.dp))
                                    Text(
                                        text = "${playbackSpeed}x",
                                        style = MaterialTheme.typography.labelMedium,
                                        color = Color.White
                                    )
                                }
                            }

                            // Quality selector button
                            Surface(
                                color = if (showQualityMenu) ElectricCyan else CinemaElevated.copy(alpha = 0.9f),
                                shape = RoundedCornerShape(10.dp),
                                border = BorderStroke(1.dp, ElectricCyan.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(10.dp))
                                    .clickable { showQualityMenu = !showQualityMenu }
                                    .minimumInteractiveComponentSize()
                                    .testTag("player_quality_button")
                            ) {
                                Row(
                                    verticalAlignment = Alignment.CenterVertically,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.HighQuality,
                                        contentDescription = "ปรับความละเอียดวิดีโอ",
                                        tint = if (showQualityMenu) ObsidianBlack else ElectricCyan,
                                        modifier = Modifier.size(18.dp)
                                    )
                                    Spacer(Modifier.width(6.dp))
                                    Text(
                                        text = if (isAutoAbr) "ABR ${activeResolution.label}" else activeResolution.label,
                                        style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.Bold),
                                        color = if (showQualityMenu) ObsidianBlack else Color.White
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

@Composable
private fun QualityChoiceChip(
    label: String,
    selected: Boolean,
    accent: Color,
    testTag: String,
    onClick: () -> Unit
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.22f) else CinemaElevated,
        shape = RoundedCornerShape(10.dp),
        border = BorderStroke(1.dp, if (selected) accent else CinemaBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = onClick)
            .minimumInteractiveComponentSize()
            .testTag(testTag)
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) accent else Color.White,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp)
        )
    }
}
