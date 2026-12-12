package com.sambhavjain.music

import android.graphics.Bitmap
import android.util.LruCache
import android.util.Size
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size as GSize
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Fill
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

enum class Look { CLAY, CHUNKY, BRUTAL, JELLY }

/** A colour pair: surface and the ink that goes on it. */
data class Tint(val bg: Color, val ink: Color)

data class Skin(
    val id: String, val name: String, val about: String, val look: Look,
    val bg: List<Color>, val ink: Color, val card: Tint, val accent: Tint, val tints: List<Tint>,
    val bar: Tint, val dark: Boolean, val lightStatus: Boolean,
) {
    val mute get() = ink.copy(alpha = .68f)
    fun tint(i: Int) = tints[i.mod(tints.size)]
}

private fun c(v: Long) = Color(0xFF000000 or v)
private val White = Color.White
private val Black = c(0x0B0B0F)

val SKINS = listOf(
    Skin(
        "a", "Gubbara", "Puffy clay, turntable", Look.CLAY, listOf(c(0xFFEEDE), c(0xFFEEDE)), c(0x4B2740),
        Tint(c(0xFFF8F1), c(0x4B2740)), Tint(c(0xFF8B78), White),
        listOf(Tint(c(0xFF8B78), White), Tint(c(0xA6ECD0), c(0x0F4A38)), Tint(c(0xFFD874), c(0x5C3A00)), Tint(c(0xCDBDFF), c(0x33206B))),
        Tint(c(0xFFF8F1), c(0x8F6B7D)), dark = false, lightStatus = true,
    ),
    Skin(
        "b", "Chakri", "Pink 3D, round dial and menu", Look.CHUNKY, listOf(c(0xFF9A8B), c(0xFF5C8A), c(0xE83E7F)), White,
        Tint(c(0xFFF4EE), c(0x5A0F35)), Tint(c(0x4A0E2E), White),
        listOf(Tint(c(0xFFF4EE), c(0x5A0F35)), Tint(c(0xFFC94D), c(0x5A2500)), Tint(c(0x35D9A5), c(0x04402B)), Tint(c(0x7A3CFF), White)),
        Tint(c(0xFFF4EE), c(0x5A0F35)), dark = false, lightStatus = false,
    ),
    Skin(
        "c", "Dhol", "Bold neo brutalism", Look.BRUTAL, listOf(c(0x2B4BFF), c(0x2B4BFF)), White,
        Tint(White, Black), Tint(c(0xFF5A36), Black),
        listOf(Tint(White, Black), Tint(c(0xCDF94A), Black), Tint(c(0xFFB3DC), Black), Tint(c(0xFF5A36), Black)),
        Tint(White, Black), dark = false, lightStatus = false,
    ),
    Skin(
        "d", "Jelly Night", "True black, jelly buttons", Look.JELLY, listOf(Color.Black, Color.Black), White,
        Tint(c(0x16131D), White), Tint(c(0xFF9F43), c(0x3A1A00)),
        listOf(Tint(c(0x8B5CFF), White), Tint(c(0xFF9F43), c(0x3A1A00)), Tint(c(0x3EE6C4), c(0x00372C)), Tint(c(0xFF5D8F), White)),
        Tint(c(0x17131F), c(0x9C93AC)), dark = true, lightStatus = false,
    ),
)

val LocalSkin = compositionLocalOf { SKINS[0] }

/** The theme's way of drawing a raised surface. */
fun Modifier.surface(s: Skin, color: Color, radius: Dp, down: Boolean = false): Modifier {
    val shape = RoundedCornerShape(radius)
    return when (s.look) {
        Look.CLAY -> shadow(if (down) 2.dp else 9.dp, shape, ambientColor = c(0xB25C42), spotColor = c(0xB25C42))
            .clip(shape).drawBehind {
                drawRect(color)
                drawRect(Brush.verticalGradient(0f to White.copy(.55f), .22f to Color.Transparent, .78f to Color.Transparent, 1f to c(0x963C28).copy(.16f)))
            }
        Look.CHUNKY -> drawBehind {
            val r = CornerRadius(radius.toPx())
            val drop = if (down) 2.dp.toPx() else 6.dp.toPx()
            drawRoundRect(lerp(color, c(0x50001F), .28f), Offset(0f, drop), size, r)
            drawRoundRect(color, Offset.Zero, size, r)
            drawRoundRect(White.copy(.45f), Offset(1.5.dp.toPx(), 1.5.dp.toPx()), GSize(size.width - 3.dp.toPx(), size.height - 3.dp.toPx()), r, Stroke(1.5.dp.toPx()))
        }
        Look.BRUTAL -> drawBehind {
            val r = CornerRadius(radius.coerceAtMost(18.dp).toPx())
            val drop = if (down) 1.dp.toPx() else 4.dp.toPx()
            drawRoundRect(Black, Offset(drop, drop), size, r)
            drawRoundRect(color, Offset.Zero, size, r)
            drawRoundRect(Black, Offset.Zero, size, r, Stroke(3.dp.toPx()))
        }
        Look.JELLY -> {
            val bright = color.red + color.green + color.blue > 1f
            shadow(if (bright) 12.dp else 3.dp, shape, ambientColor = color, spotColor = color)
                .clip(shape).drawBehind {
                    drawRect(color)
                    drawRect(Brush.verticalGradient(0f to White.copy(if (bright) .25f else .12f), .35f to Color.Transparent, .7f to Color.Transparent, 1f to Color.Black.copy(.28f)))
                    if (bright) drawRoundRect(
                        Brush.verticalGradient(listOf(White.copy(.45f), Color.Transparent), endY = size.height * .3f),
                        Offset(size.width * .16f, 3.dp.toPx()), GSize(size.width * .68f, (size.height * .24f).coerceAtMost(22.dp.toPx())), CornerRadius(100f),
                    )
                }
        }
    }
}

