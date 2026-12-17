package com.sambhavjain.music

import android.app.Application
import android.content.ComponentName
import android.database.ContentObserver
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** Look settings the person can change. tabs = tab ids in shown order. */
data class Looks(val tabs: List<Int>, val bar: Int, val labels: Int, val accent: Int, val dense: Boolean)

class Vm(app: Application) : AndroidViewModel(app) {
    val store = Store.get(app)
    private var all = listOf<Song>()
    var songs by mutableStateOf(listOf<Song>()); private set
    var byId by mutableStateOf(mapOf<Long, Song>()); private set
    var loading by mutableStateOf(true); private set

    var theme by mutableStateOf(store.theme); private set
    var look by mutableStateOf(Looks(store.tabs, store.barStyle, store.labels, store.accent, store.dense)); private set
    var hideShort by mutableStateOf(store.hideShort); private set
    var playlists by mutableStateOf(store.playlists); private set
    var favourites by mutableStateOf(store.favourites); private set

    var currentId by mutableStateOf<Long?>(null); private set
    var playing by mutableStateOf(false); private set
    var shuffle by mutableStateOf(store.shuffle); private set
    var repeat by mutableIntStateOf(store.repeat); private set
    var queue by mutableStateOf(listOf<Long>()); private set
    var index by mutableIntStateOf(0); private set

    var player: MediaController? = null; private set
    private val future = MediaController.Builder(app, SessionToken(app, ComponentName(app, PlaybackService::class.java))).buildAsync()
    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { reload() }
    }

    init {
        app.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        future.addListener({
            val p = runCatching { future.get() }.getOrNull() ?: return@addListener
            player = p
            p.addListener(object : Player.Listener {
                override fun onEvents(player: Player, events: Player.Events) = sync()
            })
            sync()
            restore()
        }, ContextCompat.getMainExecutor(app))
    }

    override fun onCleared() {
        getApplication<Application>().contentResolver.unregisterContentObserver(observer)
        MediaController.releaseFuture(future)
    }

    private fun sync() {
        val p = player ?: return
        currentId = p.currentMediaItem?.mediaId?.toLongOrNull()
        playing = p.playWhenReady && p.playbackState != Player.STATE_ENDED
        shuffle = p.shuffleModeEnabled
        repeat = p.repeatMode
        queue = List(p.mediaItemCount) { p.getMediaItemAt(it).mediaId.toLong() }
        index = p.currentMediaItemIndex
    }

    fun reload() = viewModelScope.launch {
        val list = withContext(Dispatchers.IO) { runCatching { loadSongs(getApplication()) }.getOrDefault(emptyList()) }
        all = list
        byId = list.associateBy { it.id }
        filter()
        loading = false
        restore()
    }

    private fun filter() { songs = if (hideShort) all.filter { it.durationMs >= 30_000 } else all }

    /** Put the last queue back, paused. */
    private fun restore() {
        val p = player ?: return
        if (p.mediaItemCount > 0 || byId.isEmpty()) return
        val saved = store.queue.mapNotNull { byId[it] }
        if (saved.isEmpty()) return
        val at = saved.indexOfFirst { it.id == store.queue.getOrNull(store.queueIndex) }.coerceAtLeast(0)
        p.shuffleModeEnabled = store.shuffle
        p.repeatMode = store.repeat
        p.setMediaItems(saved.map(::item), at, store.queuePos)
        p.prepare()
    }

    private fun item(s: Song) = MediaItem.Builder()
        .setMediaId(s.id.toString())
        .setMediaMetadata(
            MediaMetadata.Builder().setTitle(s.title).setArtist(s.artist).setAlbumTitle(s.album)
                .setArtworkUri(android.content.ContentUris.withAppendedId(android.net.Uri.parse("content://media/external/audio/albumart"), s.albumId))
                .build(),
        ).build()

    fun play(list: List<Song>, start: Int = 0, shuffled: Boolean = false) {
        val p = player ?: return
        if (list.isEmpty()) return
        p.shuffleModeEnabled = shuffled
        p.setMediaItems(list.map(::item), if (shuffled) list.indices.random() else start, 0)
        p.prepare()
        p.play()
    }

    fun toggle() {
        val p = player ?: return
        if (p.mediaItemCount == 0) return play(songs)
        if (playing) p.pause() else {
            if (p.playbackState == Player.STATE_ENDED) p.seekTo(0, 0)
            p.prepare(); p.play()
        }
    }

    fun next() { player?.seekToNext() }
    fun previous() { player?.seekToPrevious() }
    fun toggleShuffle() { player?.let { it.shuffleModeEnabled = !it.shuffleModeEnabled; store.shuffle = it.shuffleModeEnabled; store.save() } }
    fun cycleRepeat() {
        val p = player ?: return
        p.repeatMode = when (p.repeatMode) { Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL; Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE; else -> Player.REPEAT_MODE_OFF }
        store.repeat = p.repeatMode; store.save()
    }

    fun playNext(s: Song) { val p = player ?: return; if (p.mediaItemCount == 0) play(listOf(s)) else p.addMediaItem(p.currentMediaItemIndex + 1, item(s)) }
    fun addToQueue(s: Song) { val p = player ?: return; if (p.mediaItemCount == 0) play(listOf(s)) else p.addMediaItem(item(s)) }
    fun jump(i: Int) { player?.run { seekTo(i, 0); play() } }
    fun removeFromQueue(i: Int) { player?.removeMediaItem(i) }
    fun moveInQueue(from: Int, to: Int) { if (to in queue.indices) player?.moveMediaItem(from, to) }

    fun chooseLook(l: Looks) {
        look = l
        store.tabs = l.tabs; store.barStyle = l.bar; store.labels = l.labels; store.accent = l.accent; store.dense = l.dense; store.save()
    }
    fun chooseTheme(id: String) { theme = id; store.theme = id; store.save() }
    fun chooseHideShort(v: Boolean) { hideShort = v; store.hideShort = v; store.save(); filter() }

    fun toggleFavourite(id: Long) {
        favourites = if (id in favourites) favourites - id else favourites + id
        store.favourites = favourites; store.save()
    }

    /** A file was deleted from the phone: drop every trace of it. */
    fun forget(id: Long) {
        player?.let { p -> for (i in p.mediaItemCount - 1 downTo 0) if (p.getMediaItemAt(i).mediaId.toLong() == id) p.removeMediaItem(i) }
        favourites = favourites - id
        store.favourites = favourites
        store.plays.remove(id)
        lists(playlists.map { it.copy(songs = it.songs - id) })
        reload()
    }

    private fun lists(v: List<Playlist>) { playlists = v; store.playlists = v; store.save() }
    private fun edit(id: Long, f: (Playlist) -> Playlist) = lists(playlists.map { if (it.id == id) f(it) else it })
    fun createPlaylist(name: String, first: Long? = null) = lists(playlists + Playlist(System.currentTimeMillis(), name.trim(), listOfNotNull(first)))
    fun rename(id: Long, name: String) = edit(id) { it.copy(name = name.trim()) }
    fun delete(id: Long) = lists(playlists.filterNot { it.id == id })
    fun addTo(id: Long, add: List<Long>) = edit(id) { it.copy(songs = it.songs + add.filterNot(it.songs::contains)) }
    fun removeFrom(id: Long, song: Long) = edit(id) { it.copy(songs = it.songs - song) }
    fun reorder(id: Long, order: List<Long>) = edit(id) { p -> p.copy(songs = order + p.songs.filterNot(order::contains)) }
}
