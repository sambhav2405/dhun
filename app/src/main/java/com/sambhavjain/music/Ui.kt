@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package com.sambhavjain.music

import android.app.Activity
import android.content.Intent
import android.app.RecoverableSecurityException
import android.os.Build
import android.provider.MediaStore
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.roundToInt
import kotlin.math.sin

sealed interface Sheet {
    data class SongMenu(val song: Song, val playlist: Long? = null) : Sheet
    data class AddTo(val song: Song) : Sheet
    data class PickSongs(val playlist: Long) : Sheet
    data class PlaylistMenu(val id: Long) : Sheet
    data object Queue : Sheet
    data object Sleep : Sheet
    data object Equaliser : Sheet
}

sealed interface Ask {
    data class New(val first: Long? = null) : Ask
    data class Rename(val id: Long) : Ask
    data class Delete(val id: Long) : Ask
}

/** Navigation state shared by the screens. */
class Nav {
    var tab by mutableIntStateOf(0)
    var settings by mutableStateOf(false)
    var look by mutableStateOf(false)
    var about by mutableStateOf(false)
    var playlist by mutableStateOf<Long?>(null)
    var group by mutableStateOf<Pair<Int, String>?>(null)
    var section by mutableIntStateOf(0)
    var sheet by mutableStateOf<Sheet?>(null)
    var ask by mutableStateOf<Ask?>(null)
    var radial by mutableStateOf(false)
    /** id of a song the user asked to delete from the phone */
    var remove by mutableStateOf<Long?>(null)
    var query by mutableStateOf("")
    /** bumps when the current tab is tapped again, which means "take me to the top" */
    var topTick by mutableIntStateOf(0)
    var from = 0
    private val lists = HashMap<String, LazyListState>()
    /** every list remembers where it was left */
    fun scroll(key: String) = lists.getOrPut(key) { LazyListState() }
    fun openNow() { if (tab != 1) from = tab; tab = 1; radial = false; look = false; about = false }
    fun closeNow() { tab = from }
    fun go(t: Int) {
        if (t == 1) return openNow()
        if (t == tab && !settings && playlist == null && group == null) topTick++
        tab = t; settings = false; look = false; about = false; playlist = null; group = null; radial = false
    }
}

const val FAVOURITES = -1L

/** Keeps the open pages across rotation, so Back still goes one page at a time afterwards. */
val NavSaver: androidx.compose.runtime.saveable.Saver<Nav, Any> = androidx.compose.runtime.saveable.listSaver(
    save = { n -> listOf(n.tab, n.from, n.section, if (n.settings) 1 else 0, if (n.look) 1 else 0, if (n.about) 1 else 0, n.playlist ?: Long.MIN_VALUE, n.group?.first ?: -1, n.group?.second ?: "", n.query) },
    restore = { v ->
        Nav().also { n ->
            n.tab = v[0] as Int; n.from = v[1] as Int; n.section = v[2] as Int
            n.settings = v[3] == 1; n.look = v[4] == 1; n.about = v[5] == 1
            n.playlist = (v[6] as Long).takeIf { it != Long.MIN_VALUE }
            n.group = (v[7] as Int).takeIf { it >= 0 }?.let { it to v[8] as String }
            n.query = v[9] as String
        }
    },
)

@Composable
fun T(
    text: String, size: Int = 14, weight: FontWeight = FontWeight.Medium, color: Color = LocalSkin.current.ink,
    modifier: Modifier = Modifier, lines: Int = 1, align: TextAlign = TextAlign.Start,
) = BasicText(
    text, modifier, TextStyle(color = color, fontSize = size.sp, fontWeight = weight, textAlign = align, lineHeight = 1.25.em),
    overflow = TextOverflow.Ellipsis, maxLines = lines,
)

fun time(ms: Long) = "%d:%02d".format(ms / 60000, ms / 1000 % 60)

@Composable
fun App(vm: Vm, allowed: Boolean, ask: () -> Unit) {
    val base = SKINS.firstOrNull { it.id == vm.theme } ?: SKINS[0]
    val skin = ACCENTS.getOrNull(vm.look.accent)?.let { base.copy(accent = it) } ?: base
    val nav = rememberSaveable(saver = NavSaver) { Nav() }
    val view = LocalView.current
    SideEffect {
        val w = (view.context as Activity).window
        WindowCompat.getInsetsController(w, view).apply { isAppearanceLightStatusBars = skin.lightStatus; isAppearanceLightNavigationBars = skin.lightStatus }
    }
    val scheme = if (skin.dark) darkColorScheme(primary = skin.accent.bg, surface = skin.card.bg, onSurface = skin.card.ink, surfaceContainerHigh = skin.card.bg)
    else lightColorScheme(primary = if (skin.look == Look.BRUTAL) skin.bg[0] else skin.accent.bg, surface = skin.card.bg, onSurface = skin.card.ink, surfaceContainerHigh = skin.card.bg)
    MaterialTheme(scheme) {
        CompositionLocalProvider(LocalSkin provides skin, LocalDense provides vm.look.dense) {
            Box(Modifier.fillMaxSize().background(Brush.verticalGradient(skin.bg))) {
                if (!allowed) Permission(ask) else {
                    BackHandler(nav.radial || nav.about || nav.look || nav.settings || nav.playlist != null || nav.group != null || nav.tab != 0) {
                        when {
                            nav.radial -> nav.radial = false
                            nav.tab == 1 -> nav.closeNow()
                            nav.about -> nav.about = false
                            nav.look -> nav.look = false
                            nav.settings -> nav.settings = false
                            nav.playlist != null -> nav.playlist = null
                            nav.group != null -> nav.group = null
                            else -> nav.tab = 0
                        }
                    }
                    Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                        Box(Modifier.weight(1f).fillMaxWidth()) {
                            when {
                                nav.tab == 1 -> NowScreen(vm, nav)
                                nav.about -> About(vm, nav)
                                nav.look -> LookSettings(vm, nav)
                                nav.settings -> Settings(vm, nav)
                                nav.playlist != null -> PlaylistScreen(vm, nav, nav.playlist!!)
                                nav.group != null -> GroupScreen(vm, nav)
                                nav.tab == 2 -> Playlists(vm, nav)
                                nav.tab == 3 -> Search(vm, nav)
                                else -> Home(vm, nav)
                            }
                        }
                        if (nav.tab != 1) MiniPlayer(vm, nav)
                        NavBar(vm, nav)
                    }
                    if (nav.radial) Radial(vm, nav)
                    Sheets(vm, nav)
                    Asks(vm, nav)
                    DeleteSong(vm, nav)
                }
            }
        }
    }
}

@Composable
private fun Permission(ask: () -> Unit) {
    val s = LocalSkin.current
    Column(Modifier.fillMaxSize().padding(32.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Drawn(2, Modifier.size(150.dp))
        Spacer(Modifier.height(24.dp))
        T("Allow “Music and audio” so your songs can be shown.", 18, FontWeight.Bold, lines = 4, align = TextAlign.Center)
        Spacer(Modifier.height(20.dp))
        Tile(s.accent.bg, 24.dp, ask, Modifier.height(56.dp).fillMaxWidth()) { T("Allow", 17, FontWeight.Bold, s.accent.ink) }
    }
}

/* ---------- shared pieces ---------- */

@Composable
fun Btn(ic: Ic, label: String, tint: Tint, size: Dp = 46.dp, radius: Dp = 18.dp, icon: Dp = 24.dp, onClick: () -> Unit) =
    Tile(tint.bg, radius, onClick, Modifier.size(size), label) { Icon(ic, tint.ink, icon) }

@Composable
private fun Title(text: String, modifier: Modifier = Modifier) {
    T(text, if (LocalSkin.current.look == Look.BRUTAL) 44 else 34, FontWeight.ExtraBold, modifier = modifier, lines = 2)
}

@Composable
private fun Header(title: String, onBack: (() -> Unit)? = null, action: @Composable () -> Unit = {}) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        if (onBack != null) { Btn(Ic.BACK, "Back", s.card, onClick = onBack); Spacer(Modifier.width(14.dp)) }
        Title(title, Modifier.weight(1f))
        action()
    }
}

