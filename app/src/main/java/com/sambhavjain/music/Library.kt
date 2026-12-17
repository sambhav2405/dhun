package com.sambhavjain.music

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import android.provider.MediaStore.Audio.Media as M
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class Song(
    val id: Long, val title: String, val artist: String, val album: String,
    val albumId: Long, val folder: String, val durationMs: Long, val track: Int, val added: Long,
) {
    val uri: Uri get() = songUri(id)
}

fun songUri(id: Long): Uri = ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)

fun loadSongs(ctx: Context): List<Song> {
    val cols = arrayOf(M._ID, M.TITLE, M.ARTIST, M.ALBUM, M.ALBUM_ID, M.RELATIVE_PATH, M.DURATION, M.TRACK, M.DATE_ADDED)
    val out = ArrayList<Song>()
    ctx.contentResolver.query(
        M.EXTERNAL_CONTENT_URI, cols,
        "${M.IS_RINGTONE}=0 AND ${M.IS_NOTIFICATION}=0 AND ${M.IS_ALARM}=0", null, "${M.TITLE} COLLATE NOCASE",
    )?.use { q ->
        while (q.moveToNext()) {
            val artist = q.getString(2)?.takeUnless { it == "<unknown>" } ?: "Unknown artist"
            out += Song(
                q.getLong(0), q.getString(1) ?: "Unknown", artist, q.getString(3) ?: "", q.getLong(4),
                (q.getString(5) ?: "").trimEnd('/'), q.getLong(6), q.getInt(7), q.getLong(8),
            )
        }
    }
    return out
}

data class Playlist(val id: Long, val name: String, val songs: List<Long>)

/** Small JSON file: playlists, favourites, play counts, last queue and settings. */
class Store private constructor(ctx: Context) {
    private val file = AtomicFile(File(ctx.filesDir, "data.json"))
    var theme = "a"
    var hideShort = true
    var playlists = listOf<Playlist>()
    var favourites = setOf<Long>()
    val plays = HashMap<Long, Int>()
    var queue = listOf<Long>()
    var queueIndex = 0
    var queuePos = 0L
    var shuffle = false
    var repeat = 0
    var eqOn = false
    var eqPreset = 0
    var bass = 0
    var speed = 1f
    var skipSilence = false
    /** Look settings: tab ids in shown order (0 Home, 1 Playing, 2 Lists, 3 Search), bar style, labels, accent index, density */
    var tabs = listOf(0, 1, 2, 3)
    var barStyle = 0
    var labels = 0
    var accent = -1
    var dense = false

    init {
        runCatching {
            val j = JSONObject(String(file.readFully()))
            theme = j.optString("theme", "a")
            hideShort = j.optBoolean("hideShort", true)
            playlists = j.getJSONArray("playlists").let { a ->
                List(a.length()) { a.getJSONObject(it).let { p -> Playlist(p.getLong("id"), p.getString("name"), p.getJSONArray("songs").longs()) } }
            }
            favourites = j.getJSONArray("favourites").longs().toSet()
            j.getJSONObject("plays").let { m -> m.keys().forEach { plays[it.toLong()] = m.getInt(it) } }
            queue = j.getJSONArray("queue").longs()
            queueIndex = j.optInt("queueIndex")
            queuePos = j.optLong("queuePos")
            shuffle = j.optBoolean("shuffle")
            repeat = j.optInt("repeat")
            eqOn = j.optBoolean("eqOn")
            eqPreset = j.optInt("eqPreset")
            bass = j.optInt("bass")
            speed = j.optDouble("speed", 1.0).toFloat().coerceIn(0.5f, 2.5f)
            skipSilence = j.optBoolean("skipSilence")
            tabs = j.optString("tabs", "0,1,2,3").split(',').mapNotNull { it.trim().toIntOrNull() }.filter { it in 0..3 }.distinct().let { if (0 !in it || 1 !in it) listOf(0, 1, 2, 3) else it }
            barStyle = j.optInt("barStyle")
            labels = j.optInt("labels")
            accent = j.optInt("accent", -1)
            dense = j.optBoolean("dense")
        }
    }

    private fun JSONArray.longs() = List(length()) { getLong(it) }

    fun save() {
        val j = JSONObject()
            .put("theme", theme).put("hideShort", hideShort)
            .put("playlists", JSONArray(playlists.map { JSONObject().put("id", it.id).put("name", it.name).put("songs", JSONArray(it.songs)) }))
            .put("favourites", JSONArray(favourites.toList()))
            .put("plays", JSONObject().also { m -> plays.forEach { (k, v) -> m.put(k.toString(), v) } })
            .put("queue", JSONArray(queue)).put("queueIndex", queueIndex).put("queuePos", queuePos)
            .put("shuffle", shuffle).put("repeat", repeat)
            .put("eqOn", eqOn).put("eqPreset", eqPreset).put("bass", bass).put("speed", speed.toDouble()).put("skipSilence", skipSilence)
            .put("tabs", tabs.joinToString(",")).put("barStyle", barStyle).put("labels", labels).put("accent", accent).put("dense", dense)
        val out = file.startWrite()
        runCatching { out.write(j.toString().toByteArray()); file.finishWrite(out) }.onFailure { file.failWrite(out) }
    }

    companion object {
        @Volatile private var one: Store? = null
        fun get(ctx: Context) = one ?: synchronized(this) { one ?: Store(ctx.applicationContext).also { one = it } }
    }
}
