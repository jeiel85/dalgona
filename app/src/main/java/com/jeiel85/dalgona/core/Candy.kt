package com.jeiel85.dalgona.core

import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

/** Lengths are in parts of the candy's radius: the candy is a disc of radius 1 about (0, 0), and y grows downward. */
/** A shape's line is so many points, evenly apart. */
const val N = 180
/** The needle scratches the line when its point is within this of it; farther from the line than `FAR` it scratches the candy where it should not. Between the two nothing happens. */
const val NEAR = .06f
const val FAR = .12f
/** What of the line is scratched about the needle's point. */
const val REACH = .08f
/** The needle has to be drawn this far from where it was put down before it scratches: dabbing at the line cuts nothing. */
const val START = .04f
/** Lengths a second: faster than this the needle skids, on the line or off it. */
const val FAST = 1.5f
/** So much straying or skidding (as way gone) is one crack; the third crack breaks the candy. */
const val LIMIT = .5f
const val CRACKS = 3

/** What a press did. */
const val SCRATCHED = 1
const val STRAINED = 2
const val CRACKED = 4
const val BROKEN = 8
const val OUT = 16

/** A shape pressed into the candy: its name and its closed line (x0, y0, x1, y1, ...; `N` points). */
class Shape(val name: String, val line: FloatArray)

private fun arc(cx: Float, cy: Float, r: Float, from: Float, to: Float, steps: Int) = (0..steps).map { val a = (from + (to - from) * it / steps) * PI.toFloat() / 180f; Pair(cx + r * cos(a), cy + r * sin(a)) }

/** A closed line through some points, as `N` points evenly apart along it. */
fun even(raw: List<Pair<Float, Float>>): FloatArray {
    val p = raw.filterIndexed { i, q -> i == 0 || q != raw[i - 1] }.let { if (it.first() == it.last()) it.dropLast(1) else it }
    val along = FloatArray(p.size + 1); for (i in p.indices) { val a = p[i]; val b = p[(i + 1) % p.size]; along[i + 1] = along[i] + sqrt((b.first - a.first) * (b.first - a.first) + (b.second - a.second) * (b.second - a.second)) }
    val out = FloatArray(N * 2); var k = 0
    for (n in 0 until N) {
        val at = along[p.size] * n / N; while (k < p.size - 1 && along[k + 1] <= at) k++
        val a = p[k]; val b = p[(k + 1) % p.size]; val part = if (along[k + 1] > along[k]) (at - along[k]) / (along[k + 1] - along[k]) else 0f
        out[2 * n] = a.first + (b.first - a.first) * part; out[2 * n + 1] = a.second + (b.second - a.second) * part
    }
    return out
}

/** The shapes, from the easiest. */
val SHAPES: List<Shape> by lazy {
    val heart = (0 until 72).map { val t = 2 * PI.toFloat() * it / 72; Pair(16 * sin(t) * sin(t) * sin(t), -(13 * cos(t) - 5 * cos(2 * t) - 2 * cos(3 * t) - cos(4 * t))) }.let { h ->
        val top = h.minOf { it.second }; val low = h.maxOf { it.second }; h.map { Pair(it.first / 16f * .56f, (it.second - (top + low) / 2) / 16f * .56f) }
    }
    val umbrella = buildList {
        // The cloth: over the top from left to right, then back along its three shallow arches; the handle hangs from the middle one and ends in a hook to the left.
        addAll(arc(0f, .05f, .58f, 180f, 360f, 40))
        fun arch(from: Float, to: Float) = (1..10).map { val s = it / 10f; Pair(from + (to - from) * s, .05f - .07f * sin(PI.toFloat() * s)) }
        addAll(arch(.58f, .1933f)); addAll(arch(.1933f, .07f).dropLast(1)); add(Pair(.07f, .0f))
        // (The handle and its hook are wide enough that a stroke down their middle is near neither side.)
        add(Pair(.07f, .4f)); addAll(arc(-.105f, .4f, .175f, 0f, 180f, 18)); add(Pair(-.28f, .34f)); add(Pair(-.14f, .34f)); addAll(arc(-.105f, .4f, .035f, 180f, 0f, 8))
        add(Pair(-.07f, 0f)); addAll(arch(-.07f, -.1933f)); addAll(arch(-.1933f, -.58f))
    }
    listOf(
        Shape("동그라미", even(arc(0f, 0f, .52f, 0f, 360f, 72))),
        Shape("세모", even(listOf(Pair(0f, -.6f), Pair(.52f, .3f), Pair(-.52f, .3f)))),
        Shape("별", even((0 until 10).map { val a = (-90f + 36f * it) * PI.toFloat() / 180f; val r = if (it % 2 == 0) .62f else .27f; Pair(r * cos(a), r * sin(a)) })),
        Shape("하트", even(heart)),
        // The moon: the left of a circle, and the left of a smaller one set to its right.
        Shape("달", even(arc(0f, 0f, .56f, 54.4f, 305.6f, 50) + arc(.26f, 0f, .46f, 278.3f, 81.7f, 40))),
        Shape("우산", even(umbrella)),
    )
}

