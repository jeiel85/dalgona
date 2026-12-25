package com.jeiel85.dalgona.ui

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Bundle
import android.util.Log
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.HelpOutline
import androidx.compose.material.icons.automirrored.outlined.VolumeOff
import androidx.compose.material.icons.automirrored.outlined.VolumeUp
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.isSpecified
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.edit
import com.jeiel85.dalgona.R
import com.jeiel85.dalgona.core.*

class MainActivity : ComponentActivity() {
    private lateinit var sound: Sound
    private lateinit var best: Best
    private val kept by lazy { getSharedPreferences("play", Context.MODE_PRIVATE) }
    /**
     * In a build that can be debugged, what happens on the board is also written to the log (tag "dalgona"), for tools/play.py: the candy is a picture,
     * and the script has to know where it lies and what the needle did to it.
     */
    private val tell: ((String) -> Unit)? by lazy { if (applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0) { words: String -> Log.d("dalgona", words); Unit } else null }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        sound = Sound(this)
        best = Best(kept.getString("best", "").orEmpty())
        enableEdgeToEdge(SystemBarStyle.light(0, 0), SystemBarStyle.light(0, 0))
        // (A debug build can be started on a shape of its choosing, for tools/play.py: --ei shape N.)
        val shape = if (tell != null) intent.getIntExtra("shape", -1) else -1
        setContent {
            var on by remember { mutableStateOf(kept.getBoolean("sound", true)) }
            sound.on = on
            MaterialTheme(lightColorScheme(primary = CARAMEL, onPrimary = Color.White, surface = PANEL, onSurface = INK)) {
                Board(best, sound, on, setSound = { on = !on; kept.edit { putBoolean("sound", on) } }, save = { kept.edit { putString("best", best.log) } }, shape = shape, tell = tell)
            }
        }
    }
    override fun onDestroy() { sound.release(); super.onDestroy() }
}

private const val RULES = "달고나에 눌린 모양을 바늘로 긁어 뽑아내는 놀이예요. 화면을 누르면 손가락보다 조금 왼쪽 위에 바늘 끝이 닿아요. 눌린 선을 따라 천천히 그으면 선이 깊게 패여요. 콕콕 찍기만 해서는 패이지 않아요.\n\n" +
    "선에서 벗어난 곳을 긁거나 너무 빨리 그으면 위의 빨간 띠가 차오르고, 다 차면 달고나에 금이 가요. 금이 세 번 가면 깨져요. 선을 따라 차분히 그으면 빨간 띠가 줄어요.\n\n" +
    "손을 떼었다가 다른 곳부터 이어 그어도 돼요. 선을 모두 긁으면 모양이 뽑혀요.\n\n" +
    "모양마다 가장 적게 금 간 횟수와, 그때 바늘을 댄 가장 짧은 시간을 적어 둬요."
private fun tenths(t: Int) = "${t / 10}.${t % 10}초"
private fun mark(best: Best, shape: Int) = if (best.cracks[shape] < 0) "아직" else "금 ${best.cracks[shape]}번 · ${tenths(best.tenths[shape])}"

/**
 * The whole board: the shape, the cracks, how much is cut and the time on top, and the candy, on which a finger works the needle (its point a little up and to the left of the finger).
 * `shape` (if one of the shapes) is the shape to begin with; else the first not yet got out. `open`, `at`, `needle` and `record` are for drawing it as a picture: a panel that is open
 * ("rules", "pick" or none), a candy worked on, where the needle's point is (in the candy's measure), and whether what is shown beat the best.
 * `tell`, if given, is told what happens as it happens (see MainActivity.tell): "disc 540 1244 475 -89 -110" (the candy's middle and radius on the screen, and where the needle's point is from the finger),
 * "shape 2" (a candy of a shape laid), "done 30" (so many hundredths of the line cut, told at every ten), "crack 1", "broken 40" (hundredths cut), "out 0 123" (cracks, tenths of a second).
 */
