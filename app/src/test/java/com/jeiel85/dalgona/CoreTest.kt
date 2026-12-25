package com.jeiel85.dalgona

import com.jeiel85.dalgona.core.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs
import kotlin.math.sqrt

class CoreTest {
    private fun apart(l: FloatArray, i: Int, j: Int) = sqrt((l[2 * i] - l[2 * j]) * (l[2 * i] - l[2 * j]) + (l[2 * i + 1] - l[2 * j + 1]) * (l[2 * i + 1] - l[2 * j + 1]))
    /** The needle drawn along a shape's line from a point on, so fast (as a part of the fastest it may go). Gives all that happened, added up. */
    private fun Candy.trace(speed: Float = .5f, from: Int = 0, points: Int = N + 1): Int {
        var did = 0
        for (k in 0 until points) { val i = (from + k) % N; val moved = if (k == 0) 0f else apart(line, i, (i + N - 1) % N); did = did or press(line[2 * i], line[2 * i + 1], moved, if (k == 0) 0f else moved / (FAST * speed), k == 0) }
        return did
    }

    @Test fun `there are six shapes, each a closed line of points evenly apart, well inside the candy`() {
        assertEquals(listOf("동그라미", "세모", "별", "하트", "달", "우산"), SHAPES.map { it.name })
        for (s in SHAPES) {
            assertEquals(N * 2, s.line.size); val steps = (0 until N).map { apart(s.line, it, (it + 1) % N) }
            // Evenly apart along the line: straight across a sharp point (the moon's horns, a corner of the umbrella's hook) two neighbours are nearer than along it,
            // so a few steps may be shorter, but none is longer, and all but a few are as long as the rest.
            val usual = steps.sorted()[N / 2]
            assertTrue("${s.name}: steps ${steps.min()}..${steps.max()}, usually $usual", steps.max() < REACH * .6f && steps.max() < usual * 1.05f && steps.count { it > usual * .75f } >= N - 16)
            assertTrue(s.name, (0 until N).all { sqrt(s.line[2 * it] * s.line[2 * it] + s.line[2 * it + 1] * s.line[2 * it + 1]) in .03f..(.7f) })
        }
        // The lines are what they are called: the circle is round, the triangle has its point up, the umbrella's handle hangs below its cloth.
        val round = SHAPES[0].line; assertTrue((0 until N).all { abs(sqrt(round[2 * it] * round[2 * it] + round[2 * it + 1] * round[2 * it + 1]) - .52f) < .003f })
        assertEquals(-.6f, SHAPES[1].line[1], .001f); assertEquals(.57f, (0 until N).maxOf { SHAPES[5].line[2 * it + 1] }, .01f); assertEquals(-.53f, (0 until N).minOf { SHAPES[5].line[2 * it + 1] }, .01f)
    }

    @Test fun `how far a point is from the line`() {
        val c = Candy(0); assertEquals(.52f, c.far(0f, 0f), .002f); assertEquals(0f, c.far(.52f, 0f), .002f); assertEquals(.2f, c.far(0f, -.72f), .002f); assertEquals(.1f, c.far(.42f, 0f), .002f)
        val t = Candy(1); assertEquals(.3f, t.far(0f, 0f), .002f); assertEquals(.1f, t.far(0f, .4f), .002f); assertEquals(.1f, t.far(0f, -.7f), .002f)
    }

    @Test fun `every shape drawn along slowly comes out whole`() {
        for (s in SHAPES.indices) {
            val c = Candy(s); val did = c.trace()
            assertEquals(SHAPES[s].name, N, c.count); assertTrue(c.out && c.over && !c.broken); assertEquals(0, c.cracks); assertEquals(0f, c.strain, 0f); assertEquals(SCRATCHED or OUT, did); assertTrue("the time the needle was at work: ${c.time}", c.time > 2f && c.time < 20f)
            // Out, the needle does nothing more.
            val time = c.time; assertEquals(0, c.press(0f, 0f, .9f, .1f)); assertEquals(0, c.cracks); assertEquals(time, c.time, 0f)
        }
        // In pieces, with the needle lifted between them, and from anywhere on the line.
        val c = Candy(2); assertEquals(SCRATCHED, c.trace(from = 100, points = 60)); assertTrue(c.count in 60..70); assertFalse(c.out); assertEquals(SCRATCHED, c.trace(from = 20, points = 90)); assertEquals(SCRATCHED or OUT, c.trace(from = 150, points = 60)); assertTrue(c.out)
    }

