package com.junkfood.seal.ui.page.player

import android.app.Activity
import android.app.PictureInPictureParams
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.util.Rational
import androidx.activity.ComponentActivity
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AspectRatio
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.PictureInPictureAlt
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.app.PictureInPictureModeChangedInfo
import androidx.core.util.Consumer
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.TrackSelectionOverride
import androidx.media3.common.Tracks
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import com.junkfood.seal.R
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.FileUtil.getFileName
import com.junkfood.seal.util.ToastUtil
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private tailrec fun Context.findActivity(): Activity? =
    when (this) {
        is Activity -> this
        is ContextWrapper -> baseContext.findActivity()
        else -> null
    }

private fun buildSubtitleConfigurations(mediaFile: File): List<MediaItem.SubtitleConfiguration> {
    return FileUtil.findSiblingSubtitles(mediaFile).mapIndexed { index, subFile ->
        val mimeType = when (subFile.extension.lowercase()) {
            "vtt" -> MimeTypes.TEXT_VTT
            "ass", "ssa" -> MimeTypes.TEXT_SSA
            else -> MimeTypes.APPLICATION_SUBRIP
        }
        val uri = FileUtil.createUriForFile(subFile) ?: Uri.fromFile(subFile)
        val langTag = subFile.nameWithoutExtension
            .substringAfterLast('.', "")
            .takeIf { it.length in 2..6 && it.all { ch -> ch.isLetter() || ch == '-' } }
        val builder = MediaItem.SubtitleConfiguration.Builder(uri)
            .setMimeType(mimeType)
            .setLabel(subFile.name)
            .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
        if (!langTag.isNullOrBlank()) {
            builder.setLanguage(langTag)
        }
        builder.build()
    }
}

