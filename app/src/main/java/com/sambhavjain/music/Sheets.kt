@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.sambhavjain.music

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.zIndex

private val Danger = Tint(Color(0xFFE5383B), Color.White)

/** Background of sheets and popups: the theme's own page colour. */
private fun Skin.page() = when (look) {
    Look.CHUNKY -> bg[1]
    Look.JELLY -> Color(0xFF0E0C13)
    else -> bg[0]
}

private fun Skin.corner() = if (look == Look.BRUTAL) 16.dp else 22.dp

@Composable
private fun SheetTitle(text: String, sub: String? = null) {
    val s = LocalSkin.current
    Column(Modifier.padding(bottom = 16.dp)) {
        T(text, 24, FontWeight.ExtraBold)
        if (sub != null) T(sub, 13, color = s.mute, lines = 2)
    }
}

/** One menu row: icon badge and label on a raised card. */
@Composable
private fun Action(ic: Ic, text: String, badge: Tint, on: Boolean = false, onClick: () -> Unit) {
    val s = LocalSkin.current
    val t = if (on) s.accent else s.card
    Tile(t.bg, s.corner(), onClick, Modifier.fillMaxWidth().padding(bottom = 11.dp)) {
        Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).background(badge.bg, RoundedCornerShape(14.dp)), Alignment.Center) { Icon(ic, badge.ink, 22.dp) }
            T(text, 16, FontWeight.Bold, t.ink, Modifier.weight(1f).padding(start = 14.dp))
            if (on) Icon(Ic.CHECK, t.ink, 22.dp)
        }
    }
}

/** A tile in a two-column choice grid. */
@Composable
private fun Choice(big: String, small: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val s = LocalSkin.current
    val t = if (on) s.accent else s.card
    Tile(t.bg, s.corner(), onClick, modifier.height(if (small.isEmpty()) 54.dp else 84.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            T(big, if (small.isEmpty()) 15 else 28, FontWeight.ExtraBold, t.ink)
            if (small.isNotEmpty()) T(small, 12, color = t.ink.copy(.7f))
        }
    }
}