    @Test fun `the needle scratches only near the line and only what is about its point, and a little way off nothing happens`() {
        val c = Candy(0)
        // Put down, it scratches nothing yet; drawn a little way, it does. (Dabbing at the line all the way round cuts nothing.)
        assertEquals(0, c.press(.52f + NEAR - .005f, 0f, 0f, 0f, true)); assertEquals(0, c.press(.52f + NEAR - .005f, 0f, START - .01f, 1f)); assertEquals(0, c.count)
        assertEquals(SCRATCHED, c.press(.52f + NEAR - .005f, 0f, .02f, 1f)); val first = c.count; assertTrue(first in 3..9); assertTrue(c.done[0] && c.done[1] && c.done[N - 1] && !c.done[N / 4] && !c.done[8])
        assertEquals("the same place again scratches nothing new", 0, c.press(.52f + NEAR - .005f, 0f, .02f, 1f)); assertEquals(first, c.count)
        val dabbed = Candy(1); for (i in 0 until N) dabbed.press(dabbed.line[2 * i], dabbed.line[2 * i + 1], 0f, 0f, true); assertEquals(0, dabbed.count); assertEquals(0f, dabbed.time, 0f)
        // Between near and far: nothing, however far the needle goes there.
        for (off in listOf(NEAR + .005f, FAR - .005f, -(NEAR + .005f), -(FAR - .005f))) assertEquals(0, c.press(0f, .52f + off, .4f, 1f)); assertEquals(first, c.count); assertEquals(0f, c.strain, 0f); assertEquals(0, c.cracks)
    }

    @Test fun `straying from the line cracks the candy after so much way, but a jump or a needle held still costs nothing`() {
        val c = Candy(0)
        // Put down far from the line, and held there: nothing.
        assertEquals(0, c.press(0f, 0f, 0f, 0f, true)); assertEquals(0, c.press(0f, 0f, 0f, .5f)); assertEquals(0f, c.strain, 0f)
        // Drawn about off the line, slowly: strained, and at the limit a crack where the needle is.
        assertEquals(STRAINED, c.press(.1f, 0f, .1f, 1f)); assertEquals(STRAINED, c.press(.3f, 0f, .2f, 1f)); assertEquals(.3f, c.strain, .0001f); assertEquals(0, c.cracks)
        // Lifted and put down far across the candy (a jump that would crack it if it were way gone), and back: nothing.
        assertEquals(0, c.press(-.3f, .1f, 0f, 0f, true)); assertEquals(0, c.press(.3f, 0f, 0f, 0f, true)); assertEquals(.3f, c.strain, .0001f); assertEquals(0, c.cracks)
        assertEquals(STRAINED or CRACKED, c.press(.3f, .2f, .2f, 1f)); assertEquals(1, c.cracks); assertEquals(0f, c.strain, 0f); assertEquals(.3f, c.marks[0].x, 0f); assertEquals(.2f, c.marks[0].y, 0f)
        // Outside the line it is the same as inside it.
        assertEquals(STRAINED, c.press(0f, -.8f, .49f, 2f)); assertEquals(STRAINED or CRACKED, c.press(.1f, -.8f, .1f, 1f)); assertEquals(2, c.cracks)
        // Off the candy altogether the needle touches nothing.
        assertEquals(0, c.press(1.2f, 0f, .9f, 1f)); assertEquals(0, c.press(.8f, .8f, .9f, 1f)); assertEquals(2, c.cracks); assertEquals(0f, c.strain, 0f)
    }

    @Test fun `on the line but too fast the needle skids, nothing is scratched, and it cracks the candy like straying`() {
        val c = Candy(1); val did = c.trace(speed = 1.3f, points = 12)
        assertEquals("nothing is scratched", 0, c.count); assertFalse(c.done.any { it }); assertTrue(did and STRAINED != 0); assertEquals(0, did and SCRATCHED); assertTrue(c.strain > 0f)
        val all = c.trace(speed = 1.3f, from = 12, points = 60); assertTrue(all and CRACKED != 0); assertTrue(c.cracks >= 1)
        // Just under the fastest it may go, it scratches.
        val slow = Candy(1); slow.trace(speed = .95f, points = 40); assertTrue(slow.count >= 40); assertEquals(0f, slow.strain, 0f)
    }