/** A pressable raised surface. */
@Composable
fun Tile(
    color: Color, radius: Dp, onClick: () -> Unit, modifier: Modifier = Modifier, label: String? = null,
    align: Alignment = Alignment.Center, content: @Composable BoxScope.() -> Unit,
) {
    val s = LocalSkin.current
    val source = remember { MutableInteractionSource() }
    val down by source.collectIsPressedAsState()
    Box(
        modifier
            .graphicsLayer { if (down) { scaleX = .96f; scaleY = .96f; translationY = 2.dp.toPx() } }
            .surface(s, color, radius, down)
            .clickable(source, null, onClick = onClick)
            .then(if (label != null) Modifier.semantics { contentDescription = label } else Modifier),
        contentAlignment = align, content = content,
    )
}

enum class Ic(val d: String, val solid: Boolean = false) {
    HOME("M3 11l9-8 9 8M5 10v10h5v-6h4v6h5V10"),
    DISC("M12 3a9 9 0 1 0 0 18a9 9 0 1 0 0-18M12 10a2 2 0 1 0 0 4a2 2 0 1 0 0-4"),
    LIST("M4 6h11M4 12h11M4 18h7M19 8v9M19 17a2 2 0 1 1-4 0a2 2 0 0 1 4 0"),
    SEARCH("M11 4a7 7 0 1 0 0 14a7 7 0 1 0 0-14M20 20l-4-4"),
    PLAY("M8 5v14l11-7z", true), PAUSE("M7 5h3v14H7zM14 5h3v14h-3z", true),
    PREV("M5 5h2.5v14H5zM19 5l-10 7 10 7z", true), NEXT("M16.5 5H19v14h-2.5zM5 5l10 7-10 7z", true),
    SHUFFLE("M3 7h3c5 0 7 10 12 10h3M3 17h3c2 0 3-1.5 4-3M14 10c1-1.5 2-3 4-3h3M19 4l3 3-3 3M19 14l3 3-3 3"),
    REPEAT("M17 3l3 3-3 3M4 11V9a3 3 0 0 1 3-3h13M7 21l-3-3 3-3M20 13v2a3 3 0 0 1-3 3H4"),
    ONE("M17 3l3 3-3 3M4 11V9a3 3 0 0 1 3-3h13M7 21l-3-3 3-3M20 13v2a3 3 0 0 1-3 3H4M11 10.5l1.5-1v5"),
    HEART("M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11z"),
    HEARTFULL("M12 20s-8-5-8-11a4.5 4.5 0 0 1 8-2.8A4.5 4.5 0 0 1 20 9c0 6-8 11-8 11z", true),
    MOON("M20 14A8 8 0 1 1 10 4a7 7 0 0 0 10 10z"),
    EQ("M6 4v16M12 4v16M18 4v16M3.5 9h5M9.5 15h5M15.5 8h5"),
    PLUS("M12 5v14M5 12h14"), DOWN("M6 9l6 6 6-6"), UP("M6 15l6-6 6 6"), BACK("M15 5l-7 7 7 7"),
    MORE("M5 12h0.01M12 12h0.01M19 12h0.01"), CLOSE("M6 6l12 12M18 6L6 18"), DRAG("M5 9h14M5 15h14"),
    FOLDER("M3 7a2 2 0 0 1 2-2h4l2 2h8a2 2 0 0 1 2 2v8a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2z"),
    GEAR("M4 7h9M17 7h3M15 5a2 2 0 1 0 0 4a2 2 0 1 0 0-4M4 17h3M11 17h9M9 15a2 2 0 1 0 0 4a2 2 0 1 0 0-4"),
    QUEUE("M4 6h16M4 12h16M4 18h9"),
    CHECK("M5 13l4 4L19 7"),
    TRASH("M4 7h16M9 7V5h6v2M6 7l1 13h10l1-13M10 11v5M14 11v5"),
    PENCIL("M4 20h4L19 9l-4-4L4 16zM13.5 6.5l4 4"),
}

private val parsed = HashMap<Ic, Path>()