@OptIn(UnstableApi::class, ExperimentalLayoutApi::class)
@Composable
fun MediaPlaybackScreen(
    videoPath: String,
    onNavigateBack: () -> Unit,
) {
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val activity = remember(context) { context.findActivity() }
    val supportsPip = remember(context) {
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.O &&
            context.packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE)
    }

    var isPlaying by remember { mutableStateOf(false) }
    var controlsVisible by remember { mutableStateOf(true) }
    var isInPip by remember { mutableStateOf(false) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var showSpeedMenu by remember { mutableStateOf(false) }
    var showAudioMenu by remember { mutableStateOf(false) }
    var audioGroups by remember { mutableStateOf<List<Tracks.Group>>(emptyList()) }
    var resizeModeIndex by remember { mutableIntStateOf(0) }
    var playerSeed by remember { mutableIntStateOf(0) }
    var aspectNumerator by remember { mutableIntStateOf(16) }
    var aspectDenominator by remember { mutableIntStateOf(9) }

    val localFile = remember(videoPath) {
        if (videoPath.startsWith("content://") || videoPath.startsWith("http://") || videoPath.startsWith("https://")) null
        else File(videoPath)
    }
    val subtitleConfigsState by produceState<List<MediaItem.SubtitleConfiguration>?>(
        initialValue = null,
        localFile,
    ) {
        value =
            withContext(Dispatchers.IO) {
                if (localFile != null && localFile.exists()) buildSubtitleConfigurations(localFile)
                else emptyList()
            }
    }
    val subtitleConfigs = subtitleConfigsState.orEmpty()
    val displayTitle = remember(videoPath, localFile) {
        localFile?.name?.ifBlank { videoPath.getFileName() } ?: videoPath.getFileName()
    }

    val resizeModes = remember {
        listOf(
            AspectRatioFrameLayout.RESIZE_MODE_FIT to R.string.playback_aspect_fit,
            AspectRatioFrameLayout.RESIZE_MODE_FILL to R.string.playback_aspect_fill,
            AspectRatioFrameLayout.RESIZE_MODE_ZOOM to R.string.playback_aspect_zoom,
        )
    }

    val exoPlayer = remember(videoPath, playerSeed) {
        playbackError = null
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
            .build()

        ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onIsPlayingChanged(playing: Boolean) {
                        isPlaying = playing
                    }

                    override fun onTracksChanged(tracks: Tracks) {
                        audioGroups = tracks.groups.filter { it.type == C.TRACK_TYPE_AUDIO }
                    }

                    override fun onVideoSizeChanged(videoSize: VideoSize) {
                        if (videoSize.width > 0 && videoSize.height > 0) {
                            aspectNumerator = videoSize.width
                            aspectDenominator = videoSize.height
                        }
                    }

                    override fun onPlayerError(error: PlaybackException) {
                        playbackError = error.localizedMessage
                            ?: context.getString(R.string.player_error_generic)
                        isPlaying = false
                    }
                })
            }
    }

    LaunchedEffect(videoPath, subtitleConfigsState, playerSeed) {
        val loadedSubs = subtitleConfigsState ?: return@LaunchedEffect
        val uri = when {
            videoPath.startsWith("content://") ||
                videoPath.startsWith("http://") ||
                videoPath.startsWith("https://") -> Uri.parse(videoPath)
            localFile != null && localFile.exists() ->
                FileUtil.createUriForFile(localFile) ?: Uri.fromFile(localFile)
            else -> Uri.parse(videoPath)
        }
        val mediaItem = MediaItem.Builder()
            .setUri(uri)
            .setSubtitleConfigurations(loadedSubs)
            .build()
        exoPlayer.setMediaItem(mediaItem)
        exoPlayer.setPlaybackSpeed(playbackSpeed)
        exoPlayer.prepare()
        exoPlayer.playWhenReady = true
    }

    // Track PiP transitions cleanly to hide overlays while inside PiP
    DisposableEffect(activity) {
        val componentActivity = activity as? ComponentActivity
        if (componentActivity != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            isInPip = componentActivity.isInPictureInPictureMode
            val listener = Consumer<PictureInPictureModeChangedInfo> { info ->
                isInPip = info.isInPictureInPictureMode
            }
            componentActivity.addOnPictureInPictureModeChangedListener(listener)
            onDispose { componentActivity.removeOnPictureInPictureModeChangedListener(listener) }
        } else {
            onDispose {}
        }
    }

    // Pause playback when lifecycle leaves foreground unless active in PiP
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                val currentlyPip =
                    Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                        activity?.isInPictureInPictureMode == true
                if (!currentlyPip) {
                    exoPlayer.pause()
                }
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // Keep screen awake during active media playback
    DisposableEffect(view, isPlaying) {
        view.keepScreenOn = isPlaying
        onDispose { view.keepScreenOn = false }
    }

    // Immersive system bars while playback UI is open; restore cleanly on exit
    DisposableEffect(activity) {
        val window = activity?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val prevBehavior = controller?.systemBarsBehavior
        controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        onDispose {
            if (prevBehavior != null) {
                controller.systemBarsBehavior = prevBehavior
            }
            controller?.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                exoPlayer.stop()
                exoPlayer.release()
            } catch (_: Exception) {
            }
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(Color.Black),
    ) {
        AndroidView(
            factory = { ctx ->
                PlayerView(ctx).apply {
                    player = exoPlayer
                    useController = !isInPip
                    setShowSubtitleButton(true)
                    setControllerVisibilityListener(
                        PlayerView.ControllerVisibilityListener { visibility ->
                            controlsVisible = visibility == android.view.View.VISIBLE
                        }
                    )
                }
            },
            update = { playerView ->
                playerView.resizeMode = resizeModes[resizeModeIndex].first
                playerView.useController = !isInPip
            },
            modifier = Modifier.fillMaxSize(),
        )

        if (playbackError != null) {
            Surface(
                modifier = Modifier
                    .align(Alignment.Center)
                    .padding(24.dp),
                shape = RoundedCornerShape(24.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.95f),
            ) {
                Column(
                    modifier = Modifier
                        .padding(24.dp)
                        .verticalScroll(rememberScrollState()),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Icon(
                        imageVector = Icons.Filled.ErrorOutline,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(40.dp),
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        text = playbackError.orEmpty(),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Spacer(Modifier.height(16.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilledTonalButton(
                            onClick = {
                                FileUtil.openFile(videoPath) {
                                    ToastUtil.makeToast(context.getString(R.string.file_unavailable))
                                }
                            }
                        ) {
                            Icon(Icons.Filled.OpenInNew, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.playback_open_external))
                        }
                        Button(onClick = { playerSeed++ }) {
                            Icon(Icons.Filled.Refresh, null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text(stringResource(R.string.notif_action_retry))
                        }
                    }
                }
            }
        }

        AnimatedVisibility(
            visible = !isInPip && (controlsVisible || playbackError != null),
            enter = fadeIn(),
            exit = fadeOut(),
            modifier = Modifier.align(Alignment.TopCenter),
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color.Black.copy(alpha = 0.72f), Color.Transparent)
                        )
                    )
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(
                    onClick = onNavigateBack,
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.45f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                        contentDescription = stringResource(R.string.back),
                    )
                }

                Spacer(Modifier.width(4.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = displayTitle,
                        color = Color.White,
                        style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (subtitleConfigs.isNotEmpty()) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Subtitles,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.8f),
                                modifier = Modifier.size(13.dp),
                            )
                            Text(
                                text = stringResource(R.string.playback_subtitles_loaded, subtitleConfigs.size),
                                color = Color.White.copy(alpha = 0.8f),
                                style = MaterialTheme.typography.labelSmall,
                            )
                        }
                    }
                }

                // Audio track selector when multiple audio streams exist
                if (audioGroups.sumOf { it.length } > 1) {
                    Box {
                        IconButton(
                            onClick = { showAudioMenu = true },
                            colors = IconButtonDefaults.iconButtonColors(
                                containerColor = Color.Black.copy(alpha = 0.45f),
                                contentColor = Color.White,
                            ),
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Audiotrack,
                                contentDescription = stringResource(R.string.audio_tracks),
                            )
                        }
                        DropdownMenu(
                            expanded = showAudioMenu,
                            onDismissRequest = { showAudioMenu = false },
                        ) {
                            val hasOverride =
                                exoPlayer.trackSelectionParameters.overrides.keys.any {
                                    it.type == C.TRACK_TYPE_AUDIO
                                }
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = stringResource(R.string.default_track),
                                        fontWeight = if (!hasOverride) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    exoPlayer.trackSelectionParameters =
                                        exoPlayer.trackSelectionParameters
                                            .buildUpon()
                                            .clearOverridesOfType(C.TRACK_TYPE_AUDIO)
                                            .build()
                                    showAudioMenu = false
                                },
                            )
                            audioGroups.forEachIndexed { gIdx, group ->
                                for (tIdx in 0 until group.length) {
                                    val fmt = group.getTrackFormat(tIdx)
                                    val label =
                                        listOfNotNull(
                                                fmt.label?.takeIf { it.isNotBlank() },
                                                fmt.language?.takeIf { it.isNotBlank() && it != "und" },
                                                fmt.bitrate.takeIf { it > 0 }?.let { "${it / 1000} kbps" },
                                            )
                                            .joinToString(" • ")
                                            .ifBlank { "${stringResource(R.string.audio_tracks)} ${gIdx + 1}.${tIdx + 1}" }
                                    val selected = group.isTrackSelected(tIdx)
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = label,
                                                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                                            )
                                        },
                                        onClick = {
                                            exoPlayer.trackSelectionParameters =
                                                exoPlayer.trackSelectionParameters
                                                    .buildUpon()
                                                    .setOverrideForType(
                                                        TrackSelectionOverride(
                                                            group.mediaTrackGroup,
                                                            tIdx,
                                                        )
                                                    )
                                                    .build()
                                            showAudioMenu = false
                                        },
                                    )
                                }
                            }
                        }
                    }
                }

                // Speed menu
                Box {
                    IconButton(
                        onClick = { showSpeedMenu = true },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.45f),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Speed,
                            contentDescription = stringResource(R.string.playback_speed_label, playbackSpeed.toString()),
                        )
                    }
                    DropdownMenu(
                        expanded = showSpeedMenu,
                        onDismissRequest = { showSpeedMenu = false },
                    ) {
                        listOf(0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = "${speed}x",
                                        fontWeight = if (playbackSpeed == speed) FontWeight.Bold else FontWeight.Normal,
                                    )
                                },
                                onClick = {
                                    playbackSpeed = speed
                                    exoPlayer.setPlaybackSpeed(speed)
                                    showSpeedMenu = false
                                },
                            )
                        }
                    }
                }

                // Aspect ratio cycle button
                IconButton(
                    onClick = { resizeModeIndex = (resizeModeIndex + 1) % resizeModes.size },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.45f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.AspectRatio,
                        contentDescription = stringResource(resizeModes[resizeModeIndex].second),
                    )
                }

                // Picture-in-Picture on Android 8+
                if (supportsPip && activity != null) {
                    IconButton(
                        onClick = {
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                                runCatching {
                                    val ratio = Rational(aspectNumerator.coerceAtLeast(1), aspectDenominator.coerceAtLeast(1))
                                    val params = PictureInPictureParams.Builder()
                                        .setAspectRatio(ratio)
                                        .build()
                                    activity.enterPictureInPictureMode(params)
                                }
                            }
                        },
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = Color.Black.copy(alpha = 0.45f),
                            contentColor = Color.White,
                        ),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.PictureInPictureAlt,
                            contentDescription = stringResource(R.string.playback_pip),
                        )
                    }
                }

                // Open with external system player
                IconButton(
                    onClick = {
                        exoPlayer.pause()
                        FileUtil.openFile(videoPath) {
                            ToastUtil.makeToast(context.getString(R.string.file_unavailable))
                        }
                    },
                    colors = IconButtonDefaults.iconButtonColors(
                        containerColor = Color.Black.copy(alpha = 0.45f),
                        contentColor = Color.White,
                    ),
                ) {
                    Icon(
                        imageVector = Icons.Filled.OpenInNew,
                        contentDescription = stringResource(R.string.playback_open_external),
                    )
                }
            }
        }
    }
}
