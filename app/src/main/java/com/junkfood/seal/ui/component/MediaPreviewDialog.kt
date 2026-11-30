package com.junkfood.seal.ui.component

import android.content.Intent
import android.net.Uri
import androidx.annotation.OptIn
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Audiotrack
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Forward10
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Replay10
import androidx.compose.material.icons.filled.Share
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material.icons.filled.VolumeOff
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Subtitles
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.junkfood.seal.R
import com.junkfood.seal.ui.common.LocalAmbientLighting
import com.junkfood.seal.ui.theme.AmbientGlowBox
import com.junkfood.seal.util.FileUtil
import com.junkfood.seal.util.FileUtil.getFileProvider
import com.junkfood.seal.util.PreferenceUtil
import com.junkfood.seal.util.ToastUtil
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.filled.Fullscreen
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.io.File
import java.util.Locale

@OptIn(UnstableApi::class)
@Composable
fun MediaPreviewDialog(
    file: File,
    onOpenFullPlayer: (() -> Unit)? = null,
    onDismissRequest: () -> Unit,
) {
    val context = LocalContext.current
    val isSubtitle = remember(file) { FileUtil.isSubtitleFile(file) }
    val isVideo = remember(file) { FileUtil.isVideoFile(file) }
    val isAudio = remember(file) { FileUtil.isAudioFile(file) || (!isVideo && !isSubtitle) }

    // If file is a subtitle file, display the rich subtitle text viewer
    if (isSubtitle) {
        SubtitlePreviewDialog(file = file, onDismissRequest = onDismissRequest)
        return
    }

    var isPlaying by remember { mutableStateOf(false) }
    var currentPositionMs by remember { mutableLongStateOf(0L) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var isMuted by remember { mutableStateOf(false) }
    var playbackSpeed by remember { mutableFloatStateOf(1.0f) }
    var isSpeedMenuExpanded by remember { mutableStateOf(false) }
    var isUserSeeking by remember { mutableStateOf(false) }
    var seekProgress by remember { mutableFloatStateOf(0f) }
    var playbackError by remember { mutableStateOf<String?>(null) }
    var videoAspectRatio by remember { mutableFloatStateOf(16f / 9f) }
    var playerKey by remember { mutableStateOf(0) }

    val exoPlayer = remember(file, playerKey) {
        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(if (isVideo) C.AUDIO_CONTENT_TYPE_MOVIE else C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        ExoPlayer.Builder(context)
            .setAudioAttributes(audioAttributes, true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
            playbackError = null
            try {
                if (file.exists()) {
                    val mediaUri = FileUtil.createUriForFile(file) ?: Uri.fromFile(file)
                    val siblingSubs = if (isVideo) {
                        FileUtil.findSiblingSubtitles(file).mapIndexed { index, subFile ->
                            val mimeType = when (subFile.extension.lowercase()) {
                                "vtt" -> MimeTypes.TEXT_VTT
                                "ass", "ssa" -> MimeTypes.TEXT_SSA
                                else -> MimeTypes.APPLICATION_SUBRIP
                            }
                            val subUri = FileUtil.createUriForFile(subFile) ?: Uri.fromFile(subFile)
                            MediaItem.SubtitleConfiguration.Builder(subUri)
                                .setMimeType(mimeType)
                                .setLabel(subFile.name)
                                .setSelectionFlags(if (index == 0) C.SELECTION_FLAG_DEFAULT else 0)
                                .build()
                        }
                    } else emptyList()

                    val mediaItem = MediaItem.Builder()
                        .setUri(mediaUri)
                        .setSubtitleConfigurations(siblingSubs)
                        .build()
                    setMediaItem(mediaItem)
                    setPlaybackSpeed(playbackSpeed)
                    prepare()
                    playWhenReady = true
                } else {
                    playbackError = context.getString(com.junkfood.seal.R.string.preview_file_missing)
                }
            } catch (e: Exception) {
                playbackError = e.localizedMessage ?: context.getString(com.junkfood.seal.R.string.player_init_failed)
            }

            addListener(object : Player.Listener {
                override fun onIsPlayingChanged(playing: Boolean) {
                    isPlaying = playing
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    when (playbackState) {
                        Player.STATE_READY -> {
                            durationMs = duration.coerceAtLeast(0L)
                            playbackError = null
                        }
                        Player.STATE_ENDED -> {
                            isPlaying = false
                            currentPositionMs = durationMs
                        }
                        Player.STATE_BUFFERING -> {}
                        Player.STATE_IDLE -> {}
                    }
                }

                override fun onVideoSizeChanged(videoSize: VideoSize) {
                    if (videoSize.width > 0 && videoSize.height > 0) {
                        val calculatedRatio = videoSize.width.toFloat() / videoSize.height.toFloat()
                        videoAspectRatio = calculatedRatio.coerceIn(0.5f, 2.4f)
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    playbackError = when (error.errorCode) {
                        PlaybackException.ERROR_CODE_IO_FILE_NOT_FOUND -> context.getString(com.junkfood.seal.R.string.player_error_missing)
                        PlaybackException.ERROR_CODE_IO_NO_PERMISSION -> context.getString(com.junkfood.seal.R.string.player_error_permission)
                        PlaybackException.ERROR_CODE_DECODER_INIT_FAILED -> context.getString(com.junkfood.seal.R.string.player_error_decoder)
                        else -> error.message ?: context.getString(com.junkfood.seal.R.string.player_error_generic)
                    }
                    isPlaying = false
                }
            })
        }
    }

    // Timeline Position Updater Loop
    LaunchedEffect(isPlaying, isUserSeeking, playerKey) {
        while (isActive && isPlaying && !isUserSeeking) {
            currentPositionMs = exoPlayer.currentPosition.coerceAtLeast(0L)
            if (durationMs <= 0L && exoPlayer.duration > 0L) {
                durationMs = exoPlayer.duration
            }
            delay(200)
        }
    }

    val view = androidx.compose.ui.platform.LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner, exoPlayer) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                exoPlayer.pause()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    DisposableEffect(view, isPlaying) {
        view.keepScreenOn = isPlaying
        onDispose { view.keepScreenOn = false }
    }

    DisposableEffect(exoPlayer) {
        onDispose {
            try {
                exoPlayer.stop()
                exoPlayer.release()
            } catch (_: Exception) {}
        }
    }

    fun formatDuration(ms: Long): String {
        val totalSecs = (ms / 1000).coerceAtLeast(0)
        val hours = totalSecs / 3600
        val minutes = (totalSecs % 3600) / 60
        val seconds = totalSecs % 60
        return if (hours > 0) {
            String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
        } else {
            String.format(Locale.US, "%02d:%02d", minutes, seconds)
        }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        val ambientEnabled = LocalAmbientLighting.current
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(28.dp)),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp
        ) {
            AmbientGlowBox(
                model = file.absolutePath,
                enabled = ambientEnabled,
                intensity = 1.15f,
                topBias = 0.28f,
                videoPositionMs = if (isVideo) currentPositionMs else null,
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    // Header: Title, File details, Ambient toggle, Expand & Close Button
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primaryContainer
                                ) {
                                    Text(
                                        text = if (isVideo) androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.video) else androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.media_type_audio),
                                        style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold),
                                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                                    )
                                }
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = if (isVideo) androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.preview_video) else androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.preview_audio),
                                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                            Spacer(modifier = Modifier.height(2.dp))
                            Text(
                                text = file.name,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }

                        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                            IconButton(
                                onClick = { PreferenceUtil.switchAmbientLighting() },
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = if (ambientEnabled) {
                                        MaterialTheme.colorScheme.primaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.surfaceContainerHighest
                                    },
                                    contentColor = if (ambientEnabled) {
                                        MaterialTheme.colorScheme.onPrimaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                ),
                            ) {
                                Icon(
                                    if (ambientEnabled) Icons.Default.AutoAwesome else Icons.Outlined.AutoAwesome,
                                    contentDescription = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.ambient_lighting_short),
                                )
                            }
                            if (onOpenFullPlayer != null) {
                                IconButton(
                                    onClick = {
                                        exoPlayer.pause()
                                        onDismissRequest()
                                        onOpenFullPlayer()
                                    },
                                    colors = IconButtonDefaults.iconButtonColors(
                                        containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                    ),
                                ) {
                                    Icon(
                                        Icons.Default.Fullscreen,
                                        contentDescription = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.expand_to_player),
                                    )
                                }
                            }
                            IconButton(
                                onClick = onDismissRequest,
                                colors = IconButtonDefaults.iconButtonColors(
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                                )
                            ) {
                                Icon(Icons.Outlined.Close, contentDescription = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.close))
                            }
                        }
                    }

                Spacer(modifier = Modifier.height(14.dp))

                // Media Display Box / Error Screen
                if (playbackError != null) {
                    Surface(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(180.dp)
                            .clip(RoundedCornerShape(18.dp)),
                        color = MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.5f)
                    ) {
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(16.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                imageVector = Icons.Default.ErrorOutline,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.error,
                                modifier = Modifier.size(40.dp)
                            )
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = playbackError ?: androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.playback_error_title),
                                style = MaterialTheme.typography.bodyMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onErrorContainer,
                                textAlign = TextAlign.Center
                            )
                            Spacer(modifier = Modifier.height(12.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                FilledTonalButton(
                                    onClick = { playerKey++ },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.Refresh, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.notif_action_retry), style = MaterialTheme.typography.labelSmall)
                                }
                                Button(
                                    onClick = {
                                        FileUtil.openFile(file.absolutePath) {
                                            val fallback = FileUtil.createIntentForOpeningFile(file.absolutePath)
                                            if (fallback != null) {
                                                runCatching { context.startActivity(fallback) }.onFailure {
                                                    ToastUtil.makeToast(context.getString(R.string.file_unavailable))
                                                }
                                            } else {
                                                ToastUtil.makeToast(context.getString(R.string.file_unavailable))
                                            }
                                        }
                                    },
                                    shape = RoundedCornerShape(10.dp)
                                ) {
                                    Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(16.dp))
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text(androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.external_player), style = MaterialTheme.typography.labelSmall)
                                }
                            }
                        }
                    }
                } else if (isVideo) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(max = 320.dp)
                            .aspectRatio(videoAspectRatio, matchHeightConstraintsFirst = videoAspectRatio < 1f)
                            .clip(RoundedCornerShape(18.dp))
                            .background(Color.Black),
                        contentAlignment = Alignment.Center
                    ) {
                        AndroidView(
                            factory = { ctx ->
                                PlayerView(ctx).apply {
                                    player = exoPlayer
                                    useController = false
                                }
                            },
                            update = { playerView ->
                                playerView.player = exoPlayer
                            },
                            modifier = Modifier.fillMaxSize()
                        )
                    }
                } else {
                    // Audio Mode Visualizer Card illuminated by Ambient Glow
                    val audioGradient = Brush.linearGradient(
                        colors = listOf(
                            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                            MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.45f),
                        )
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(150.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(audioGradient),
                        contentAlignment = Alignment.Center
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Surface(
                                shape = CircleShape,
                                color = MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(56.dp)
                            ) {
                                Box(contentAlignment = Alignment.Center) {
                                    Icon(
                                        imageVector = Icons.Default.Audiotrack,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(30.dp)
                                    )
                                }
                            }
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "${file.extension.uppercase(Locale.US)} • ${FileUtil.formatFileSize(file.length())}",
                                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.Bold),
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Timeline Scrubber & Duration (keep physical left-to-right timeline even in RTL)
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Column(modifier = Modifier.fillMaxWidth()) {
                        val currentProgress = if (durationMs > 0L) {
                            if (isUserSeeking) seekProgress else (currentPositionMs.toFloat() / durationMs.toFloat()).coerceIn(0f, 1f)
                        } else 0f

                        Slider(
                            value = currentProgress,
                            enabled = playbackError == null && durationMs > 0L,
                            onValueChange = {
                                isUserSeeking = true
                                seekProgress = it
                            },
                            onValueChangeFinished = {
                                val targetMs = (seekProgress * durationMs).toLong()
                                exoPlayer.seekTo(targetMs)
                                currentPositionMs = targetMs
                                isUserSeeking = false
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = SliderDefaults.colors(
                                thumbColor = MaterialTheme.colorScheme.primary,
                                activeTrackColor = MaterialTheme.colorScheme.primary,
                                inactiveTrackColor = MaterialTheme.colorScheme.outlineVariant
                            )
                        )

                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 4.dp),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                text = formatDuration(if (isUserSeeking) (seekProgress * durationMs).toLong() else currentPositionMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                text = formatDuration(durationMs),
                                style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(6.dp))

                    // Controls Bar: Speed, Rewind 10s, Play/Pause, Forward 10s, Mute
                    val controlsEnabled = playbackError == null
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        // Playback Speed Selector
                        Box {
                            TextButton(
                                enabled = controlsEnabled,
                                onClick = { isSpeedMenuExpanded = true },
                                contentPadding = PaddingValues(horizontal = 8.dp, vertical = 4.dp)
                            ) {
                                Icon(Icons.Default.Speed, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(modifier = Modifier.width(3.dp))
                                Text(
                                    text = "${playbackSpeed}x",
                                    style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.Bold)
                                )
                            }
                            DropdownMenu(
                                expanded = isSpeedMenuExpanded,
                                onDismissRequest = { isSpeedMenuExpanded = false }
                            ) {
                                listOf(0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 2.0f).forEach { speed ->
                                    DropdownMenuItem(
                                        text = {
                                            Text(
                                                text = "${speed}x",
                                                fontWeight = if (playbackSpeed == speed) FontWeight.Bold else FontWeight.Normal
                                            )
                                        },
                                        onClick = {
                                            playbackSpeed = speed
                                            exoPlayer.setPlaybackSpeed(speed)
                                            isSpeedMenuExpanded = false
                                        }
                                    )
                                }
                            }
                        }

                        IconButton(
                            enabled = controlsEnabled,
                            onClick = {
                                val newPos = (currentPositionMs - 10000L).coerceAtLeast(0L)
                                exoPlayer.seekTo(newPos)
                                currentPositionMs = newPos
                            }
                        ) {
                            Icon(Icons.Default.Replay10, contentDescription = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.replay_10s), modifier = Modifier.size(28.dp))
                        }

                        FilledIconButton(
                            enabled = controlsEnabled,
                            onClick = {
                                if (exoPlayer.isPlaying) {
                                    exoPlayer.pause()
                                } else {
                                    if (exoPlayer.playbackState == Player.STATE_ENDED) {
                                        exoPlayer.seekTo(0L)
                                    }
                                    exoPlayer.play()
                                }
                            },
                            modifier = Modifier.size(56.dp),
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary
                            )
                        ) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = androidx.compose.ui.res.stringResource(if (isPlaying) com.junkfood.seal.R.string.pause_playback else com.junkfood.seal.R.string.play_playback),
                                modifier = Modifier.size(32.dp)
                            )
                        }

                        IconButton(
                            enabled = controlsEnabled,
                            onClick = {
                                val raw = currentPositionMs + 10000L
                                val newPos = if (durationMs > 0L) raw.coerceAtMost(durationMs) else raw
                                exoPlayer.seekTo(newPos)
                                currentPositionMs = newPos
                            }
                        ) {
                            Icon(Icons.Default.Forward10, contentDescription = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.forward_10s), modifier = Modifier.size(28.dp))
                        }

                        IconButton(
                            enabled = controlsEnabled,
                            onClick = {
                                isMuted = !isMuted
                                exoPlayer.volume = if (isMuted) 0f else 1f
                            }
                        ) {
                            Icon(
                                imageVector = if (isMuted) Icons.Default.VolumeOff else Icons.Default.VolumeUp,
                                contentDescription = androidx.compose.ui.res.stringResource(if (isMuted) com.junkfood.seal.R.string.unmute_audio else com.junkfood.seal.R.string.mute_audio)
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Bottom Action Buttons: Open in External App & Share
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            FileUtil.openFile(file.absolutePath) {
                                val fallback = FileUtil.createIntentForOpeningFile(file.absolutePath)
                                if (fallback != null) {
                                    runCatching {
                                        context.startActivity(Intent.createChooser(fallback, context.getString(com.junkfood.seal.R.string.open_with)))
                                    }.onFailure {
                                        ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.file_unavailable))
                                    }
                                } else {
                                    ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.file_unavailable))
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.external_player), style = MaterialTheme.typography.labelMedium)
                    }

                    Button(
                        onClick = {
                            val shareIntent = FileUtil.createIntentForSharingFile(file.absolutePath)
                            if (shareIntent != null) {
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, context.getString(com.junkfood.seal.R.string.share_file_action)))
                                }.onFailure {
                                    ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.share_failed_msg))
                                }
                            } else {
                                ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.file_unavailable))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.share), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
            }
        }
    }
}