@Composable
private fun SongRow(vm: Vm, song: Song, tint: Tint, onClick: () -> Unit, end: @Composable () -> Unit) {
    val s = LocalSkin.current
    val t = if (vm.currentId == song.id) s.accent else tint
    val dense = LocalDense.current
    Tile(t.bg, if (s.look == Look.BRUTAL) 16.dp else 24.dp, onClick, Modifier.fillMaxWidth().padding(bottom = if (dense) 6.dp else 11.dp)) {
        Row(Modifier.padding(if (dense) 5.dp else 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(song, Modifier.size(if (dense) 40.dp else 50.dp), if (s.look == Look.BRUTAL) 10.dp else 16.dp)
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                T(song.title, 15, FontWeight.Bold, t.ink)
                T(song.artist, 12, color = t.ink.copy(.7f))
            }
            end()
        }
    }
}

@Composable
private fun RowEnd(ic: Ic, label: String, ink: Color, onClick: () -> Unit) =
    Box(Modifier.size(40.dp).clickable(onClickLabel = label, onClick = onClick), Alignment.Center) { Icon(ic, ink, 22.dp) }

private fun LazyListScope.songRows(vm: Vm, nav: Nav, list: List<Song>, playlist: Long? = null) {
    itemsIndexed(list, key = { _, it -> it.id }) { i, song ->
        val s = LocalSkin.current
        val tint = if (s.look == Look.BRUTAL) s.tint(i % 3) else s.card
        SongRow(vm, song, tint, { vm.play(list, i); nav.openNow() }) {
            RowEnd(Ic.MORE, "More", if (vm.currentId == song.id) s.accent.ink else tint.ink) { nav.sheet = Sheet.SongMenu(song, playlist) }
        }
    }
}

/** A page that scrolls. `songs`, when given, must be the last rows of the list. */
@Composable
private fun Screen(vm: Vm, nav: Nav, key: String, songs: List<Song> = emptyList(), az: Boolean = false, content: LazyListScope.() -> Unit) {
    val state = nav.scroll(key)
    Box(Modifier.fillMaxSize()) {
        LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp), content = content)
        Jumps(vm, nav, state, songs.map { it.id })
        // letters only make sense when the rows are in A to Z order
        FastScroll(state) { i -> if (!az) null else songs.getOrNull(i - (state.layoutInfo.totalItemsCount - songs.size))?.title?.firstOrNull { it.isLetterOrDigit() }?.uppercase() }
    }
}

/** "Back to top" and "show the song that is playing". Each appears only when it would help. */
@Composable
private fun BoxScope.Jumps(vm: Vm, nav: Nav, state: LazyListState, songs: List<Long>) {
    val s = LocalSkin.current
    val scope = rememberCoroutineScope()
    val seen = remember(state) { nav.topTick }
    LaunchedEffect(nav.topTick) { if (nav.topTick != seen) state.scrollToItem(0) }
    val far by remember(state) { derivedStateOf { state.firstVisibleItemIndex > 4 } }
    val current = vm.currentId
    val at = if (current == null) -1 else songs.indexOf(current)
    val hidden by remember(state, current) { derivedStateOf { state.layoutInfo.visibleItemsInfo.none { it.key == current } } }
    Column(Modifier.align(Alignment.BottomEnd).padding(end = 14.dp, bottom = 14.dp), Arrangement.spacedBy(12.dp)) {
        if (at >= 0 && hidden && songs.size > 8) Btn(Ic.DISC, "Go to the playing song", s.tint(1), 50.dp, 25.dp) {
            scope.launch { state.scrollToItem((state.layoutInfo.totalItemsCount - songs.size + at - 2).coerceAtLeast(0)) }
        }
        if (far) Btn(Ic.UP, "Back to top", s.accent, 50.dp, 25.dp) {
            scope.launch {
                if (state.firstVisibleItemIndex > 12) state.scrollToItem(8)
                state.animateScrollToItem(0)
            }
        }
    }
}

/** A handle on the right edge for long lists. It shows while scrolling and can be dragged. */
@Composable
private fun BoxScope.FastScroll(state: LazyListState, letter: (Int) -> String?) {
    val s = LocalSkin.current
    val scope = rememberCoroutineScope()
    val long by remember(state) { derivedStateOf { state.layoutInfo.totalItemsCount > 30 } }
    var drag by remember { mutableStateOf<Float?>(null) }
    var show by remember(state) { mutableStateOf(false) }
    val busy = state.isScrollInProgress || drag != null
    LaunchedEffect(state, busy) { if (busy) show = true else { delay(1800); show = false } }
    if (!long || !show) return
    val last = { (state.layoutInfo.totalItemsCount - state.layoutInfo.visibleItemsInfo.size).coerceAtLeast(1) }
    val at = drag ?: (state.firstVisibleItemIndex.toFloat() / last()).coerceIn(0f, 1f)
    val thumb = 56.dp
    // the track stops above the jump buttons
    BoxWithConstraints(Modifier.align(Alignment.TopEnd).fillMaxHeight().padding(top = 10.dp, bottom = 140.dp).width(28.dp)) {
        val range = with(LocalDensity.current) { (maxHeight - thumb).toPx() }.coerceAtLeast(1f)
        val half = with(LocalDensity.current) { thumb.toPx() / 2 }
        fun move(y: Float) {
            val f = ((y - half) / range).coerceIn(0f, 1f)
            drag = f
            scope.launch { state.scrollToItem((f * last()).roundToInt()) }
        }
        Box(
            Modifier.fillMaxSize().pointerInput(state, range) {
                detectVerticalDragGestures(
                    onDragStart = { move(it.y) }, onDragEnd = { drag = null }, onDragCancel = { drag = null },
                ) { change, _ -> change.consume(); move(change.position.y) }
            },
        ) {
            Box(
                Modifier.align(Alignment.TopEnd).offset { IntOffset(0, (at * range).roundToInt()) }.padding(end = 4.dp)
                    .size(if (drag != null) 14.dp else 9.dp, thumb)
                    .background(s.accent.bg, RoundedCornerShape(8.dp))
                    .border(1.5.dp, if (s.look == Look.BRUTAL) Color.Black else Color.White.copy(.8f), RoundedCornerShape(8.dp)),
            )
        }
    }
    val mark = if (drag != null) letter(state.firstVisibleItemIndex + 1) else null
    if (mark != null) Box(Modifier.align(Alignment.CenterEnd).padding(end = 56.dp).size(76.dp).surface(s, s.accent.bg, 24.dp), Alignment.Center) {
        T(mark, 34, FontWeight.ExtraBold, s.accent.ink)
    }
}

@Composable
private fun Note(text: String) = T(text, 15, color = LocalSkin.current.mute, lines = 5, modifier = Modifier.fillMaxWidth().padding(24.dp), align = TextAlign.Center)

@Composable
private fun Chip(text: String, on: Boolean, onClick: () -> Unit) {
    val s = LocalSkin.current
    val t = if (on) s.accent else s.card
    Tile(t.bg, 14.dp, onClick, Modifier.padding(end = 9.dp, bottom = 7.dp).height(36.dp)) { T(text, 13, FontWeight.Bold, t.ink, Modifier.padding(horizontal = 14.dp)) }
}