    @Test fun `a stroke down the middle of the umbrella's handle or round the middle of its hook scratches neither side`() {
        val c = Candy(5); c.press(0f, .02f, 0f, 0f, true); var did = 0
        for (k in 1..19) did = did or c.press(0f, .02f + k * .02f, .02f, .1f)
        assertEquals(0, did); assertEquals(0, c.count); assertTrue((1..19).all { c.far(0f, .02f + it * .02f) > NEAR }); assertTrue("the hook's middle", c.far(-.105f, .505f) > NEAR && c.far(-.21f, .4f) > NEAR)
        // Along one side of the handle only that side is cut: the other is farther off than the needle reaches.
        val one = Candy(5); one.press(.07f, .05f, 0f, 0f, true); for (k in 1..15) one.press(.07f, .05f + k * .02f, .02f, .1f)
        assertTrue(one.count in 12..26); assertTrue((0 until N).none { one.done[it] && one.line[2 * it] < 0f })
    }

    @Test fun `careful work eases what straying strained`() {
        val c = Candy(0); c.press(0f, 0f, 0f, 0f, true); c.press(.3f, 0f, .3f, 1f); assertEquals(.3f, c.strain, .0001f)
        c.trace(points = 30); assertTrue("eased to ${c.strain}", c.strain < .1f && c.strain >= 0f); c.trace(from = 30, points = 30); assertEquals(0f, c.strain, 0f); assertEquals(0, c.cracks)
    }

    @Test fun `the third crack breaks the candy, and then the needle does nothing`() {
        val c = Candy(3); c.press(0f, 0f, 0f, 0f, true); var did = 0
        for (n in 1..2) { did = c.press(.1f * (n % 2), 0f, LIMIT, 1f); assertEquals(STRAINED or CRACKED, did); assertFalse(c.broken) }
        did = c.press(0f, .1f, LIMIT, 1f); assertEquals(STRAINED or CRACKED or BROKEN, did); assertTrue(c.broken && c.over && !c.out); assertEquals(CRACKS, c.marks.size)
        assertEquals(0, c.trace()); assertEquals(0, c.count); assertEquals(CRACKS, c.cracks)
    }

    @Test fun `a shape scratched but for a little is not out`() {
        val c = Candy(4); c.trace(points = N - 12); assertFalse(c.out); assertTrue(c.count < N && c.count >= N - 14); assertEquals(SCRATCHED or OUT, c.trace(from = N - 14, points = 16)); assertTrue(c.out)
    }

    @Test fun `for each shape the fewest cracks and then the shortest time are kept, and a wrong save is not read`() {
        val best = Best(); assertEquals("1;-;-;-;-;-;-", best.log)
        assertFalse("a first time beats nothing", best.note(2, 1, 345)); assertEquals("1;-;-;1,345;-;-;-", best.log)
        assertFalse("more cracks", best.note(2, 2, 100)); assertFalse("as many, no faster", best.note(2, 1, 345)); assertTrue("as many, faster", best.note(2, 1, 300)); assertTrue("fewer, slower", best.note(2, 0, 900)); assertEquals("1;-;-;0,900;-;-;-", best.log)
        assertFalse(best.note(5, 0, 0)); assertEquals("a time is at least a tenth", "1;-;-;0,900;-;-;0,1", best.log); assertEquals(best.log, Best(best.log).log)
        for (wrong in listOf("", "2;-;-;-;-;-;-", "1;-;-;-;-;-", "1;-;-;-;-;-;-;-", "1;3,100;-;-;-;-;-", "1;-1,100;-;-;-;-;-", "1;0,0;-;-;-;-;-", "1;0,36000;-;-;-;-;-", "1;0;-;-;-;-;-", "1;x,1;-;-;-;-;-", "1;0,1,2;-;-;-;-;-")) assertEquals(wrong, "1;-;-;-;-;-;-", Best(wrong).log)
    }
}