/**
 * Subtitle Reader & Preview Dialog for .srt, .vtt, .ass, and .lrc files.
 */
@Composable
fun SubtitlePreviewDialog(
    file: File,
    onDismissRequest: () -> Unit
) {
    val context = LocalContext.current
    var lines by remember { mutableStateOf<List<String>>(emptyList()) }
    var searchQuery by remember { mutableStateOf("") }

    LaunchedEffect(file) {
        lines = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            runCatching {
                file.readLines().filter { it.isNotBlank() }
            }.getOrElse { e ->
                listOf(context.getString(R.string.subtitle_read_error, e.message ?: ""))
            }
        }
    }

    val filteredLines = remember(lines, searchQuery) {
        if (searchQuery.isBlank()) lines
        else lines.filter { it.contains(searchQuery, ignoreCase = true) }
    }

    Dialog(
        onDismissRequest = onDismissRequest,
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(
            modifier = Modifier
                .fillMaxWidth(0.95f)
                .clip(RoundedCornerShape(28.dp)),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 8.dp
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(18.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Header
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.weight(1f)) {
                        Surface(
                            shape = CircleShape,
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.size(40.dp)
                        ) {
                            Icon(
                                imageVector = Icons.Outlined.Subtitles,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSecondaryContainer,
                                modifier = Modifier.padding(10.dp)
                            )
                        }
                        Spacer(modifier = Modifier.width(10.dp))
                        Column {
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.subtitle_preview_title),
                                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold)
                            )
                            Text(
                                text = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.subtitle_lines_count, file.name, lines.size),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }

                    IconButton(
                        onClick = onDismissRequest,
                        colors = IconButtonDefaults.iconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHighest
                        )
                    ) {
                        Icon(Icons.Outlined.Close, contentDescription = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.close))
                    }
                }

                Spacer(modifier = Modifier.height(12.dp))

                // Search Bar
                SealSearchBar(
                    text = searchQuery,
                    autoFocus = false,
                    placeholderText = androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.search_subtitle_lines),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    searchQuery = it
                }

                Spacer(modifier = Modifier.height(10.dp))

                // Subtitle Content Viewer Card
                Surface(
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 180.dp, max = 380.dp)
                        .clip(RoundedCornerShape(16.dp)),
                    color = MaterialTheme.colorScheme.surfaceContainerLowest
                ) {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(14.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        itemsIndexed(filteredLines) { index, line ->
                            val isTimestamp = line.contains("-->") || line.matches(Regex("^\\[\\d+:\\d+.*"))
                            if (isTimestamp) {
                                Surface(
                                    shape = RoundedCornerShape(6.dp),
                                    color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
                                    modifier = Modifier.padding(top = 4.dp)
                                ) {
                                    Text(
                                        text = line,
                                        style = MaterialTheme.typography.labelSmall.copy(
                                            fontWeight = FontWeight.Bold,
                                            fontFamily = FontFamily.Monospace
                                        ),
                                        color = MaterialTheme.colorScheme.primary,
                                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                                    )
                                }
                            } else {
                                Text(
                                    text = line,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(14.dp))

                // Actions
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            FileUtil.openFile(file.absolutePath) {
                                val fallback = FileUtil.createIntentForOpeningFile(file.absolutePath)
                                if (fallback != null) {
                                    runCatching {
                                        context.startActivity(Intent.createChooser(fallback, context.getString(com.junkfood.seal.R.string.open_with)))
                                    }.onFailure {
                                        ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.file_unavailable))
                                    }
                                } else {
                                    ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.file_unavailable))
                                }
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.OpenInNew, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.external_player), style = MaterialTheme.typography.labelMedium)
                    }

                    Button(
                        onClick = {
                            val shareIntent = FileUtil.createIntentForSharingFile(file.absolutePath)
                            if (shareIntent != null) {
                                runCatching {
                                    context.startActivity(Intent.createChooser(shareIntent, context.getString(com.junkfood.seal.R.string.share_subtitle)))
                                }.onFailure {
                                    ToastUtil.makeToast(context.getString(com.junkfood.seal.R.string.share_failed_msg))
                                }
                            } else {
                                ToastUtil.makeToast(context.getString(R.string.file_unavailable))
                            }
                        },
                        modifier = Modifier.weight(1f),
                        shape = RoundedCornerShape(14.dp)
                    ) {
                        Icon(Icons.Default.Share, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(androidx.compose.ui.res.stringResource(com.junkfood.seal.R.string.share), style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }
    }
}