/* ---------- home ---------- */

private val SECTIONS = listOf("Songs", "Albums", "Artists", "Folders")

private fun groups(songs: List<Song>, section: Int): List<Pair<String, List<Song>>> = songs.groupBy {
    when (section) { 1 -> it.album; 2 -> it.artist; else -> it.folder }
}.toList().sortedBy { it.first.lowercase() }

@Composable
private fun Home(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val songs = vm.songs
    val current = vm.currentId?.let { vm.byId[it] }
    val grouped = remember(songs, nav.section) { if (nav.section == 0) emptyList() else groups(songs, nav.section) }
    Screen(vm, nav, "home${nav.section}", if (nav.section == 0) songs else emptyList(), az = nav.section == 0) {
        item {
            Row(Modifier.fillMaxWidth().padding(top = 14.dp, bottom = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Title(when (s.look) { Look.CLAY -> "Hi\nthere"; Look.BRUTAL -> "Play it\nloud"; else -> "Dhun" }, Modifier.weight(1f))
                Btn(Ic.GEAR, "Settings", s.tint(3), 50.dp, if (s.look == Look.CLAY) 25.dp else 18.dp) { nav.settings = true }
            }
        }
        if (songs.isNotEmpty()) item { Hero(vm, nav, current ?: songs[0]) }
        item {
            Row(Modifier.fillMaxWidth().padding(top = 6.dp, bottom = 18.dp), Arrangement.spacedBy(12.dp)) {
                QuickTile(Ic.SHUFFLE, "Shuffle", s.tint(1), Modifier.weight(1f)) { if (songs.isNotEmpty()) { vm.play(songs, shuffled = true); nav.openNow() } }
                QuickTile(Ic.HEARTFULL, "${vm.favourites.size} liked", s.tint(2), Modifier.weight(1f)) { nav.playlist = FAVOURITES }
                QuickTile(Ic.LIST, "${songs.size} songs", s.tint(3), Modifier.weight(1f)) { nav.section = 0 }
            }
        }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 6.dp)) {
                SECTIONS.forEachIndexed { i, name -> Chip(name, nav.section == i) { nav.section = i } }
            }
        }
        when {
            vm.loading -> item { Note("Looking for songs…") }
            songs.isEmpty() -> item { Note("No songs found. Put songs in the Music folder and they will show up here.") }
            nav.section == 0 -> songRows(vm, nav, songs)
            else -> itemsIndexed(grouped) { i, (name, list) ->
                val t = if (s.look == Look.BRUTAL) s.tint(i % 3) else s.card
                Tile(t.bg, 24.dp, { nav.group = nav.section to name }, Modifier.fillMaxWidth().padding(bottom = 11.dp)) {
                    Row(Modifier.padding(9.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (nav.section == 3) Box(Modifier.size(50.dp), Alignment.Center) { Icon(Ic.FOLDER, t.ink, 30.dp) }
                        else Cover(list[0], Modifier.size(50.dp))
                        Column(Modifier.weight(1f).padding(start = 12.dp)) {
                            T(name.substringAfterLast('/').ifBlank { "Unknown" }, 16, FontWeight.Bold, t.ink)
                            T("${list.size} songs", 12, color = t.ink.copy(.7f))
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuickTile(ic: Ic, label: String, t: Tint, modifier: Modifier, onClick: () -> Unit) {
    Tile(t.bg, 22.dp, onClick, modifier.height(70.dp)) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(ic, t.ink); T(label, 12, FontWeight.Bold, t.ink) }
    }
}

/** The theme's signature block on the home screen. */
@Composable
private fun Hero(vm: Vm, nav: Nav, song: Song) {
    val s = LocalSkin.current
    fun open() { if (vm.currentId == null) vm.play(vm.songs, vm.songs.indexOf(song).coerceAtLeast(0)); nav.openNow() }
    val playIc = if (vm.playing) Ic.PAUSE else Ic.PLAY
    Box(Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
        when (s.look) {
            Look.CLAY, Look.BRUTAL -> {
                val t = s.tint(if (s.look == Look.CLAY) 0 else 1)
                Tile(t.bg, if (s.look == Look.CLAY) 36.dp else 18.dp, ::open, Modifier.fillMaxWidth().rotate(if (s.look == Look.BRUTAL) -1.5f else 0f)) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Cover(song, Modifier.size(104.dp), if (s.look == Look.CLAY) 28.dp else 14.dp, 320)
                        Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                            T(song.title, 18, FontWeight.ExtraBold, t.ink, lines = 2)
                            T(song.artist, 13, color = t.ink.copy(.85f))
                        }
                        Btn(playIc, "Play", if (s.look == Look.CLAY) Tint(s.card.bg, s.accent.bg) else s.accent, 56.dp, if (s.look == Look.CLAY) 28.dp else 16.dp) { vm.toggle() }
                    }
                }
            }
            Look.CHUNKY -> Box(Modifier.fillMaxWidth().height(236.dp)) {
                vm.songs.asSequence().filter { it.id != song.id }.take(2).toList().forEachIndexed { i, o ->
                    Tile(
                        s.card.bg, 28.dp, { vm.play(vm.songs, vm.songs.indexOf(o)); nav.openNow() },
                        Modifier.align(if (i == 0) Alignment.CenterStart else Alignment.CenterEnd).rotate(if (i == 0) -9f else 9f), o.title,
                    ) { Cover(o, Modifier.padding(9.dp).size(112.dp), 20.dp, 320) }
                }
                Tile(s.card.bg, 30.dp, ::open, Modifier.align(Alignment.Center)) {
                    Column(Modifier.padding(10.dp).width(164.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Cover(song, Modifier.size(164.dp), 22.dp, 480)
                        T(song.title, 14, FontWeight.Bold, s.card.ink, Modifier.padding(top = 6.dp))
                    }
                }
            }
            Look.JELLY -> {
                val t = s.tint(0)
                val angle = spinning(vm.playing)
                Tile(t.bg, 36.dp, ::open, Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(88.dp).graphicsLayer { rotationZ = angle.floatValue }) { Vinyl(song, 44.dp) }
                            Spacer(Modifier.width(14.dp))
                            Column(Modifier.weight(1f)) { T(song.title, 19, FontWeight.ExtraBold, t.ink, lines = 2); T(song.artist, 13, color = t.ink.copy(.8f)) }
                        }
                        Row(Modifier.padding(top = 14.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
                            Btn(Ic.PREV, "Previous", s.card, 52.dp) { vm.previous() }
                            Tile(s.accent.bg, 22.dp, { vm.toggle() }, Modifier.size(92.dp, 54.dp), "Play or pause") { Icon(playIc, s.accent.ink, 28.dp) }
                            Btn(Ic.NEXT, "Next", s.card, 52.dp) { vm.next() }
                        }
                    }
                }
            }
        }
    }
}

/** Degrees that advance only while music plays and the screen is being drawn. */
@Composable
private fun spinning(on: Boolean): MutableFloatState {
    val angle = remember { mutableFloatStateOf(0f) }
    LaunchedEffect(on) {
        var last = 0L
        while (on) withFrameNanos { if (last != 0L) angle.floatValue = (angle.floatValue + (it - last) / 1e9f * 40f) % 360f; last = it }
    }
    return angle
}

@Composable
private fun Vinyl(song: Song?, label: Dp) = Box(Modifier.fillMaxSize(), Alignment.Center) {
    Canvas(Modifier.fillMaxSize()) {
        val r = size.minDimension / 2
        drawCircle(Color(0xFF4B2740), r)
        var i = .92f
        while (i > .45f) { drawCircle(Color.White.copy(.09f), r * i, style = Stroke(1.5f)); i -= .07f }
    }
    Cover(song, Modifier.size(label), label / 2, 320)
}