@Composable
fun Sheets(vm: Vm, nav: Nav) {
    val sheet = nav.sheet ?: return
    val s = LocalSkin.current
    fun close() { nav.sheet = null }
    ModalBottomSheet(
        onDismissRequest = ::close,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = s.page(),
        dragHandle = { Box(Modifier.padding(vertical = 14.dp).size(48.dp, 6.dp).background(s.ink.copy(.35f), RoundedCornerShape(3.dp))) },
    ) {
        val area = Modifier.fillMaxWidth().heightIn(max = 600.dp)
        val pad = PaddingValues(start = 18.dp, end = 18.dp, bottom = 28.dp)
        when (sheet) {
            is Sheet.SongMenu -> LazyColumn(area, contentPadding = pad) {
                val song = sheet.song
                item {
                    Row(Modifier.padding(bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(song, Modifier.size(62.dp), 18.dp)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            T(song.title, 18, FontWeight.ExtraBold, lines = 2)
                            T("${song.artist} · ${time(song.durationMs)}", 13, color = s.mute)
                        }
                    }
                }
                item { Action(Ic.NEXT, "Play next", s.tint(0)) { vm.playNext(song); close() } }
                item { Action(Ic.QUEUE, "Add to queue", s.tint(1)) { vm.addToQueue(song); close() } }
                item { Action(Ic.PLUS, "Add to playlist", s.tint(2)) { nav.sheet = Sheet.AddTo(song) } }
                item {
                    val liked = song.id in vm.favourites
                    Action(if (liked) Ic.HEARTFULL else Ic.HEART, if (liked) "Remove from favourites" else "Add to favourites", s.tint(3)) { vm.toggleFavourite(song.id); close() }
                }
                sheet.playlist?.let { p -> item { Action(Ic.CLOSE, "Remove from this playlist", s.tint(0)) { vm.removeFrom(p, song.id); close() } } }
                item { Action(Ic.TRASH, "Delete from phone", Danger) { close(); nav.remove = song.id } }
            }

            is Sheet.AddTo -> LazyColumn(area, contentPadding = pad) {
                item { SheetTitle("Add to playlist", sheet.song.title) }
                item { Action(Ic.PLUS, "New playlist", s.tint(1)) { close(); nav.ask = Ask.New(sheet.song.id) } }
                itemsIndexed(vm.playlists) { i, p ->
                    Action(Ic.LIST, p.name, s.tint(i), sheet.song.id in p.songs) { vm.addTo(p.id, listOf(sheet.song.id)); close() }
                }
            }

            is Sheet.PickSongs -> {
                val inside = vm.playlists.firstOrNull { it.id == sheet.playlist }?.songs.orEmpty().toSet()
                LazyColumn(area, contentPadding = pad) {
                    item { SheetTitle("Add songs", "Tap a song to add or remove it · ${inside.size} added") }
                    itemsIndexed(vm.songs, key = { _, it -> it.id }) { _, song ->
                        val on = song.id in inside
                        val t = if (on) s.accent else s.card
                        Tile(t.bg, s.corner(), { if (on) vm.removeFrom(sheet.playlist, song.id) else vm.addTo(sheet.playlist, listOf(song.id)) }, Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                            Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Cover(song, Modifier.size(46.dp), 14.dp)
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    T(song.title, 14, FontWeight.Bold, t.ink)
                                    T(song.artist, 12, color = t.ink.copy(.7f))
                                }
                                Icon(if (on) Ic.CHECK else Ic.PLUS, t.ink, 22.dp, Modifier.padding(end = 6.dp))
                            }
                        }
                    }
                }
            }

            is Sheet.PlaylistMenu -> LazyColumn(area, contentPadding = pad) {
                item { SheetTitle(vm.playlists.firstOrNull { it.id == sheet.id }?.name.orEmpty()) }
                item { Action(Ic.PENCIL, "Rename", s.tint(1)) { close(); nav.ask = Ask.Rename(sheet.id) } }
                item { Action(Ic.PLUS, "Add songs", s.tint(2)) { nav.sheet = Sheet.PickSongs(sheet.id) } }
                item { Action(Ic.TRASH, "Delete playlist", Danger) { close(); nav.ask = Ask.Delete(sheet.id) } }
            }

            Sheet.Queue -> Queue(vm, area, pad)

            Sheet.Sleep -> Column(area.padding(start = 18.dp, end = 18.dp, bottom = 28.dp)) {
                SheetTitle("Sleep timer", "Music pauses by itself")
                Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                    listOf(15, 30).forEach { m -> Choice("$m", "minutes", Fx.sleepMinutes == m, Modifier.weight(1f)) { Fx.sleep(m); close() } }
                }
                Row(Modifier.padding(bottom = 12.dp), Arrangement.spacedBy(12.dp)) {
                    listOf(45, 60).forEach { m -> Choice("$m", "minutes", Fx.sleepMinutes == m, Modifier.weight(1f)) { Fx.sleep(m); close() } }
                }
                Choice("End of this song", "", Fx.stopAtSongEnd, Modifier.fillMaxWidth().padding(bottom = 12.dp)) { Fx.sleep(0, true); close() }
                Choice("Timer off", "", Fx.sleepMinutes == 0 && !Fx.stopAtSongEnd, Modifier.fillMaxWidth()) { Fx.sleep(0); close() }
            }

            Sheet.Equaliser -> Equaliser(vm, area, pad)
        }
    }
}

