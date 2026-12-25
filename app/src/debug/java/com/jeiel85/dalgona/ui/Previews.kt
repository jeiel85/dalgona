package com.jeiel85.dalgona.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.tooling.preview.Preview
import com.jeiel85.dalgona.core.*

/** The screens as pictures, for looking at them without a device: `android preview render` draws each of these. Nothing sounds in any of them. */
@Composable
private fun Screen(at: () -> Candy, best: (Candy) -> String = { "" }, open: String = "", needle: Offset = Offset.Unspecified, record: Boolean = false) {
    val sound = remember { object : Sounds { override fun scratch() {}; override fun skid() {}; override fun crack() {}; override fun broke() {}; override fun out() {} } }
    MaterialTheme(lightColorScheme(primary = CARAMEL, onPrimary = Color.White, surface = PANEL, onSurface = INK)) {
        val candy = remember { at() }
        Board(remember { Best(best(candy)) }, sound, true, {}, {}, open = open, at = candy, needle = needle, record = record)
    }
}

/** A candy with so many points of its line drawn along from one on, and then so many cracks got by straying about its middle. */
private fun worked(shape: Int, from: Int, points: Int, strays: Int = 0): Candy {
    val c = Candy(shape)
    for (k in 0 until points) { val i = (from + k) % N; c.press(c.line[2 * i], c.line[2 * i + 1], if (k == 0) 0f else .02f, if (k == 0) 0f else .06f, k == 0) }
    repeat(strays) { n -> c.press(.03f * n, .02f * n, 0f, 0f, true); c.press(.03f * n + .02f, .02f * n + .03f, LIMIT, 1f) }
    return c
}
private fun on(shape: Int, i: Int) = Offset(SHAPES[shape].line[2 * (i % N)], SHAPES[shape].line[2 * (i % N) + 1])

@Preview(widthDp = 411, heightDp = 914) @Composable fun First() = Screen({ Candy(0) })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Going() = Screen({ worked(2, 150, 95, strays = 1) }, best = { "1;0,231;1,402;-;-;-;-" }, needle = on(2, 244))
@Preview(widthDp = 411, heightDp = 914) @Composable fun Out() = Screen({ worked(3, 0, N + 1) }, best = { "1;0,231;1,402;0,655;0,${(it.time * 10).toInt()};-;-" }, record = true)
@Preview(widthDp = 411, heightDp = 914) @Composable fun Broken() = Screen({ worked(4, 10, 70, strays = 3) }, best = { "1;0,231;1,402;0,655;0,518;-;-" })
@Preview(widthDp = 411, heightDp = 914) @Composable fun Pick() = Screen({ Candy(1) }, best = { "1;0,231;1,402;0,655;-;-;-" }, open = "pick")
@Preview(widthDp = 411, heightDp = 914) @Composable fun Rules() = Screen({ Candy(0) }, open = "rules")
@Preview(widthDp = 914, heightDp = 411) @Composable fun Wide() = Screen({ worked(2, 150, 95, strays = 1) }, best = { "1;0,231;1,402;-;-;-;-" }, needle = on(2, 244))
@Preview(widthDp = 320, heightDp = 480) @Composable fun Small() = Screen({ worked(5, 0, 120) }, best = { "1;0,231;-;-;-;-;-" }, needle = on(5, 119))