/* ---------- now playing ---------- */

/** Position and length, polled only while the screen is visible. */
@Composable
private fun position(vm: Vm): State<Pair<Long, Long>> {
    val owner = LocalLifecycleOwner.current
    return produceState(0L to 0L, vm.currentId, vm.playing, vm.player) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (true) {
                vm.player?.let { value = it.currentPosition.coerceAtLeast(0) to it.duration.coerceAtLeast(0) }
                delay(if (vm.player?.isPlaying == true) 250 else 700)
            }
        }
    }
}

@Composable
private fun NowScreen(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val song = vm.currentId?.let { vm.byId[it] }
    if (song == null) {
        Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
            Drawn(5, Modifier.size(160.dp))
            Note("Nothing is playing.")
            Tile(s.accent.bg, 22.dp, { vm.play(vm.songs, shuffled = true) }, Modifier.size(180.dp, 56.dp)) { T("Shuffle all", 16, FontWeight.Bold, s.accent.ink) }
        }
        return
    }
    val pos by position(vm)
    val length = if (pos.second > 0) pos.second else song.durationMs
    var drag by remember { mutableStateOf<Float?>(null) }
    // after a seek keep showing the target until the player reports it, so the bar does not jump back for a moment
    var landing by remember(song.id) { mutableStateOf<Pair<Float, Long>?>(null) }
    val real = (pos.first.toFloat() / length.coerceAtLeast(1)).coerceIn(0f, 1f)
    val held = landing?.takeIf { System.currentTimeMillis() < it.second && abs(it.first - real) > 0.004f }?.first
    val progress = drag ?: held ?: real
    fun seek(f: Float) {
        val at = (f.coerceIn(0f, 1f) * length).toLong().coerceIn(0L, (length - 300).coerceAtLeast(0L))
        vm.player?.seekTo(at)
        landing = f.coerceIn(0f, 1f) to System.currentTimeMillis() + 1500
        drag = null
    }
    fun skip(ms: Long) {
        val p = vm.player ?: return
        val target = (p.currentPosition + ms).coerceIn(0L, (length - 300).coerceAtLeast(0L))
        p.seekTo(target)
        landing = (target.toFloat() / length.coerceAtLeast(1)).coerceIn(0f, 1f) to System.currentTimeMillis() + 1500
    }
    val liked = song.id in vm.favourites
    val playIc = if (vm.playing) Ic.PAUSE else Ic.PLAY

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // the art shrinks on short screens so the controls stay in view
        val art = minOf(maxWidth - 56.dp, maxHeight - 380.dp).coerceAtLeast(180.dp)
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Btn(Ic.DOWN, "Back", s.card) { nav.closeNow() }
                T("Now playing", 15, FontWeight.Bold, modifier = Modifier.weight(1f), align = TextAlign.Center)
                Btn(Ic.MORE, "More", s.card) { nav.sheet = Sheet.SongMenu(song) }
            }
            when (s.look) {
                Look.CLAY -> Turntable(vm, song, art)
                Look.CHUNKY -> Dial(vm, song, art, progress, { drag = it }, ::seek)
                Look.BRUTAL -> Box(Modifier.size(art).surface(s, Color.White, 18.dp)) { Cover(song, Modifier.fillMaxSize().padding(3.dp), 14.dp, 900) }
                Look.JELLY -> Box(Modifier.size(art).surface(s, s.tint((song.id % 4).toInt()).bg, 44.dp)) { Cover(song, Modifier.fillMaxSize().padding(6.dp), 38.dp, 900) }
            }
            Spacer(Modifier.height(16.dp))
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                val sticker = s.look == Look.BRUTAL
                val ink = if (sticker) s.tint(1).ink else s.ink
                Column(
                    Modifier.weight(1f).padding(end = 14.dp).then(if (sticker) Modifier.rotate(-1.5f).surface(s, s.tint(1).bg, 14.dp).padding(horizontal = 12.dp, vertical = 8.dp) else Modifier),
                ) {
                    T(song.title, 23, FontWeight.ExtraBold, ink, lines = 2)
                    T(song.artist, 14, color = ink.copy(.7f))
                }
                Btn(if (liked) Ic.HEARTFULL else Ic.HEART, "Like", if (liked) s.tint(if (s.look == Look.CHUNKY) 1 else 0) else s.card, 52.dp) { vm.toggleFavourite(song.id) }
            }
            if (s.look != Look.CHUNKY) Seek(progress, song.id, { drag = it }, ::seek) else Spacer(Modifier.height(8.dp))
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
                T(time((progress * length).toLong()), 12, color = s.mute)
                Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                    T("−10s", 13, FontWeight.Bold, s.mute, Modifier.clickable { skip(-10_000) }.padding(horizontal = 10.dp, vertical = 6.dp))
                    T("+10s", 13, FontWeight.Bold, s.mute, Modifier.clickable { skip(10_000) }.padding(horizontal = 10.dp, vertical = 6.dp))
                }
                T(time(length), 12, color = s.mute)
            }
            Row(Modifier.padding(top = 10.dp, bottom = 16.dp), Arrangement.spacedBy(22.dp), Alignment.CenterVertically) {
                val side = when (s.look) { Look.CLAY -> s.tint(2); Look.JELLY -> s.tint(0); else -> s.card }
                val r = if (s.look == Look.CLAY) 32.dp else 22.dp
                Btn(Ic.PREV, "Previous", side, 64.dp, r, 28.dp) { vm.previous() }
                Btn(playIc, "Play or pause", s.accent, 84.dp, if (s.look == Look.BRUTAL) 18.dp else if (s.look == Look.CHUNKY) 32.dp else 42.dp, 36.dp) { vm.toggle() }
                Btn(Ic.NEXT, "Next", side, 64.dp, r, 28.dp) { vm.next() }
            }
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.SpaceBetween) {
                Btn(Ic.SHUFFLE, "Shuffle", if (vm.shuffle) s.accent else s.card, 48.dp) { vm.toggleShuffle() }
                Btn(if (vm.repeat == 1) Ic.ONE else Ic.REPEAT, "Repeat", if (vm.repeat != 0) s.accent else s.card, 48.dp) { vm.cycleRepeat() }
                Btn(Ic.MOON, "Sleep timer", if (Fx.sleepMinutes > 0 || Fx.stopAtSongEnd) s.accent else s.card, 48.dp) { nav.sheet = Sheet.Sleep }
                Btn(Ic.EQ, "Equaliser", s.card, 48.dp) { nav.sheet = Sheet.Equaliser }
                Btn(Ic.PLUS, "Add to playlist", s.card, 48.dp) { nav.sheet = Sheet.AddTo(song) }
                Btn(Ic.QUEUE, "Queue", s.card, 48.dp) { nav.sheet = Sheet.Queue }
            }
        }
    }
}

@Composable
private fun Turntable(vm: Vm, song: Song, size: Dp) {
    val s = LocalSkin.current
    val angle = spinning(vm.playing)
    val arm by animateFloatAsState(if (vm.playing) 24f else -2f, label = "arm")
    Box(Modifier.size(size).surface(s, s.tint(1).bg, size / 5)) {
        Box(Modifier.fillMaxSize().padding(size * .07f).graphicsLayer { rotationZ = angle.floatValue }) { Vinyl(song, size * .46f) }
        Column(
            Modifier.align(Alignment.TopEnd).padding(top = size * .07f, end = size * .09f)
                .graphicsLayer { rotationZ = arm; transformOrigin = TransformOrigin(.5f, 0f) },
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.size(28.dp).surface(s, s.tint(2).bg, 14.dp))
            Box(Modifier.size(12.dp, size * .34f).surface(s, s.card.bg, 6.dp))
            Box(Modifier.size(22.dp, 28.dp).surface(s, s.accent.bg, 8.dp))
        }
    }
}