@Composable
private fun Queue(vm: Vm, area: Modifier, pad: PaddingValues) {
    val s = LocalSkin.current
    // local copy while dragging; the player is updated when the finger lifts
    val order = remember(vm.queue) { mutableStateListOf<Pair<String, Long>>().apply { addAll(vm.queue.mapIndexed { i, id -> "$id#$i" to id }) } }
    var dragging by remember { mutableStateOf<String?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val state = rememberLazyListState((vm.index).coerceAtLeast(0))
    LazyColumn(area, state, pad) {
        item {
            SheetTitle("Queue", "${order.size} songs" + if (vm.shuffle) " · Shuffle is on, so the play order is random" else " · Drag ≡ to reorder")
        }
        itemsIndexed(order, key = { _, it -> it.first }) { i, (key, id) ->
            val song = vm.byId[id]
            val now = key == "$id#${vm.index}"
            val t = if (now) s.accent else s.card
            Box(Modifier.zIndex(if (dragging == key) 1f else 0f).graphicsLayer { translationY = if (dragging == key) shift else 0f }) {
                Tile(t.bg, s.corner(), { vm.jump(vm.queue.indices.firstOrNull { "${vm.queue[it]}#$it" == key } ?: i) }, Modifier.fillMaxWidth().padding(bottom = 10.dp)) {
                    Row(Modifier.padding(start = 8.dp, top = 8.dp, bottom = 8.dp, end = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(song, Modifier.size(46.dp), 14.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            T(song?.title ?: "Unknown", 14, FontWeight.Bold, t.ink)
                            T(if (now) "Now playing" else song?.artist.orEmpty(), 12, if (now) FontWeight.ExtraBold else FontWeight.Medium, t.ink.copy(if (now) 1f else .7f))
                        }
                        if (!now) Box(Modifier.size(38.dp).clickable(onClickLabel = "Remove from queue") { vm.removeFromQueue(i) }, Alignment.Center) { Icon(Ic.CLOSE, t.ink.copy(.7f), 18.dp) }
                        Box(
                            Modifier.size(44.dp).pointerInput(key, order) {
                                detectDragGestures(
                                    onDragStart = { dragging = key; shift = 0f },
                                    onDragEnd = {
                                        dragging = null
                                        val from = key.substringAfter('#').toInt()
                                        val to = order.indexOfFirst { it.first == key }
                                        if (to != from) vm.moveInQueue(from, to)
                                    },
                                    onDragCancel = { dragging = null },
                                ) { change, delta ->
                                    change.consume()
                                    shift += delta.y
                                    val from = order.indexOfFirst { it.first == key }
                                    val step = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }?.size?.toFloat() ?: return@detectDragGestures
                                    if (shift > step / 2 && from < order.lastIndex) { order.add(from + 1, order.removeAt(from)); shift -= step }
                                    else if (shift < -step / 2 && from > 0) { order.add(from - 1, order.removeAt(from)); shift += step }
                                }
                            },
                            Alignment.Center,
                        ) { Icon(Ic.DRAG, t.ink, 22.dp) }
                    }
                }
            }
        }
    }
}

@Composable
private fun Equaliser(vm: Vm, area: Modifier, pad: PaddingValues) {
    val s = LocalSkin.current
    val store = vm.store
    var on by remember { mutableStateOf(store.eqOn) }
    var preset by remember { mutableIntStateOf(store.eqPreset) }
    var bass by remember { mutableFloatStateOf(store.bass.toFloat()) }
    fun apply() { store.eqOn = on; store.eqPreset = preset; store.bass = bass.toInt(); store.save(); Fx.apply(store) }
    val names = remember { runCatching { Fx.eq?.let { e -> List(e.numberOfPresets.toInt()) { e.getPresetName(it.toShort()) } } }.getOrNull().orEmpty() }
    var speed by remember { mutableFloatStateOf(store.speed) }
    var skipSilence by remember { mutableStateOf(store.skipSilence) }
    fun playback() { store.speed = speed; store.skipSilence = skipSilence; store.save(); Fx.playback(store) }
    LazyColumn(area, contentPadding = pad) {
        item { SheetTitle("Playback", "Speed of the song") }
        item {
            Row(Modifier.padding(bottom = 11.dp), Arrangement.spacedBy(8.dp)) {
                listOf(0.75f, 1f, 1.25f, 1.5f, 2f).forEach { v ->
                    Choice(if (v == 1f) "1x" else "${v}x", "", speed == v, Modifier.weight(1f)) { speed = v; playback() }
                }
            }
        }
        item { Choice(if (skipSilence) "Skip silence: on" else "Skip silence: off", "", skipSilence, Modifier.fillMaxWidth().padding(bottom = 18.dp)) { skipSilence = !skipSilence; playback() } }
        item { SheetTitle("Equaliser", if (names.isEmpty()) "Not available on this phone" else if (on) "On" else "Off · pick a sound to turn it on") }
        itemsIndexed(names.chunked(2)) { row, pair ->
            Row(Modifier.padding(bottom = 11.dp), Arrangement.spacedBy(11.dp)) {
                pair.forEachIndexed { col, n ->
                    val i = row * 2 + col
                    Choice(n, "", on && preset == i, Modifier.weight(1f)) { preset = i; on = true; apply() }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
        item {
            Column(Modifier.padding(top = 4.dp, bottom = 12.dp).fillMaxWidth().surface(s, s.card.bg, s.corner()).padding(horizontal = 16.dp, vertical = 12.dp)) {
                T("Bass boost  ${(bass / 10).toInt()}%", 14, FontWeight.Bold, s.card.ink)
                val knob = if (s.look == Look.BRUTAL) s.bg[0] else if (s.look == Look.CHUNKY) s.bg[1] else s.accent.bg
                Slider(
                    bass, { bass = it }, valueRange = 0f..1000f, onValueChangeFinished = { if (bass > 0) on = true; apply() },
                    colors = SliderDefaults.colors(thumbColor = knob, activeTrackColor = knob, inactiveTrackColor = s.card.ink.copy(.15f)),
                )
            }
        }
        if (names.isNotEmpty()) item { Choice("Turn off", "", !on, Modifier.fillMaxWidth()) { on = false; apply() } }
    }
}

/* ---------- popups ---------- */

@Composable
private fun Popup(title: String, confirm: String, tint: Tint, enabled: Boolean, onConfirm: () -> Unit, onDismiss: () -> Unit, body: @Composable () -> Unit) {
    val s = LocalSkin.current
    Dialog(onDismiss) {
        Column(Modifier.fillMaxWidth().background(s.page(), RoundedCornerShape(30.dp)).padding(20.dp)) {
            T(title, 24, FontWeight.ExtraBold, lines = 3, modifier = Modifier.padding(bottom = 16.dp))
            body()
            Row(Modifier.padding(top = 22.dp), Arrangement.spacedBy(14.dp)) {
                Tile(s.card.bg, s.corner(), onDismiss, Modifier.weight(1f).height(54.dp)) { T("Cancel", 16, FontWeight.Bold, s.card.ink) }
                Tile(tint.bg, s.corner(), { if (enabled) onConfirm() }, Modifier.weight(1f).height(54.dp).graphicsLayer { alpha = if (enabled) 1f else .45f }) {
                    T(confirm, 16, FontWeight.ExtraBold, tint.ink, align = TextAlign.Center)
                }
            }
        }
    }
}

@Composable
fun Asks(vm: Vm, nav: Nav) {
    val ask = nav.ask ?: return
    val s = LocalSkin.current
    fun close() { nav.ask = null }
    if (ask is Ask.Delete) {
        val name = vm.playlists.firstOrNull { it.id == ask.id }?.name.orEmpty()
        Popup("Delete “$name”?", "Delete", Danger, true, { vm.delete(ask.id); nav.playlist = null; close() }, ::close) {
            T("Only the playlist is removed. The songs stay on your phone.", 15, color = s.mute, lines = 4)
        }
        return
    }
    var name by remember(ask) { mutableStateOf(if (ask is Ask.Rename) vm.playlists.firstOrNull { it.id == ask.id }?.name.orEmpty() else "") }
    val focus = remember { FocusRequester() }
    fun save() {
        if (name.isBlank()) return
        if (ask is Ask.Rename) vm.rename(ask.id, name) else if (ask is Ask.New) vm.createPlaylist(name, ask.first)
        close()
    }
    Popup(if (ask is Ask.Rename) "Rename playlist" else "New playlist", if (ask is Ask.Rename) "Save" else "Create", if (s.look == Look.JELLY) s.tint(0) else s.accent, name.isNotBlank(), ::save, ::close) {
        Box(Modifier.fillMaxWidth().height(60.dp).surface(s, s.card.bg, s.corner()).padding(horizontal = 18.dp), Alignment.CenterStart) {
            if (name.isEmpty()) T("Playlist name", 18, color = s.card.ink.copy(.4f))
            BasicTextField(
                name, { name = it.take(40) }, Modifier.fillMaxWidth().focusRequester(focus), singleLine = true,
                textStyle = TextStyle(color = s.card.ink, fontSize = 18.sp, fontWeight = FontWeight.Bold), cursorBrush = SolidColor(s.card.ink),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { save() }),
            )
        }
        LaunchedEffect(ask) { focus.requestFocus() }
    }
}
