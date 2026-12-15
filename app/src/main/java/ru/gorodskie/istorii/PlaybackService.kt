package ru.gorodskie.istorii

import android.app.PendingIntent
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.runtime.*
import androidx.core.content.ContextCompat
import androidx.media3.common.*
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import androidx.media3.session.SessionToken
import kotlinx.coroutines.delay

// Timings change with the narrator. Old offsets must not skip the new ending.
private const val AUDIO_PREFERENCES = "audio_dmitri_v1"

class PlaybackService : MediaSessionService() {
    private lateinit var session: MediaSession
    private val saved by lazy { getSharedPreferences(AUDIO_PREFERENCES, MODE_PRIVATE) }

    override fun onCreate() {
        super.onCreate()
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_SPEECH).build(), true
            )
            .setHandleAudioBecomingNoisy(true)
            .build()
        player.addListener(object : Player.Listener {
            private var finishedId: String? = null

            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (isPlaying) finishedId = null else rememberPosition()
            }
            override fun onPlaybackStateChanged(playbackState: Int) {
                if (playbackState == Player.STATE_ENDED) {
                    finishedId = player.currentMediaItem?.mediaId
                    rememberPosition()
                }
            }
            override fun onPositionDiscontinuity(
                oldPosition: Player.PositionInfo, newPosition: Player.PositionInfo, reason: Int
            ) {
                if (oldPosition.mediaItem?.mediaId != newPosition.mediaItem?.mediaId) {
                    oldPosition.mediaItem?.let {
                        if (it.mediaId != finishedId && oldPosition.positionMs >= 0) saved.edit()
                            .putLong(it.mediaId, oldPosition.positionMs).apply()
                    }
                    finishedId = null
                } else if (reason == Player.DISCONTINUITY_REASON_SEEK) {
                    finishedId = null
                    rememberPosition()
                }
            }
        })
        val intent = Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE))
            .build()
    }

    private fun rememberPosition() {
        if (!::session.isInitialized) return
        val player = session.player
        val id = player.currentMediaItem?.mediaId ?: return
        val time = if (player.playbackState == Player.STATE_ENDED) 0L else player.currentPosition
        saved.edit().putLong(id, time.coerceAtLeast(0L)).apply()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    override fun onDestroy() {
        rememberPosition()
        session.player.release()
        session.release()
        super.onDestroy()
    }
}

@Stable
class Narration(private val context: Context) {
    private var player: MediaController? by mutableStateOf(null)
    var storyId by mutableStateOf<String?>(null)
        private set
    var playing by mutableStateOf(false)
        private set
    var progress by mutableLongStateOf(0L)
        private set
    var duration by mutableLongStateOf(0L)
        private set
    var failure by mutableStateOf(false)
        private set
    val ready get() = player != null

    private val listener = object : Player.Listener {
        override fun onEvents(player: Player, events: Player.Events) = update()
        override fun onPlayerError(error: PlaybackException) { failure = true }
    }

    fun connect(): () -> Unit {
        val token = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, token).buildAsync()
        var disposed = false
        future.addListener({
            if (!disposed) runCatching { future.get() }.onSuccess {
                player = it
                it.addListener(listener)
                update()
            }.onFailure { failure = true }
        }, ContextCompat.getMainExecutor(context))
        return {
            disposed = true
            player?.removeListener(listener)
            player = null
            MediaController.releaseFuture(future)
        }
    }

    fun update() {
        val p = player ?: return
        storyId = p.currentMediaItem?.mediaId
        playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED && p.playerError == null
        duration = p.duration.coerceAtLeast(0)
        progress = p.currentPosition.coerceIn(0L, duration)
    }

    fun play(story: Story) {
        val p = player ?: return
        failure = false
        if (p.currentMediaItem?.mediaId != story.id) {
            val item = MediaItem.Builder()
                .setMediaId(story.id)
                .setUri(Uri.parse("android.resource://" + context.packageName + "/" + story.audio))
                .setMediaMetadata(MediaMetadata.Builder()
                    .setTitle(story.title).setArtist("Городские истории").build())
                .build()
            val resume = context.getSharedPreferences(AUDIO_PREFERENCES, Context.MODE_PRIVATE).getLong(story.id, 0)
            p.setMediaItem(item, resume.coerceAtLeast(0L))
            p.prepare()
        } else {
            if (p.playbackState == Player.STATE_IDLE) p.prepare()
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0)
        }
        p.play()
        update()
    }

    fun pause() { player?.pause(); update() }
    fun seek(ms: Long) { player?.seekTo(ms.coerceIn(0L, duration)); update() }
    fun toggle(story: Story) {
        if (storyId == story.id && playing) pause() else play(story)
    }
}

@Composable
fun rememberNarration(context: Context): Narration {
    val narration = remember { Narration(context.applicationContext) }
    DisposableEffect(narration) {
        val disconnect = narration.connect()
        onDispose { disconnect() }
    }
    LaunchedEffect(narration.playing) {
        while (narration.playing) {
            delay(400)
            narration.update()
        }
    }
    return narration
}