private fun turn(o: Offset, box: IntSize): Float {
    val a = atan2(o.x - box.width / 2f, -(o.y - box.height / 2f)) / (2 * Math.PI).toFloat()
    return if (a < 0) a + 1 else a
}

/** Round seek ring around a spinning cover. */
@Composable
private fun Dial(vm: Vm, song: Song, size: Dp, progress: Float, onDrag: (Float) -> Unit, onDone: (Float) -> Unit) {
    val angle = spinning(vm.playing)
    var last by remember { mutableFloatStateOf(0f) }
    val done by rememberUpdatedState(onDone)
    Box(
        Modifier.size(size)
            .pointerInput(song.id) { detectTapGestures { done(turn(it, this.size)) } }
            .pointerInput(song.id) { detectDragGestures(onDragEnd = { done(last) }, onDragCancel = { done(last) }) { c, _ -> last = turn(c.position, this.size); onDrag(last) } },
        Alignment.Center,
    ) {
        Canvas(Modifier.fillMaxSize().padding(10.dp)) {
            val ring = Stroke(20.dp.toPx(), cap = StrokeCap.Round)
            drawArc(Color(0xFFB81F5C), 0f, 360f, false, style = ring)
            drawArc(Color(0xFFFFC94D), -90f, progress * 360f, false, style = ring)
        }
        Box(Modifier.fillMaxSize().padding(30.dp).background(Color(0xFFFFF4EE), CircleShape).padding(8.dp)) {
            Cover(song, Modifier.fillMaxSize().graphicsLayer { rotationZ = angle.floatValue }, size / 2, 900)
        }
    }
}

@Composable
private fun Seek(progress: Float, key: Long, onDrag: (Float) -> Unit, onDone: (Float) -> Unit) {
    val s = LocalSkin.current
    var last by remember { mutableFloatStateOf(0f) }
    val done by rememberUpdatedState(onDone)
    Canvas(
        Modifier.fillMaxWidth().height(if (s.look == Look.BRUTAL) 52.dp else 38.dp)
            .pointerInput(key) { detectTapGestures { done((it.x / size.width).coerceIn(0f, 1f)) } }
            .pointerInput(key) {
                detectHorizontalDragGestures(onDragEnd = { done(last) }, onDragCancel = { done(last) }) { c, _ -> last = (c.position.x / size.width).coerceIn(0f, 1f); onDrag(last) }
            },
    ) {
        if (s.look == Look.BRUTAL) {
            val n = 28
            val step = size.width / n
            repeat(n) { i ->
                val h = size.height * (.3f + .7f * abs(sin(i * 1.9f + key % 7)))
                val o = Offset(i * step, size.height - h)
                val box = Size(step * .72f, h)
                drawRect(if (i < progress * n) s.tint(1).bg else Color.White, o, box)
                drawRect(Color.Black, o, box, style = Stroke(2.dp.toPx()))
            }
        } else {
            val h = 16.dp.toPx()
            val top = Offset(0f, (size.height - h) / 2)
            val r = CornerRadius(h)
            drawRoundRect(if (s.dark) Color(0xFF241F30) else Color(0xFFF2CFB9), top, Size(size.width, h), r)
            val fill = if (s.dark) Brush.horizontalGradient(listOf(Color(0xFF8B5CFF), Color(0xFFFF5D8F), Color(0xFFFF9F43))) else SolidColor(s.accent.bg)
            drawRoundRect(fill, top, Size((size.width * progress).coerceAtLeast(h), h), r)
        }
    }
}

/* ---------- bottom bars ---------- */

@Composable
private fun MiniPlayer(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val song = vm.currentId?.let { vm.byId[it] } ?: return
    Tile(s.card.bg, if (s.look == Look.BRUTAL) 16.dp else 28.dp, { nav.openNow() }, Modifier.fillMaxWidth().padding(horizontal = 14.dp).padding(top = 6.dp, bottom = 8.dp)) {
        Row(Modifier.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
            Cover(song, Modifier.size(44.dp), 14.dp)
            Column(Modifier.weight(1f).padding(horizontal = 11.dp)) {
                T(song.title, 14, FontWeight.Bold, s.card.ink)
                T(song.artist, 12, color = s.card.ink.copy(.65f))
            }
            RowEnd(if (vm.playing) Ic.PAUSE else Ic.PLAY, "Play or pause", s.card.ink) { vm.toggle() }
            RowEnd(Ic.NEXT, "Next", s.card.ink) { vm.next() }
        }
    }
}

private val TABS = listOf(Ic.HOME to "Home", Ic.DISC to "Playing", Ic.LIST to "Lists", Ic.SEARCH to "Search")

/** Accent colours the person can pick instead of the theme's own. The first one matches the app icon. */
val ACCENTS = listOf(
    Tint(Color(0xFF5B3DF5), Color.White), Tint(Color(0xFFFF8B78), Color.White), Tint(Color(0xFF1FB89A), Color.White),
    Tint(Color(0xFFFFB020), Color(0xFF3A2400)), Tint(Color(0xFFE83E7F), Color.White), Tint(Color(0xFF2B6BFF), Color.White),
)

val LocalDense = compositionLocalOf { false }

@Composable
private fun NavBar(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val order = vm.look.tabs
    val labels = vm.look.labels
    val style = when (vm.look.bar) { 1 -> Look.CLAY; 2 -> null; else -> s.look }
    when {
        style == Look.BRUTAL -> Column(Modifier.fillMaxWidth().background(Color.White)) {
            Box(Modifier.fillMaxWidth().height(3.dp).background(Color.Black))
            Row(Modifier.fillMaxWidth().height(if (labels == 2) 54.dp else 66.dp)) {
                order.forEachIndexed { i, id ->
                    val (ic, label) = TABS[id]
                    Column(
                        Modifier.weight(1f).fillMaxHeight().background(if (nav.tab == id) s.accent.bg else Color.White).clickable(onClickLabel = label) { nav.go(id) },
                        Arrangement.Center, Alignment.CenterHorizontally,
                    ) { Icon(ic, Color.Black); if (labels != 2) T(label, 11, FontWeight.ExtraBold, Color.Black) }
                    if (i < order.lastIndex) Box(Modifier.width(3.dp).fillMaxHeight().background(Color.Black))
                }
            }
        }
        style == Look.CHUNKY -> Row(Modifier.fillMaxWidth().padding(start = 14.dp, end = 14.dp, top = 4.dp, bottom = 12.dp), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            order.forEachIndexed { i, id ->
                val (ic, label) = TABS[id]
                if (i == order.size / 2) Btn(Ic.PLUS, "Menu", s.tint(1), 68.dp, 34.dp, 30.dp) { nav.radial = true }
                Btn(ic, label, if (nav.tab == id) s.accent else s.card, 54.dp, 20.dp) { nav.go(id) }
            }
        }
        style == null -> Column(Modifier.fillMaxWidth().background(s.bar.bg)) {
            Box(Modifier.fillMaxWidth().height(1.dp).background(s.bar.ink.copy(.15f)))
            Row(Modifier.fillMaxWidth().height(if (labels == 2) 56.dp else 64.dp)) {
                order.forEach { id ->
                    val (ic, label) = TABS[id]
                    val on = nav.tab == id
                    val ink = if (on) s.accent.bg else s.bar.ink
                    Column(Modifier.weight(1f).fillMaxHeight().clickable(onClickLabel = label) { nav.go(id) }, Arrangement.Center, Alignment.CenterHorizontally) {
                        Box(Modifier.height(30.dp).width(54.dp).background(if (on) s.accent.bg.copy(.18f) else Color.Transparent, RoundedCornerShape(15.dp)), Alignment.Center) { Icon(ic, ink) }
                        if (labels != 2) T(label, 11, if (on) FontWeight.ExtraBold else FontWeight.Medium, ink)
                    }
                }
            }
        }
        else -> Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 16.dp, bottom = 10.dp, top = 2.dp).height(if (labels == 1) 72.dp else 68.dp)
                .surface(s, s.bar.bg, 34.dp).padding(horizontal = 9.dp),
            Arrangement.SpaceBetween, Alignment.CenterVertically,
        ) {
            order.forEach { id ->
                val (ic, label) = TABS[id]
                if (nav.tab == id) {
                    val t = if (s.look == Look.JELLY && vm.look.accent < 0) s.tint(0) else s.accent
                    Tile(t.bg, 26.dp, { nav.go(id) }, Modifier.height(50.dp), label) {
                        Row(Modifier.padding(horizontal = if (labels == 2) 14.dp else 18.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(ic, t.ink)
                            if (labels != 2) { Spacer(Modifier.width(7.dp)); T(label, 14, FontWeight.ExtraBold, t.ink) }
                        }
                    }
                } else Column(Modifier.widthIn(min = 52.dp).height(54.dp).clickable(onClickLabel = label) { nav.go(id) }, Arrangement.Center, Alignment.CenterHorizontally) {
                    Icon(ic, s.bar.ink)
                    if (labels == 1) T(label, 10, color = s.bar.ink)
                }
            }
        }
    }
}

