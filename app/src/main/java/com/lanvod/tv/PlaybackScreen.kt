@file:OptIn(ExperimentalTvMaterial3Api::class)
@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)

package com.lanvod.tv

import android.net.Uri
import android.os.SystemClock
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import androidx.tv.material3.ExperimentalTvMaterial3Api
import androidx.tv.material3.Text
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Locale

private const val TRAILER_THRESHOLD_SECONDS = 4
private const val POSTER_HOLD_THRESHOLD_SECONDS = 25

private fun formatClock(totalSeconds: Long): String {
    val safe = totalSeconds.coerceAtLeast(0)
    val hours = safe / 3600
    val minutes = (safe % 3600) / 60
    val seconds = safe % 60
    return if (hours > 0) String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    else String.format(Locale.US, "%02d:%02d", minutes, seconds)
}

@Composable
fun PlaybackScreen(
    api: ApiClient,
    play: PlayResponse,
    detail: TitleDetail,
    episode: EpisodeItem?,
    onBack: () -> Unit,
    onEnded: () -> Unit,
) {
    val context = LocalContext.current
    val featurePlayer = remember { ExoPlayer.Builder(context).build() }
    val trailerPlayer = remember { ExoPlayer.Builder(context).build() }

    var phase by remember(play.playId) { mutableStateOf(if (play.etaSeconds <= 0) "playing" else "countdown") }
    var remaining by remember(play.playId) { mutableIntStateOf(play.etaSeconds) }
    var metadataLoaded by remember(play.playId) { mutableStateOf(false) }
    var resumePositionMs by remember(play.playId) { mutableLongStateOf(0L) }
    var subtitleTracks by remember(play.playId) { mutableStateOf<List<SubtitleTrack>>(emptyList()) }
    var trailerStarted by remember(play.playId) { mutableStateOf(false) }
    var featureStarted by remember(play.playId) { mutableStateOf(false) }
    var featurePlayerView by remember { mutableStateOf<PlayerView?>(null) }
    val exiting = remember { booleanArrayOf(false) }
    val ended = remember { booleanArrayOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(play.playId) {
        while (true) {
            delay(20_000)
            withContext(Dispatchers.IO) {
                runCatching { api.heartbeatPlay(play.playId) }
            }
        }
    }

    LaunchedEffect(featurePlayer) {
        val listener = object : Player.Listener {
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState != Player.STATE_ENDED || ended[0] || phase != "playing") return
                ended[0] = true
                exiting[0] = true
                val duration = featurePlayer.duration
                val position = if (duration > 1) duration else featurePlayer.currentPosition
                scope.launch {
                    withContext(Dispatchers.IO) {
                        runCatching {
                            if (duration > 1) api.saveResume(play.titleId, play.episodeId, duration / 1000.0, duration / 1000.0)
                        }
                        runCatching { api.stopPlay(play.playId) }
                    }
                    onEnded()
                }
            }
        }
        featurePlayer.addListener(listener)
        try {
            kotlinx.coroutines.awaitCancellation()
        } finally {
            featurePlayer.removeListener(listener)
        }
    }

    BackHandler { exitPlayback(api, play, featurePlayer, featureStarted, exiting, onBack) }

    LaunchedEffect(play.playId) {
        val resumeJob = async(Dispatchers.IO) {
            runCatching { api.getResume(play.titleId, play.episodeId) }.getOrNull()
        }
        val subtitlesJob = async(Dispatchers.IO) {
            runCatching { api.getSubtitles(play.titleId, play.episodeId) }.getOrNull()
        }
        val resume = resumeJob.await()
        val subtitles = subtitlesJob.await()
        val position = resume?.resume?.positionSeconds ?: 0.0
        val duration = resume?.resume?.durationSeconds ?: 0.0
        resumePositionMs = if (position > 1.0 && (duration <= 0.0 || position < duration - 15.0)) {
            (position * 1000).toLong()
        } else {
            0L
        }
        subtitleTracks = subtitles?.tracks ?: emptyList()
        metadataLoaded = true
    }

    LaunchedEffect(play.playId) {
        if (play.etaSeconds <= 0) {
            remaining = 0
            phase = "playing"
            return@LaunchedEffect
        }
        val deadline = SystemClock.elapsedRealtime() + play.etaSeconds * 1000L
        while (true) {
            val left = ((deadline - SystemClock.elapsedRealtime() + 999L) / 1000L).toInt().coerceAtLeast(0)
            remaining = left
            if (left <= 0) {
                phase = "playing"
                break
            }
            delay(150)
        }
    }

    LaunchedEffect(phase, remaining, play.trailerUrl, play.trailerCached) {
        val trailerPath = api.absolute(play.trailerUrl)
        if (
            phase == "countdown" &&
            !trailerStarted &&
            play.trailerCached &&
            trailerPath != null &&
            remaining > TRAILER_THRESHOLD_SECONDS &&
            remaining <= POSTER_HOLD_THRESHOLD_SECONDS
        ) {
            trailerStarted = true
            trailerPlayer.volume = 0f
            trailerPlayer.repeatMode = Player.REPEAT_MODE_OFF
            trailerPlayer.setMediaItem(MediaItem.fromUri(trailerPath))
            trailerPlayer.prepare()
            trailerPlayer.playWhenReady = true
        }
    }

    LaunchedEffect(phase, metadataLoaded) {
        if (phase != "playing" || !metadataLoaded || featureStarted) return@LaunchedEffect
        val streamPath = api.absolute(play.streamUrl) ?: return@LaunchedEffect
        val mediaBuilder = MediaItem.Builder().setUri(streamPath)
        val subtitleConfigurations = subtitleTracks.mapIndexed { index, track ->
            val builder = MediaItem.SubtitleConfiguration.Builder(Uri.parse(api.absolute(track.url)))
                .setMimeType(MimeTypes.TEXT_VTT)
                .setLanguage(track.language)
                .setLabel(track.label)
            if (index == 0) builder.setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            builder.build()
        }
        if (subtitleConfigurations.isNotEmpty()) {
            mediaBuilder.setSubtitleConfigurations(subtitleConfigurations)
        }
        featurePlayer.setMediaItem(mediaBuilder.build(), resumePositionMs)
        featurePlayer.prepare()
        featurePlayer.playWhenReady = true
        featureStarted = true
    }

    LaunchedEffect(featureStarted) {
        if (featureStarted) {
            delay(250)
            runCatching { featurePlayerView?.requestFocus() }
        }
    }

    LaunchedEffect(featureStarted) {
        if (!featureStarted) return@LaunchedEffect
        while (true) {
            delay(5000)
            val position = featurePlayer.currentPosition
            val duration = featurePlayer.duration
            if (position > 0 && duration > 1) {
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        api.saveResume(play.titleId, play.episodeId, position / 1000.0, duration / 1000.0)
                    }
                }
            }
        }
    }

    DisposableEffect(play.playId) {
        onDispose {
            if (!exiting[0]) {
                val position = if (featureStarted) featurePlayer.currentPosition else 0L
                val duration = if (featureStarted) featurePlayer.duration else 0L
                CoroutineScope(Dispatchers.IO).launch {
                    runCatching {
                        if (position > 0 && duration > 1) {
                            api.saveResume(play.titleId, play.episodeId, position / 1000.0, duration / 1000.0)
                        }
                    }
                    runCatching { api.stopPlay(play.playId) }
                }
            }
            runCatching { trailerPlayer.release() }
            runCatching { featurePlayer.release() }
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        PosterImage(
            path = detail.backdropUrl ?: detail.posterUrl,
            api = api,
            title = detail.title,
            modifier = Modifier.fillMaxSize(),
        )

        if (trailerStarted && phase == "countdown") {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        keepScreenOn = true
                        player = trailerPlayer
                    }
                },
                update = { view -> view.player = trailerPlayer },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (phase == "playing") {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = true
                        controllerShowTimeoutMs = 5000
                        controllerAutoShow = true
                        keepScreenOn = true
                        player = featurePlayer
                        featurePlayerView = this
                    }
                },
                update = { view -> view.player = featurePlayer },
                modifier = Modifier.fillMaxSize(),
            )
        }

        if (phase == "countdown" || !featureStarted) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(
                        Brush.verticalGradient(
                            listOf(Color(0x66000000), Color(0xAA000000), Color(0xE6000000)),
                        ),
                    )
                    .padding(horizontal = 48.dp, vertical = 34.dp),
            ) {
                Column(
                    modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Text(
                        text = detail.title,
                        color = AppText,
                        fontSize = 30.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center,
                    )
                    if (episode != null) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "T${episode.seasonNumber}E${episode.episodeNumber} · ${episode.name}",
                            color = AppAmber,
                            fontSize = 19.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(6.dp))
                    Text(
                        text = "${play.release.quality} · ${play.release.audio.label}",
                        color = AppMuted,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center,
                    )
                    if (resumePositionMs > 0 && phase == "countdown") {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = "Se reanudará en ${formatClock(resumePositionMs / 1000)}",
                            color = AppMuted,
                            fontSize = 14.sp,
                        )
                    }
                    Spacer(Modifier.height(16.dp))
                    Box(
                        modifier = Modifier
                            .background(Color(0xCC162131), RoundedCornerShape(18.dp))
                            .padding(horizontal = 28.dp, vertical = 14.dp),
                    ) {
                        val message = when {
                            phase == "playing" && !metadataLoaded -> stringResource(R.string.countdown_starting)
                            remaining <= 0 -> stringResource(R.string.countdown_starting)
                            trailerStarted -> stringResource(R.string.countdown_trailer, remaining)
                            remaining > POSTER_HOLD_THRESHOLD_SECONDS -> stringResource(R.string.hold_poster) + " · ${remaining} s"
                            else -> stringResource(R.string.countdown, remaining)
                        }
                        Text(
                            text = message,
                            color = AppAmber,
                            fontSize = 26.sp,
                            fontWeight = FontWeight.Bold,
                            textAlign = TextAlign.Center,
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Text(
                        text = stringResource(R.string.player_hint),
                        color = AppMuted,
                        fontSize = 13.sp,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    }
}

private fun exitPlayback(
    api: ApiClient,
    play: PlayResponse,
    featurePlayer: ExoPlayer,
    featureStarted: Boolean,
    exiting: BooleanArray,
    onBack: () -> Unit,
) {
    if (exiting[0]) return
    exiting[0] = true
    val position = if (featureStarted && featurePlayer.duration > 1) featurePlayer.currentPosition else 0L
    val duration = if (featureStarted) featurePlayer.duration else 0L
    CoroutineScope(Dispatchers.IO).launch {
        runCatching {
            if (position > 0 && duration > 1) {
                api.saveResume(play.titleId, play.episodeId, position / 1000.0, duration / 1000.0)
            }
        }
        runCatching { api.stopPlay(play.playId) }
    }
    onBack()
}
