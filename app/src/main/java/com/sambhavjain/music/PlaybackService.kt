package com.sambhavjain.music

import android.app.PendingIntent
import android.content.Intent
import android.media.AudioManager
import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.os.Handler
import android.os.Looper
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSessionService
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture

/** Sleep timer and equaliser. UI and service share one process, so a plain object is enough. */
object Fx {
    private val handler = Handler(Looper.getMainLooper())
    var player: ExoPlayer? = null
    var eq: Equalizer? = null
    var boost: BassBoost? = null
    var sleepMinutes = 0
        private set
    var stopAtSongEnd = false
        private set
    private val pause = Runnable { player?.pause(); sleepMinutes = 0 }

    fun sleep(minutes: Int, songEnd: Boolean = false) {
        handler.removeCallbacks(pause)
        sleepMinutes = minutes
        stopAtSongEnd = songEnd
        player?.pauseAtEndOfMediaItems = songEnd
        if (minutes > 0) handler.postDelayed(pause, minutes * 60_000L)
    }

    fun apply(store: Store) {
        runCatching {
            eq?.let { e ->
                if (store.eqPreset in 0 until e.numberOfPresets) e.usePreset(store.eqPreset.toShort())
                e.enabled = store.eqOn
            }
            boost?.let { b -> b.setStrength(store.bass.toShort()); b.enabled = store.eqOn && store.bass > 0 }
        }
    }

    fun songEnded() { stopAtSongEnd = false; player?.pauseAtEndOfMediaItems = false }
}

@UnstableApi
class PlaybackService : MediaSessionService() {
    private var session: MediaSession? = null

    override fun onCreate() {
        super.onCreate()
        val store = Store.get(this)
        val player = ExoPlayer.Builder(this)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MUSIC).build(), true)
            .setHandleAudioBecomingNoisy(true)
            .setWakeMode(C.WAKE_MODE_LOCAL)
            .build()
        val audioSession = (getSystemService(AUDIO_SERVICE) as AudioManager).generateAudioSessionId()
        player.audioSessionId = audioSession
        Fx.player = player
        Fx.eq = runCatching { Equalizer(0, audioSession) }.getOrNull()
        Fx.boost = runCatching { BassBoost(0, audioSession) }.getOrNull()
        Fx.apply(store)

        player.addListener(object : Player.Listener {
            override fun onMediaItemTransition(item: MediaItem?, reason: Int) {
                val id = item?.mediaId?.toLongOrNull() ?: return
                if (player.isPlaying || reason == Player.MEDIA_ITEM_TRANSITION_REASON_AUTO) count(id)
                remember()
            }
            override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) {
                if (reason == Player.PLAY_WHEN_READY_CHANGE_REASON_END_OF_MEDIA_ITEM) Fx.songEnded()
                if (playWhenReady && player.currentPosition < 1000) player.currentMediaItem?.mediaId?.toLongOrNull()?.let(::count)
                if (!playWhenReady) remember()
            }
            private var last = 0L
            private fun count(id: Long) {
                if (id == last) return
                last = id
                store.plays[id] = (store.plays[id] ?: 0) + 1
            }
        })

        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        session = MediaSession.Builder(this, player)
            .setSessionActivity(open)
            .setCallback(object : MediaSession.Callback {
                // controllers send only the media id; the uri is rebuilt here
                override fun onAddMediaItems(s: MediaSession, c: MediaSession.ControllerInfo, items: MutableList<MediaItem>): ListenableFuture<MutableList<MediaItem>> =
                    Futures.immediateFuture(items.mapNotNull { m -> m.mediaId.toLongOrNull()?.let { m.buildUpon().setUri(songUri(it)).build() } }.toMutableList())
            })
            .build()
    }

    private fun remember() {
        val p = session?.player ?: return
        val store = Store.get(this)
        if (p.mediaItemCount > 0) {
            store.queue = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId.toLong() }
            store.queueIndex = p.currentMediaItemIndex
            store.queuePos = p.currentPosition
        }
        store.shuffle = p.shuffleModeEnabled
        store.repeat = p.repeatMode
        store.save()
    }

    override fun onGetSession(controllerInfo: MediaSession.ControllerInfo) = session

    // swiped away while paused: nothing keeps running
    override fun onTaskRemoved(rootIntent: Intent?) {
        val p = session?.player
        if (p == null || !p.playWhenReady || p.mediaItemCount == 0) { remember(); stopSelf() }
    }

    override fun onDestroy() {
        remember()
        Fx.sleep(0)
        Fx.eq?.release(); Fx.boost?.release(); Fx.eq = null; Fx.boost = null; Fx.player = null
        session?.run { player.release(); release() }
        session = null
        super.onDestroy()
    }
}