/** Chakri's round menu. */
@Composable
private fun Radial(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val song = vm.currentId?.let { vm.byId[it] }
    val items = listOf<Triple<Ic, String, () -> Unit>>(
        Triple(Ic.SHUFFLE, "Shuffle") { vm.play(vm.songs, shuffled = true); nav.openNow() },
        Triple(if (vm.repeat == 1) Ic.ONE else Ic.REPEAT, "Repeat") { vm.cycleRepeat() },
        Triple(Ic.MOON, "Sleep") { nav.sheet = Sheet.Sleep },
        Triple(Ic.EQ, "Equaliser") { nav.sheet = Sheet.Equaliser },
        Triple(Ic.PLUS, "Playlist") { if (song != null) nav.sheet = Sheet.AddTo(song) else nav.ask = Ask.New() },
        Triple(if (song != null && song.id in vm.favourites) Ic.HEARTFULL else Ic.HEART, "Like") { if (song != null) vm.toggleFavourite(song.id) },
    )
    Box(
        Modifier.fillMaxSize().background(Color(0xE64A0E2E)).clickable(remember { MutableInteractionSource() }, null) { nav.radial = false },
        Alignment.Center,
    ) {
        items.forEachIndexed { i, (ic, label, run) ->
            val a = Math.toRadians(i * 60.0 - 90)
            val t = s.tint(listOf(2, 3, 0, 1, 2, 3)[i])
            Tile(t.bg, 44.dp, { nav.radial = false; run() }, Modifier.offset((cos(a) * 128).dp, (sin(a) * 128).dp).size(88.dp), label) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) { Icon(ic, t.ink); T(label, 11, FontWeight.Bold, t.ink) }
            }
        }
        Btn(Ic.CLOSE, "Close", s.accent, 76.dp, 38.dp) { nav.radial = false }
    }
}

/* ---------- playlists ---------- */

private fun playlistSongs(vm: Vm, id: Long): List<Song> =
    if (id == FAVOURITES) vm.songs.filter { it.id in vm.favourites }
    else vm.playlists.firstOrNull { it.id == id }?.songs?.mapNotNull { vm.byId[it] }.orEmpty()

@Composable
private fun Playlists(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val all = listOf(FAVOURITES to "Favourites") + vm.playlists.map { it.id to it.name }
    Screen(vm, nav, "lists") {
        item { Header("Playlists") }
        item { NewPlaylist { nav.ask = Ask.New() } }
        if (s.look == Look.CHUNKY) itemsIndexed(all, key = { _, it -> it.first }) { i, (id, name) ->
            val t = s.tint(i % 4)
            val list = playlistSongs(vm, id)
            Tile(t.bg, 28.dp, { nav.playlist = id }, Modifier.fillMaxWidth().padding(bottom = 15.dp)) {
                Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                    Cover(list.firstOrNull(), Modifier.size(66.dp), 20.dp)
                    Column(Modifier.weight(1f).padding(start = 14.dp)) { T(name, 19, FontWeight.Bold, t.ink); T("${list.size} songs", 12, color = t.ink.copy(.7f)) }
                    if (id != FAVOURITES) RowEnd(Ic.MORE, "More", t.ink) { nav.sheet = Sheet.PlaylistMenu(id) }
                }
            }
        } else itemsIndexed(all.chunked(2)) { row, pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
                pair.forEachIndexed { col, (id, name) ->
                    val t = s.tint(row * 2 + col)
                    val list = playlistSongs(vm, id)
                    Tile(t.bg, if (s.look == Look.BRUTAL) 18.dp else 32.dp, { nav.playlist = id }, Modifier.weight(1f)) {
                        Column(Modifier.padding(11.dp)) {
                            Cover(list.firstOrNull(), Modifier.fillMaxWidth().aspectRatio(1f), if (s.look == Look.BRUTAL) 12.dp else 24.dp, 480)
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f).padding(top = 6.dp)) { T(name, 16, FontWeight.ExtraBold, t.ink); T("${list.size} songs", 12, color = t.ink.copy(.7f)) }
                                if (id != FAVOURITES) RowEnd(Ic.MORE, "More", t.ink) { nav.sheet = Sheet.PlaylistMenu(id) }
                            }
                        }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun PlaylistScreen(vm: Vm, nav: Nav, id: Long) {
    val s = LocalSkin.current
    val own = vm.playlists.firstOrNull { it.id == id }
    if (id != FAVOURITES && own == null) { SideEffect { nav.playlist = null }; return }
    val songs = playlistSongs(vm, id)
    // local copy while dragging; saved when the finger lifts
    val order = remember(id, songs.map { it.id }) { mutableStateListOf<Long>().apply { addAll(songs.map { it.id }) } }
    var dragging by remember { mutableStateOf<Long?>(null) }
    var shift by remember { mutableFloatStateOf(0f) }
    val state = nav.scroll("playlist$id")
    Box(Modifier.fillMaxSize()) {
    LazyColumn(Modifier.fillMaxSize(), state, PaddingValues(start = 18.dp, end = 18.dp, bottom = 20.dp)) {
        item {
            Header(own?.name ?: "Favourites", { nav.playlist = null }) {
                if (own != null) Btn(Ic.MORE, "More", s.card) { nav.sheet = Sheet.PlaylistMenu(id) }
            }
        }
        item {
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(12.dp)) {
                Tile(s.accent.bg, 22.dp, { if (songs.isNotEmpty()) { vm.play(songs); nav.openNow() } }, Modifier.weight(1f).height(56.dp), "Play") { Icon(Ic.PLAY, s.accent.ink, 28.dp) }
                Btn(Ic.SHUFFLE, "Shuffle", s.tint(1), 56.dp, 22.dp) { if (songs.isNotEmpty()) { vm.play(songs, shuffled = true); nav.openNow() } }
                if (own != null) Btn(Ic.PLUS, "Add songs", s.tint(2), 56.dp, 22.dp) { nav.sheet = Sheet.PickSongs(id) }
            }
        }
        if (songs.isEmpty()) item { Note(if (own == null) "Tap the heart on a song and it will appear here." else "This playlist is empty. Tap + to add songs.") }
        itemsIndexed(order, key = { _, song -> song }) { i, songId ->
            val song = vm.byId[songId] ?: return@itemsIndexed
            val tint = if (s.look == Look.BRUTAL) s.tint(i % 3) else s.card
            Box(Modifier.zIndex(if (dragging == songId) 1f else 0f).graphicsLayer { translationY = if (dragging == songId) shift else 0f }) {
                SongRow(vm, song, tint, { vm.play(songs, songs.indexOfFirst { it.id == songId }.coerceAtLeast(0)); nav.openNow() }) {
                    val ink = if (vm.currentId == songId) s.accent.ink else tint.ink
                    RowEnd(Ic.MORE, "More", ink) { nav.sheet = Sheet.SongMenu(song, id.takeIf { own != null }) }
                    if (own != null) Box(
                        Modifier.size(40.dp).pointerInput(songId, order) {
                            detectDragGestures(
                                onDragStart = { dragging = songId; shift = 0f },
                                onDragEnd = { dragging = null; vm.reorder(id, order.toList()) },
                                onDragCancel = { dragging = null },
                            ) { change, delta ->
                                change.consume()
                                shift += delta.y
                                val from = order.indexOf(songId)
                                val step = state.layoutInfo.visibleItemsInfo.firstOrNull { it.key == songId }?.size?.toFloat() ?: return@detectDragGestures
                                if (shift > step / 2 && from < order.lastIndex) { order.add(from + 1, order.removeAt(from)); shift -= step }
                                else if (shift < -step / 2 && from > 0) { order.add(from - 1, order.removeAt(from)); shift += step }
                            }
                        },
                        Alignment.Center,
                    ) { Icon(Ic.DRAG, ink, 22.dp) }
                }
            }
        }
    }
    Jumps(vm, nav, state, order.toList())
    FastScroll(state) { null }
    }
}