@Composable
fun Board(best: Best, sound: Sounds, soundOn: Boolean, setSound: () -> Unit, save: () -> Unit, shape: Int = -1, open: String = "", at: Candy? = null,
          needle: Offset = Offset.Unspecified, record: Boolean = false, tell: ((String) -> Unit)? = null) {
    var candy by remember { mutableStateOf(at ?: Candy(if (shape in SHAPES.indices) shape else (SHAPES.indices.firstOrNull { best.cracks[it] < 0 } ?: 0))) }
    // Nothing moves by itself: the picture is drawn again when the needle does something (`drawn`), the words when one of them changes (`beat`).
    var beat by remember { mutableIntStateOf(0) }
    var drawn by remember { mutableIntStateOf(0) }
    /** The needle's point on the screen (NaN: it lies by). What its last press did; what the words last said. */
    val point = remember { floatArrayOf(Float.NaN, Float.NaN) }
    val last = remember { intArrayOf(0, -1) }
    var fresh by remember { mutableStateOf(record) }
    var sheet by rememberSaveable { mutableStateOf(open) }
    val art = Art(ImageBitmap.imageResource(R.drawable.candy), ImageBitmap.imageResource(R.drawable.needle))
    val density = LocalDensity.current

    val c = beat.let { candy }
    // (What is said of the candy is taken out here, as numbers: a description that only held the candy itself would be taken for unchanged, and what is read out would stay as it was.)
    val name = SHAPES[c.shape].name; val part = c.count * 100 / N; val seconds = c.time.toInt(); val cracks = c.cracks
    LaunchedEffect(candy) { tell?.invoke("shape ${candy.shape}") }

    /** The needle's point pressed at a place on the screen. */
    val touch by rememberUpdatedState { lay: Lay, p: Offset, moved: Float, time: Float, first: Boolean ->
        if (sheet == "") {
            val q = candy; val before = q.count * 10 / N; point[0] = p.x; point[1] = p.y
            val did = q.press((p.x - lay.c.x) / lay.r, (p.y - lay.c.y) / lay.r, moved, time, first); last[0] = did; drawn++
            if (did and SCRATCHED != 0) { sound.scratch(); if (q.count * 10 / N != before && !q.out) tell?.invoke("done ${q.count * 10 / N * 10}") }
            if (did and CRACKED != 0) { if (did and BROKEN != 0) sound.broke() else sound.crack(); tell?.invoke("crack ${q.cracks}") } else if (did and STRAINED != 0) sound.skid()
            if (did and BROKEN != 0) tell?.invoke("broken ${q.count * 100 / N}")
            if (did and OUT != 0) { val t = (q.time * 10).toInt().coerceAtLeast(1); fresh = best.note(q.shape, q.cracks, t); save(); sound.out(); tell?.invoke("out ${q.cracks} $t") }
            val words = (q.count * 100 / N) * 1_000_000 + q.time.toInt().coerceAtMost(99_999) * 10 + q.cracks; if (words != last[1]) { last[1] = words; beat++ }
        }
    }
    val lift by rememberUpdatedState { point[0] = Float.NaN; last[0] = 0; drawn++ }
    fun again(k: Int) { candy = Candy(k); point[0] = Float.NaN; last[0] = 0; last[1] = -1; fresh = false; sheet = ""; drawn++; beat++ }

    BackHandler(sheet != "") { sheet = "" }

    Box(Modifier.fillMaxSize()) {
        val top = with(density) { WindowInsets.safeDrawing.getTop(this) + 60.dp.toPx() }; val foot = with(density) { WindowInsets.safeDrawing.getBottom(this).toFloat() }
        val edges by rememberUpdatedState(floatArrayOf(top, foot))
        val off = with(density) { Offset(-34.dp.toPx(), -42.dp.toPx()) }
        Canvas(
            Modifier.fillMaxSize()
                .then(if (tell == null) Modifier else Modifier.onGloballyPositioned { n -> n.boundsInWindow().let { b -> Lay(b.size, top, b.height - foot).let { tell("disc ${(b.left + it.c.x).toInt()} ${(b.top + it.c.y).toInt()} ${it.r.toInt()} ${off.x.toInt()} ${off.y.toInt()}") } } })
                .semantics { contentDescription = "달고나 $name. ${part}퍼센트 긁음, 금 ${cracks}번" }
                .pointerInput(Unit) {
                    val aside = Offset(-34.dp.toPx(), -42.dp.toPx())
                    awaitEachGesture {
                        val down = awaitFirstDown(); val lay = Lay(Size(size.width.toFloat(), size.height.toFloat()), edges[0], size.height - edges[1])
                        var was = down.position + aside; var time = down.uptimeMillis; touch(lay, was, 0f, 0f, true)
                        while (true) {
                            val e = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                            if (!e.pressed) break
                            val to = e.position + aside; touch(lay, to, (to - was).getDistance() / lay.r, (e.uptimeMillis - time) / 1000f, false); was = to; time = e.uptimeMillis; e.consume()
                        }
                        lift()
                    }
                },
        ) {
            val lay = Lay(size, top, size.height - foot)
            val tip = if (drawn >= 0 && !point[0].isNaN()) Offset(point[0], point[1]) else if (needle.isSpecified) lay.c + needle * lay.r else Offset.Unspecified
            board(art, candy, tip, if (needle.isSpecified && point[0].isNaN()) SCRATCHED else last[0], top, size.height - foot)
        }

        Box(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().height(56.dp).padding(start = 12.dp, end = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("$name ▾", Modifier.clip(RoundedCornerShape(12.dp)).background(Color(0x1F3A2410)).clickable(onClickLabel = "모양 고르기") { sheet = "pick" }.padding(horizontal = 12.dp, vertical = 8.dp).semantics { contentDescription = "모양 $name" }, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = INK, maxLines = 1, softWrap = false)
                Text("금 $cracks/$CRACKS", Modifier.padding(start = 12.dp).semantics { contentDescription = "금 ${cracks}번" }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = if (c.cracks > 0) RED else INK, maxLines = 1, softWrap = false)
                Text("$part%", Modifier.padding(start = 12.dp).semantics { contentDescription = "긁은 만큼 ${part}퍼센트" }, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = INK, maxLines = 1, softWrap = false)
                Text("${seconds}초", Modifier.weight(1f).padding(horizontal = 8.dp), fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = INK.copy(alpha = .7f), maxLines = 1, softWrap = false, textAlign = TextAlign.End)
                Round(Icons.AutoMirrored.Outlined.HelpOutline, "놀이 방법") { sheet = "rules" }
                Round(if (soundOn) Icons.AutoMirrored.Outlined.VolumeUp else Icons.AutoMirrored.Outlined.VolumeOff, if (soundOn) "소리 끄기" else "소리 켜기", setSound)
            }
            if (c.count == 0 && c.cracks == 0 && best.cracks.all { it < 0 } && sheet == "") Text(
                "바늘 끝으로 눌린 선을 천천히 따라 그어요",
                Modifier.align(Alignment.BottomCenter).padding(start = 16.dp, end = 16.dp, bottom = 28.dp).clip(RoundedCornerShape(14.dp)).background(PANEL.copy(alpha = .95f)).padding(horizontal = 16.dp, vertical = 9.dp),
                fontSize = 14.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold, color = INK, textAlign = TextAlign.Center,
            )
            // How it ended is told under the candy, so that the candy can still be seen.
            if (c.over && sheet == "") Column(
                Modifier.align(Alignment.BottomCenter).padding(16.dp).widthIn(max = 360.dp).fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(PANEL).semantics { paneTitle = if (c.out) "$name 뽑음" else "깨졌어요" }.padding(16.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                if (c.out) {
                    Text("$name 뽑음", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = INK)
                    Text("금 ${c.cracks}번 · ${tenths((c.time * 10).toInt().coerceAtLeast(1))}", Modifier.padding(top = 4.dp), fontSize = 16.sp, color = INK)
                    Row(Modifier.padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text("가장 잘한 것 ${mark(best, c.shape)}", fontSize = 14.sp, color = INK.copy(alpha = .8f))
                        if (fresh) Text("새 기록", Modifier.padding(start = 8.dp).clip(RoundedCornerShape(8.dp)).background(RED).padding(horizontal = 8.dp, vertical = 2.dp), fontSize = 13.sp, fontWeight = FontWeight.Bold, color = Color.White)
                    }
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton({ again(c.shape) }, Modifier.heightIn(min = 50.dp)) { Text("다시", fontSize = 16.sp, color = INK) }
                        Button({ again((c.shape + 1) % SHAPES.size) }, Modifier.heightIn(min = 50.dp)) { Text("다음 모양 · ${SHAPES[(c.shape + 1) % SHAPES.size].name}", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    }
                } else {
                    Text("깨졌어요", fontSize = 20.sp, fontWeight = FontWeight.Bold, color = INK)
                    Text("$part% 긁음", Modifier.padding(top = 4.dp), fontSize = 16.sp, color = INK)
                    Row(Modifier.padding(top = 12.dp), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        OutlinedButton({ sheet = "pick" }, Modifier.heightIn(min = 50.dp)) { Text("모양 고르기", fontSize = 16.sp, color = INK) }
                        Button({ again(c.shape) }, Modifier.heightIn(min = 50.dp)) { Text("다시", fontSize = 16.sp, fontWeight = FontWeight.Bold) }
                    }
                }
            }
        }

        if (sheet == "pick") Panel("모양", { sheet = "" }) {
            for (row in SHAPES.indices.chunked(2)) Row(Modifier.padding(vertical = 4.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (i in row) Column(
                    Modifier.width(128.dp).clip(RoundedCornerShape(16.dp)).background(if (i == c.shape) Color(0x40D08A23) else Color(0x12000000)).clickable(onClickLabel = "이 모양으로") { again(i) }.padding(10.dp).semantics { contentDescription = "${SHAPES[i].name} 고르기" },
                    horizontalAlignment = Alignment.CenterHorizontally,
                ) {
                    Canvas(Modifier.size(64.dp)) { drawCircle(CARAMEL); drawPath(outline(SHAPES[i].line, center, size.minDimension / 2), INK.copy(alpha = .78f), style = Stroke(size.minDimension * .035f, join = StrokeJoin.Round)) }
                    Text(SHAPES[i].name, Modifier.padding(top = 6.dp), fontSize = 15.sp, fontWeight = FontWeight.Bold, color = INK)
                    Text(mark(best, i), fontSize = 12.sp, color = INK.copy(alpha = .75f), maxLines = 1, softWrap = false)
                }
            }
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
        if (sheet == "rules") Panel("놀이 방법", { sheet = "" }) {
            Text(RULES, fontSize = 15.sp, lineHeight = 22.sp, color = INK)
            TextButton({ sheet = "" }, Modifier.padding(top = 6.dp).heightIn(min = 48.dp)) { Text("닫기", fontSize = 15.sp, color = INK) }
        }
    }
}

@Composable
private fun Round(icon: ImageVector, says: String, onClick: () -> Unit) = IconButton(onClick, Modifier.size(48.dp)) { Icon(icon, says, tint = INK) }

/** A panel over the board. A touch beside it closes it. */
@Composable
private fun Panel(title: String, close: () -> Unit, content: @Composable ColumnScope.() -> Unit) = Box(
    Modifier.fillMaxSize().background(Color(0x7A2A1C10)).pointerInput(close) { detectTapGestures { close() } }.safeDrawingPadding().padding(24.dp), contentAlignment = Alignment.Center,
) {
    Column(
        Modifier.widthIn(max = 320.dp).clip(RoundedCornerShape(24.dp)).background(PANEL).pointerInput(Unit) { detectTapGestures { } }.semantics { paneTitle = title }.verticalScroll(rememberScrollState()).padding(22.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, Modifier.padding(bottom = 12.dp), fontSize = 22.sp, fontWeight = FontWeight.Bold, color = INK, textAlign = TextAlign.Center)
        content()
    }
}