/** A crack: where it began, and which way it runs (degrees). */
class Crack(val x: Float, val y: Float, val turn: Float)

/** A candy with a shape pressed into it, scratched out with a needle. */
class Candy(val shape: Int) {
    val line = SHAPES[shape].line
    /** Which points of the line are scratched, and how many. */
    val done = BooleanArray(N)
    var count = 0; private set
    val marks = ArrayList<Crack>()
    val cracks get() = marks.size
    /** Straying and skidding gone so far toward the next crack. */
    var strain = 0f; private set
    /** How far the needle has been drawn since it was last put down. */
    private var travel = 0f
    /** How long the needle has been at work, in seconds: the time between its presses, added up. */
    var time = 0f; private set
    val broken get() = cracks >= CRACKS
    val out get() = count == N
    val over get() = broken || out

    /** How far a point is from the line. */
    fun far(x: Float, y: Float): Float {
        var least = Float.MAX_VALUE
        for (i in 0 until N) {
            val ax = line[2 * i]; val ay = line[2 * i + 1]; val j = (i + 1) % N; val bx = line[2 * j] - ax; val by = line[2 * j + 1] - ay
            val t = (((x - ax) * bx + (y - ay) * by) / max(bx * bx + by * by, 1e-9f)).coerceIn(0f, 1f); val dx = x - ax - bx * t; val dy = y - ay - by * t
            least = min(least, dx * dx + dy * dy)
        }
        return sqrt(least)
    }

    /**
     * The needle's point pressed at a place, having come `moved` from where it was `seconds` ago; `first` when it is just put down (then both are 0: a jump is no way gone).
     * Says what it did, added up. Off the candy, or once the candy is out or broken, nothing.
     */
    fun press(x: Float, y: Float, moved: Float, seconds: Float, first: Boolean = false): Int {
        if (over) return 0
        time += seconds; if (first) travel = 0f else travel += moved
        if (x * x + y * y > 1f) return 0
        val d = far(x, y); val fast = seconds > 0f && moved / seconds > FAST
        var did = 0
        if (d <= NEAR && !fast) {
            if (travel < START) return 0
            for (i in 0 until N) if (!done[i]) { val dx = line[2 * i] - x; val dy = line[2 * i + 1] - y; if (dx * dx + dy * dy <= REACH * REACH) { done[i] = true; count++; did = did or SCRATCHED } }
            // Careful work eases what straying strained.
            strain = max(0f, strain - moved * .5f)
            if (out) did = did or OUT
        } else if (d > FAR || fast) {
            if (moved > 0f) { strain += moved; did = did or STRAINED }
            if (strain >= LIMIT) {
                strain = 0f; marks += Crack(x, y, Math.toDegrees(atan2(y, x).toDouble()).toFloat() + (marks.size - 1) * 37f); did = did or CRACKED
                if (broken) did = did or BROKEN
            }
        }
        return did
    }
}

/** What is remembered: for each shape, the fewest cracks it was got out with and the shortest time at that (tenths of a second), or nothing yet. */
class Best(saved: String = "") {
    val cracks = IntArray(SHAPES.size) { -1 }
    val tenths = IntArray(SHAPES.size)

    init {
        val p = saved.split(";")
        if (p.size == SHAPES.size + 1 && p[0] == "1") {
            val read = p.drop(1).map { e -> if (e == "-") Pair(-1, 0) else e.split(",").map { it.toIntOrNull() }.let { if (it.size == 2 && it[0] != null && it[1] != null && it[0]!! in 0 until CRACKS && it[1]!! in 1..35999) Pair(it[0]!!, it[1]!!) else null } }
            if (read.all { it != null }) for (i in read.indices) { cracks[i] = read[i]!!.first; tenths[i] = read[i]!!.second }
        }
    }

    /** Writes down a shape got out. Says whether that was better than what was there (a first time is better than nothing, but beats nothing). */
    fun note(shape: Int, with: Int, time: Int): Boolean {
        val t = time.coerceIn(1, 35999); val was = cracks[shape]
        if (was >= 0 && (with > was || (with == was && t >= tenths[shape]))) return false
        cracks[shape] = with; tenths[shape] = t; return was >= 0
    }

    val log get() = "1;" + cracks.indices.joinToString(";") { if (cracks[it] < 0) "-" else "${cracks[it]},${tenths[it]}" }
}