@Composable
fun Icon(ic: Ic, tint: Color, size: Dp = 24.dp, modifier: Modifier = Modifier) {
    val path = parsed.getOrPut(ic) { PathParser().parsePathString(ic.d).toPath() }
    Canvas(modifier.size(size)) {
        scale(this.size.width / 24f, Offset.Zero) {
            drawPath(path, tint, style = if (ic.solid) Fill else Stroke(2.2f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        }
    }
}

/* ---------- cover art ---------- */

private val art = object : LruCache<String, Bitmap>(12 * 1024) {
    override fun sizeOf(key: String, value: Bitmap) = value.byteCount / 1024
}
private val none = HashSet<String>()

/** The file's own artwork, else one of eight drawn covers. */
@Composable
fun Cover(song: Song?, modifier: Modifier, radius: Dp = 16.dp, px: Int = 160) {
    val ctx = LocalContext.current
    val key = song?.let { "${it.id}:$px" }
    val bmp by produceState(key?.let { art.get(it) }, key) {
        var found = key?.let { art.get(it) }
        value = found
        if (found == null && song != null && key != null && key !in none) {
            found = withContext(Dispatchers.IO) { runCatching { ctx.contentResolver.loadThumbnail(song.uri, Size(px, px), null) }.getOrNull() }
            if (found != null) art.put(key, found) else none.add(key)
            value = found
        }
    }
    Box(modifier.clip(RoundedCornerShape(radius))) {
        val b = bmp
        if (b != null) Image(b.asImageBitmap(), null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop)
        else Drawn(((song?.albumId ?: 2L) + (song?.title?.hashCode() ?: 0)).mod(8L).toInt(), Modifier.fillMaxSize())
    }
}

@Composable
fun Drawn(kind: Int, modifier: Modifier) {
    Canvas(modifier) {
        scale(maxOf(size.width, size.height) / 100f, Offset.Zero) {
            fun bg(v: Long) = drawRect(c(v), Offset.Zero, GSize(100f, 100f))
            fun dot(x: Float, y: Float, r: Float, v: Long) = drawCircle(c(v), r, Offset(x, y))
            fun shape(d: String, v: Long) = drawPath(PathParser().parsePathString(d).toPath(), c(v))
            fun line(d: String, v: Long, w: Float) = drawPath(PathParser().parsePathString(d).toPath(), c(v), style = Stroke(w, cap = StrokeCap.Round))
            when (kind) {
                0 -> { bg(0xFFB38A); dot(68f, 34f, 19f, 0xFFF0B8); shape("M0 66Q26 46 54 66T100 60V100H0Z", 0xE8577A); shape("M0 80Q34 62 66 82T100 78V100H0Z", 0x6B2D6B) }
                1 -> { bg(0x2B2A6E); dot(64f, 32f, 18f, 0xFFE9A8); dot(72f, 27f, 15f, 0x2B2A6E); dot(20f, 20f, 1.6f, 0xFFFFFF); dot(38f, 42f, 1.2f, 0xFFFFFF); shape("M0 74h22v-10h18v16h20V62h18v12h22v26H0Z", 0x12113A) }
                2 -> { bg(0x8FE0D0); shape("M22 42a14 14 0 0 1 14-14a18 18 0 0 1 33 4a12 12 0 0 1 1 24H32a12 12 0 0 1-10-14Z", 0xFFFFFF); line("M34 64l-6 14M52 64l-6 18M70 64l-6 14", 0x1F6F8B, 5f) }
                3 -> { bg(0xFF7A59); dot(50f, 50f, 30f, 0xFFD45C); shape("M40 100L47 46h6l7 54Z", 0x4B1D3F); line("M38 92h24M41 78h18M44 66h12M46 56h8", 0xFFD45C, 3f) }
                4 -> { bg(0xD8F36A); for (a in 0 until 360 step 60) rotate(a.toFloat(), Offset(50f, 50f)) { drawOval(c(0xFF5A5F), Offset(36f, 4f), GSize(28f, 44f)) }; dot(50f, 50f, 13f, 0xFFD23F) }
                5 -> { bg(0x5B3DF5); dot(50f, 64f, 44f, 0xFF6FAE); dot(50f, 64f, 33f, 0xFFC14D); dot(50f, 64f, 22f, 0x3EE6C4); dot(50f, 64f, 11f, 0xFFF4E0); shape("M0 64h100v36H0Z", 0x241A63); line("M14 74h32M54 82h34M24 90h26", 0xFF6FAE, 3f) }
                6 -> { bg(0x7CC6FF); dot(24f, 24f, 11f, 0xFFFFFF); shape("M50 26L70 57H50Z", 0xFF6B6B); shape("M46 34V57H30Z", 0xFFD166); shape("M22 60h56L66 76H34Z", 0xFFFFFF); shape("M0 74q12-8 25 0t25 0t25 0t25 0v26H0Z", 0x2563C9) }
                else -> { bg(0xC9A7FF); shape("M0 100L34 34l18 30 12-18 36 54Z", 0x4C2A85); shape("M34 34L25 52l9-5 9 7Z", 0xFFFFFF); dot(76f, 24f, 10f, 0xFFEF9F) }
            }
        }
    }
}