@Composable
private fun GroupScreen(vm: Vm, nav: Nav) {
    val (section, name) = nav.group ?: return
    val list = remember(vm.songs, section, name) {
        groups(vm.songs, section).firstOrNull { it.first == name }?.second.orEmpty().let { l -> if (section == 1) l.sortedBy { it.track } else l }
    }
    val s = LocalSkin.current
    Screen(vm, nav, "group$section/$name", list) {
        item { Header(name.substringAfterLast('/').ifBlank { "Unknown" }, { nav.group = null }) { Btn(Ic.SHUFFLE, "Shuffle", s.accent) { vm.play(list, shuffled = true); nav.openNow() } } }
        songRows(vm, nav, list)
    }
}

@Composable
private fun NewPlaylist(onClick: () -> Unit) {
    val s = LocalSkin.current
    val card = if (s.look == Look.BRUTAL) s.tint(1) else s.card
    val badge = if (s.look == Look.JELLY) s.tint(0) else s.accent
    Tile(card.bg, if (s.look == Look.BRUTAL) 18.dp else 30.dp, onClick, Modifier.fillMaxWidth().padding(bottom = 18.dp), "New playlist") {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(54.dp).surface(s, badge.bg, 20.dp), Alignment.Center) { Icon(Ic.PLUS, badge.ink, 28.dp) }
            Column(Modifier.weight(1f).padding(start = 16.dp)) {
                T("New playlist", 18, FontWeight.ExtraBold, card.ink)
                T("Name it, then add songs", 12, color = card.ink.copy(.65f))
            }
        }
    }
}

/** Android shows its own confirmation before a file is removed (Android 11+). */
@Composable
private fun DeleteSong(vm: Vm, nav: Nav) {
    val context = LocalContext.current
    var pending by rememberSaveable { mutableStateOf<Long?>(null) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val id = pending
        pending = null
        if (id != null && result.resultCode == Activity.RESULT_OK) {
            if (Build.VERSION.SDK_INT < 30) runCatching { context.contentResolver.delete(songUri(id), null, null) }
            vm.forget(id)
        }
    }
    val wanted = nav.remove
    LaunchedEffect(wanted) {
        val id = wanted ?: return@LaunchedEffect
        nav.remove = null
        pending = id
        val resolver = context.contentResolver
        if (Build.VERSION.SDK_INT >= 30) {
            launcher.launch(IntentSenderRequest.Builder(MediaStore.createDeleteRequest(resolver, listOf(songUri(id))).intentSender).build())
        } else {
            try {
                if (resolver.delete(songUri(id), null, null) > 0) vm.forget(id)
            } catch (e: RecoverableSecurityException) {
                launcher.launch(IntentSenderRequest.Builder(e.userAction.actionIntent.intentSender).build())
            }
        }
    }
}

/* ---------- search ---------- */

private fun matches(song: Song, q: String) = song.title.contains(q, true) || song.artist.contains(q, true) || song.album.contains(q, true) || song.folder.contains(q, true)

@Composable
private fun Field(value: String, onChange: (String) -> Unit, hint: String) {
    val s = LocalSkin.current
    Row(Modifier.fillMaxWidth().height(58.dp).surface(s, s.card.bg, 24.dp).padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(Ic.SEARCH, s.card.ink)
        Box(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            if (value.isEmpty()) T(hint, 16, color = s.card.ink.copy(.5f))
            BasicTextField(value, onChange, Modifier.fillMaxWidth(), singleLine = true, textStyle = TextStyle(color = s.card.ink, fontSize = 16.sp), cursorBrush = SolidColor(s.card.ink))
        }
        if (value.isNotEmpty()) RowEnd(Ic.CLOSE, "Clear", s.card.ink) { onChange("") }
    }
}

@Composable
private fun Search(vm: Vm, nav: Nav) {
    val scope = rememberCoroutineScope()
    val q = nav.query.trim()
    val found = remember(vm.songs, q) { if (q.isEmpty()) emptyList() else vm.songs.filter { matches(it, q) } }
    val often = remember(vm.songs) { vm.songs.filter { (vm.store.plays[it.id] ?: 0) > 0 }.sortedByDescending { vm.store.plays[it.id] }.take(15) }
    Screen(vm, nav, "search", if (q.isEmpty()) often else found, az = q.isNotEmpty()) {
        item { Header("Search") }
        item { Field(nav.query, { nav.query = it; scope.launch { nav.scroll("search").scrollToItem(0) } }, "Song, artist or album"); Spacer(Modifier.height(20.dp)) }
        if (q.isEmpty()) {
            if (often.isNotEmpty()) {
                item { T("Most played", 17, FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp)) }
                songRows(vm, nav, often)
            } else item { Note("Type a song or artist name.") }
        } else if (found.isEmpty()) item { Note("No song matches. Try another name.") }
        else songRows(vm, nav, found)
    }
}

/* ---------- settings ---------- */

