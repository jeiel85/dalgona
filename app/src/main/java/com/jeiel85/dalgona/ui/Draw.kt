package com.jeiel85.dalgona.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import com.jeiel85.dalgona.core.*
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

val PAPER = Color(0xFFF6E7C4)
val INK = Color(0xFF3A2410)
val PANEL = Color(0xFFFFF9EC)
val CARAMEL = Color(0xFFD08A23)
val RED = Color(0xFFD63E2C)
private val PLATE = Color(0xFFCFCBC4)
private val PLATE_IN = Color(0xFFE6E2DB)
private val GROOVE = Color(0xFFA85F0C)
private val GROOVE_LIGHT = Color(0xFFFFD27A)
private val CUT = Color(0xFF6B3A08)
private val SUGAR = Color(0xFFFFE9B5)
private val SPLIT = Color(0xFF4E2805)

class Art(val candy: ImageBitmap, val needle: ImageBitmap)

/** A number between 0 and 1 that is always the same for the same two numbers. */
fun chance(a: Int, b: Int): Float { var h = a * 374761393 + b * 668265263; h = (h xor (h ushr 13)) * 1274126177; return ((h xor (h ushr 16)) and 0xFFFF) / 65536f }

/** Where the candy lies in a space, from `top` (under what is written at the top) to `bottom`: its middle and its radius. */
class Lay(val size: Size, val top: Float, val bottom: Float) {
    // (The plate under the candy is wider than the candy by a seventh, and has to fit across too.)
    val r = min(size.width * .4f, (bottom - top) * .36f)
    val c = Offset(size.width / 2, top + (bottom - top) * .47f)
}

/** A shape's line as a path about a middle, so large. */
fun outline(line: FloatArray, c: Offset, r: Float) = Path().apply { moveTo(c.x + line[0] * r, c.y + line[1] * r); for (i in 1 until N) lineTo(c.x + line[2 * i] * r, c.y + line[2 * i + 1] * r); close() }

/**
 * The board: the plate, the candy with its pressed line and what of it is cut, its cracks, how near the next crack is, and the needle
 * (`tip`: where its point is on the screen, or unspecified when it lies by; `did`: what its last press did).
 */
fun DrawScope.board(art: Art, candy: Candy, tip: Offset, did: Int, top: Float, bottom: Float) {
    val lay = Lay(size, top, bottom); val r = lay.r; val c = lay.c
    drawRect(PAPER)
    for (n in 0 until 60) drawCircle(Color(0x0F6B3A08), size.minDimension * (.004f + .01f * chance(n, 3)), Offset(size.width * chance(n, 1), size.height * chance(n, 2)))
    drawCircle(Color(0x26000000), r * 1.17f, c + Offset(0f, r * .05f)); drawCircle(PLATE, r * 1.15f, c); drawCircle(PLATE_IN, r * 1.07f, c)
    val line = candy.line; val shape = outline(line, c, r)
    // (The picture's disc is a little smaller than the picture.)
    val side = 2 * r / .9875f
    fun whole(alpha: Float) = drawImage(art.candy, IntOffset.Zero, IntSize(art.candy.width, art.candy.height), IntOffset((c.x - side / 2).toInt(), (c.y - side / 2).toInt()), IntSize(side.toInt(), side.toInt()), alpha = alpha)
    fun at(i: Int) = Offset(c.x + line[2 * i] * r, c.y + line[2 * i + 1] * r)
    if (candy.out) {
        // Out: what was around the shape is pale, and the shape lies whole on it.
        whole(.22f); translate(r * .02f, r * .03f) { drawPath(shape, Color(0x33000000)) }; clipPath(shape) { whole(1f) }
        drawPath(shape, CUT, style = Stroke(r * .02f, join = StrokeJoin.Round))
    } else {
        whole(1f)
        // The line pressed into it is a shallow groove, lit from one side; where the needle has been, a deeper cut with sugar dust at its edges.
        translate(r * .012f, r * .014f) { drawPath(shape, GROOVE_LIGHT.copy(alpha = .8f), style = Stroke(r * .028f, join = StrokeJoin.Round)) }
        drawPath(shape, GROOVE, style = Stroke(r * .028f, join = StrokeJoin.Round))
        val cut = Path(); for (i in 0 until N) if (candy.done[i] && candy.done[(i + 1) % N]) { val a = at(i); val b = at((i + 1) % N); cut.moveTo(a.x, a.y); cut.lineTo(b.x, b.y) }
        drawPath(cut, SUGAR, style = Stroke(r * .078f, cap = StrokeCap.Round)); drawPath(cut, CUT, style = Stroke(r * .044f, cap = StrokeCap.Round))
    }
    // A crack runs from where the needle was to the candy's edge, and a little the other way.
    for ((n, m) in candy.marks.withIndex()) {
        val a = m.turn * PI.toFloat() / 180f; val dx = cos(a); val dy = sin(a); val b = m.x * dx + m.y * dy; val far = -b + sqrt(max(0f, b * b - (m.x * m.x + m.y * m.y - 1f)))
        fun spot(along: Float, aside: Float) = Offset(c.x + (m.x + dx * along - dy * aside) * r, c.y + (m.y + dy * along + dx * aside) * r)
        val p = Path().apply { spot(0f, 0f).let { moveTo(it.x, it.y) }; for (k in 1..6) spot(far * k / 6f, if (k == 6) 0f else (chance(n * 13 + k, 5) - .5f) * .1f).let { lineTo(it.x, it.y) } }
        drawPath(p, SPLIT, style = Stroke(r * .022f, cap = StrokeCap.Round, join = StrokeJoin.Round))
        val q = Path().apply { spot(0f, 0f).let { moveTo(it.x, it.y) }; spot(-.14f, .04f).let { lineTo(it.x, it.y) }; spot(-.27f, -.03f).let { lineTo(it.x, it.y) } }
        drawPath(q, SPLIT, style = Stroke(r * .015f, cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
    if (candy.broken) drawCircle(Color(0x30000000), r * .99f, c)
    // How near the next crack is: a red band over the plate that fills as the needle strays or skids.
    if (candy.strain > 0f && !candy.over) { val w = r * 1.2f; val y = c.y - r * 1.3f; drawLine(Color(0x22000000), Offset(c.x - w / 2, y), Offset(c.x + w / 2, y), r * .045f, StrokeCap.Round); drawLine(RED, Offset(c.x - w / 2, y), Offset(c.x - w / 2 + w * (candy.strain / LIMIT).coerceAtMost(1f), y), r * .045f, StrokeCap.Round) }
    // The needle: its picture's point is at the picture's upper left corner.
    val high = r * 1.05f; val wide = high * art.needle.width / art.needle.height; val point = if (tip.isSpecified) tip else Offset(c.x + r * .25f, c.y + r * 1.22f)
    if (tip.isSpecified && did and STRAINED != 0) drawCircle(RED.copy(alpha = .6f), r * .075f, point, style = Stroke(r * .022f))
    // (It is thin and pale: a shadow under it keeps it from being lost on the candy.)
    drawImage(art.needle, IntOffset.Zero, IntSize(art.needle.width, art.needle.height), IntOffset((point.x + r * .018f).toInt(), (point.y + r * .03f).toInt()), IntSize(wide.toInt(), high.toInt()), colorFilter = ColorFilter.tint(Color(0x59000000)))
    drawImage(art.needle, IntOffset.Zero, IntSize(art.needle.width, art.needle.height), IntOffset(point.x.toInt(), point.y.toInt()), IntSize(wide.toInt(), high.toInt()))
}
