@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.xstudio.app.xsocial

import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import kotlinx.coroutines.delay

/** ExoPlayer wrapper used by posts and stories. Released automatically when it leaves composition. */
@Composable
fun XVideoPlayer(
    url: String,
    modifier: Modifier = Modifier,
    playing: Boolean = true,
    muted: Boolean = false,
    controls: Boolean = false,
    fit: Boolean = true,
    onReady: () -> Unit = {},
    onProgress: (positionMs: Long, durationMs: Long) -> Unit = { _, _ -> },
    onEnded: () -> Unit = {},
    onError: () -> Unit = {}
) {
    val ctx = LocalContext.current
    val ready by rememberUpdatedState(onReady)
    val ended by rememberUpdatedState(onEnded)
    val failed by rememberUpdatedState(onError)
    val progress by rememberUpdatedState(onProgress)
    val player = remember(url) {
        ExoPlayer.Builder(ctx).build().apply {
            setMediaItem(MediaItem.fromUri(url))
            repeatMode = Player.REPEAT_MODE_OFF
            prepare()
        }
    }
    DisposableEffect(player) {
        val l = object : Player.Listener {
            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) ready()
                if (state == Player.STATE_ENDED) ended()
            }

            override fun onPlayerError(error: androidx.media3.common.PlaybackException) = failed()
        }
        player.addListener(l)
        onDispose {
            player.removeListener(l)
            player.release()
        }
    }
    LaunchedEffect(player, playing) { player.playWhenReady = playing }
    LaunchedEffect(player, muted) { player.volume = if (muted) 0f else 1f }
    LaunchedEffect(player) {
        while (true) {
            delay(100)
            if (player.duration > 0) progress(player.currentPosition, player.duration)
        }
    }
    AndroidView(
        modifier = modifier,
        factory = { c ->
            PlayerView(c).apply {
                this.player = player
                useController = controls
                resizeMode = if (fit) AspectRatioFrameLayout.RESIZE_MODE_FIT else AspectRatioFrameLayout.RESIZE_MODE_ZOOM
            }
        }
    )
}