@Composable
private fun Settings(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    Screen(vm, nav, "settings") {
        item { Header("Settings", { nav.settings = false }) }
        item { T("Theme", 17, FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp)) }
        itemsIndexed(SKINS.chunked(2)) { _, pair ->
            Row(Modifier.fillMaxWidth().padding(bottom = 16.dp), Arrangement.spacedBy(14.dp)) {
                pair.forEach { k ->
                    Tile(s.card.bg, 26.dp, { vm.chooseTheme(k.id) }, Modifier.weight(1f), k.name) {
                        Column(Modifier.padding(11.dp)) {
                            // a tiny picture of that theme, drawn in its own style
                            Box(Modifier.fillMaxWidth().height(112.dp).background(Brush.verticalGradient(k.bg), RoundedCornerShape(18.dp)).padding(14.dp)) {
                                Box(Modifier.fillMaxWidth().height(36.dp).surface(k, k.tint(0).bg, 14.dp))
                                Row(Modifier.align(Alignment.BottomCenter), Arrangement.spacedBy(9.dp)) {
                                    listOf(k.tint(1), k.accent, k.tint(2)).forEach { Box(Modifier.size(30.dp).surface(k, it.bg, 12.dp)) }
                                }
                            }
                            T((if (vm.theme == k.id) "✓ " else "") + k.name, 16, FontWeight.ExtraBold, s.card.ink, Modifier.padding(top = 8.dp))
                            T(k.about, 11, color = s.card.ink.copy(.7f), lines = 2)
                        }
                    }
                }
            }
        }
        item {
            Tile(s.card.bg, 24.dp, { nav.look = true }, Modifier.fillMaxWidth().padding(bottom = 14.dp), "Look") {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { T("Look", 15, FontWeight.Bold, s.card.ink); T("Bottom bar, colour, size", 12, color = s.card.ink.copy(.7f)) }
                    Icon(Ic.BACK, s.card.ink, 20.dp, Modifier.rotate(180f))
                }
            }
        }
        item {
            Tile(s.card.bg, 24.dp, { vm.chooseHideShort(!vm.hideShort) }, Modifier.fillMaxWidth().padding(bottom = 14.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { T("Hide short clips", 15, FontWeight.Bold, s.card.ink); T("Files under 30 seconds", 12, color = s.card.ink.copy(.7f)) }
                    Switch(vm.hideShort, { vm.chooseHideShort(it) })
                }
            }
        }
        item {
            Tile(s.card.bg, 24.dp, { nav.about = true }, Modifier.fillMaxWidth().padding(bottom = 14.dp), "About") {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { T("About and updates", 15, FontWeight.Bold, s.card.ink); T("Version, developer, contact", 12, color = s.card.ink.copy(.7f)) }
                    Icon(Ic.BACK, s.card.ink, 20.dp, Modifier.rotate(180f))
                }
            }
        }
        item { Note("Internet is used only to check GitHub for app updates.") }
    }
}

/* ---------- look ---------- */

@Composable
private fun LookSettings(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val l = vm.look
    fun set(f: Looks.() -> Looks) = vm.chooseLook(l.f())
    @Composable fun Group(title: String) = T(title, 17, FontWeight.Bold, modifier = Modifier.padding(top = 8.dp, bottom = 10.dp))
    @Composable fun Pills(names: List<String>, on: Int, pick: (Int) -> Unit) = Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 8.dp)) {
        names.forEachIndexed { i, n -> Chip(n, on == i) { pick(i) } }
    }
    Screen(vm, nav, "look") {
        item { Header("Look", { nav.look = false }) }
        item { Group("Bottom bar") }
        item {
            val shown = l.tabs
            val hidden = (0..3).filter { it !in shown }
            Column {
                shown.forEachIndexed { i, id ->
                    val fixed = id == 0 || id == 1
                    Tile(s.card.bg, 20.dp, {}, Modifier.fillMaxWidth().padding(bottom = 8.dp)) {
                        Row(Modifier.padding(horizontal = 14.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            Icon(TABS[id].first, s.card.ink, 22.dp)
                            T(TABS[id].second, 15, FontWeight.Bold, s.card.ink, Modifier.weight(1f).padding(start = 12.dp))
                            if (i > 0) RowEnd(Ic.UP, "Move up", s.card.ink) { set { copy(tabs = tabs.toMutableList().also { it.add(i - 1, it.removeAt(i)) }) } }
                            if (i < shown.lastIndex) RowEnd(Ic.DOWN, "Move down", s.card.ink) { set { copy(tabs = tabs.toMutableList().also { it.add(i + 1, it.removeAt(i)) }) } }
                            if (!fixed) RowEnd(Ic.CLOSE, "Hide", s.card.ink) { set { copy(tabs = tabs - id) } }
                        }
                    }
                }
                if (hidden.isNotEmpty()) Row(Modifier.horizontalScroll(rememberScrollState())) {
                    hidden.forEach { id -> Chip("+ " + TABS[id].second, false) { set { copy(tabs = tabs + id) } } }
                }
            }
        }
        item { Group("Style") }
        item { Pills(listOf("Theme's own", "Floating", "Classic"), l.bar) { v -> set { copy(bar = v) } } }
        item { Group("Names under icons") }
        item { Pills(listOf("Auto", "Always", "Never"), l.labels) { v -> set { copy(labels = v) } } }
        item { Group("Colour") }
        item {
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(bottom = 10.dp), Arrangement.spacedBy(12.dp)) {
                Tile(s.card.bg, 18.dp, { set { copy(accent = -1) } }, Modifier.height(48.dp), "Theme's own colour") {
                    T((if (l.accent < 0) "✓ " else "") + "Theme", 13, FontWeight.Bold, s.card.ink, Modifier.padding(horizontal = 14.dp))
                }
                ACCENTS.forEachIndexed { i, t ->
                    Tile(t.bg, 24.dp, { set { copy(accent = i) } }, Modifier.size(48.dp), "Colour ${i + 1}") { if (l.accent == i) Icon(Ic.CHECK, t.ink) }
                }
            }
        }
        item { Group("Song list") }
        item { Pills(listOf("Comfortable", "Compact"), if (l.dense) 1 else 0) { v -> set { copy(dense = v == 1) } } }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

/* ---------- about ---------- */

@Composable
private fun About(vm: Vm, nav: Nav) {
    val s = LocalSkin.current
    val ctx = LocalContext.current
    val version = remember { runCatching { ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName }.getOrNull() ?: "" }
    fun open(uri: String, mail: Boolean = false) {
        runCatching { ctx.startActivity(Intent(if (mail) Intent.ACTION_SENDTO else Intent.ACTION_VIEW, android.net.Uri.parse(uri)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
    }
    @Composable fun Row1(title: String, sub: String, onClick: () -> Unit) =
        Tile(s.card.bg, 24.dp, onClick, Modifier.fillMaxWidth().padding(bottom = 12.dp)) {
            Column(Modifier.fillMaxWidth().padding(16.dp)) { T(title, 15, FontWeight.Bold, s.card.ink); T(sub, 12, color = s.card.ink.copy(.7f)) }
        }
    Screen(vm, nav, "about") {
        item { Header("About", { nav.about = false }) }
        item {
            Column(Modifier.fillMaxWidth().padding(bottom = 20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                Drawn(2, Modifier.size(96.dp).clip(RoundedCornerShape(28.dp)))
                T("Dhun", 26, FontWeight.ExtraBold, modifier = Modifier.padding(top = 12.dp))
                T("Version $version", 13, color = s.mute)
                T("Made by Sambhav Jain", 14, FontWeight.Bold, modifier = Modifier.padding(top = 6.dp))
            }
        }
        if (!BuildConfig.IS_PLAY) item { Row1("Check for update", "Looks at GitHub releases") { (ctx as? Activity)?.let { Updater.check(it, "dhun", "Dhun.apk", byHand = true) } } }
        item { Row1("Contact", "jainsambhav877@gmail.com") { open("mailto:jainsambhav877@gmail.com", true) } }
        item { Row1("All my apps", "sambhav2405.github.io/apps") { open("https://sambhav2405.github.io/apps/") } }
        item { Row1("Source code", "github.com/sambhav2405/dhun") { open("https://github.com/sambhav2405/dhun") } }
        item { Note("Built with Media3 and Jetpack Compose. Your music stays on your phone.") }
    }
}
