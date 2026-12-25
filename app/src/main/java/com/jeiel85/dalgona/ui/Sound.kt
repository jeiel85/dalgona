package com.jeiel85.dalgona.ui

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.os.SystemClock
import android.util.Log
import java.io.DataOutputStream
import java.io.File
import java.io.IOException
import kotlin.concurrent.thread
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

/** What the board asks to hear. The screen knows only this, so that it can be drawn where nothing can sound (the previews). */
interface Sounds {
    /** The needle scratches the line. */
    fun scratch()
    /** It strays or skids. */
    fun skid()
    /** The candy cracks. */
    fun crack()
    /** The candy breaks. */
    fun broke()
    /** The shape is out. */
    fun out()
}

/** Small sounds made here instead of shipped as files. */
class Sound(context: Context) : Sounds {
    var on = true
    private val pool = SoundPool.Builder().setMaxStreams(6).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    private val dir = context.cacheDir
    @Volatile private var grit: Int? = null
    @Volatile private var squeak: Int? = null
    @Volatile private var snap: Int? = null
    @Volatile private var crumble: Int? = null
    @Volatile private var pop: Int? = null
    private var turn = 0
    private var scratched = 0L
    private var skidded = 0L

    init {
        // Making the waves takes a moment on a slow phone, so the game starts without waiting for them.
        thread(name = "sound", priority = Thread.MIN_PRIORITY) {
            /** A hiss that is the same every time: a number between -1 and 1 for each sample. */
            fun hiss(t: Double) = (sin((t * RATE).toInt() * 12.9898) * 43758.5453).let { it - Math.floor(it) } * 2 - 1
            /** A soft struck note. */
            fun note(t: Double, at: Double, pitch: Double) = if (t < at) 0.0 else (t - at).let { d -> (sin(2 * PI * pitch * d) + .3 * sin(4 * PI * pitch * d)) * exp(-6 * d) * (d / .004).coerceAtMost(1.0) }
            fun burst(t: Double, at: Double, sharp: Double) = if (t < at) 0.0 else hiss(t) * exp(-sharp * (t - at))
            grit = load("grit-v1", .06) { t -> hiss(t) * exp(-55 * t) * (t / .002).coerceAtMost(1.0) * .22 }
            squeak = load("squeak-v1", .14) { t -> (sin(2 * PI * (1700 + 500 * sin(2 * PI * 38 * t)) * t) * .1 + hiss(t) * .08) * exp(-22 * t) * (t / .003).coerceAtMost(1.0) }
            snap = load("snap-v1", .16) { t -> (hiss(t) * exp(-70 * t) * .55 + sin(2 * PI * 150 * t) * exp(-38 * t) * .35) * (t / .001).coerceAtMost(1.0) }
            crumble = load("crumble-v1", .6) { t -> (burst(t, 0.0, 45.0) * .5 + burst(t, .09, 40.0) * .4 + burst(t, .2, 30.0) * .35 + burst(t, .33, 22.0) * .25 + sin(2 * PI * 110 * t) * exp(-14 * t) * .3) * (t / .001).coerceAtMost(1.0) }
            pop = load("pop-v1", .8) { t -> sin(2 * PI * (520 - 900 * t).coerceAtLeast(120.0) * t) * exp(-30 * t) * .4 + (note(t, .08, 784.0) + note(t, .2, 1046.5)) * .22 }
        }
    }

    /** (Scratching sounds now and then, not at every touch the screen tells of, and a little differently each time.) */
    override fun scratch() { val now = SystemClock.uptimeMillis(); if (now - scratched < 70) return; scratched = now; if (on) grit?.let { pool.play(it, .5f, .5f, 1, 0, .85f + (turn++ % 6) * .06f) } }
    override fun skid() { val now = SystemClock.uptimeMillis(); if (now - skidded < 160) return; skidded = now; play(squeak, .5f) }
    override fun crack() = play(snap, .7f)
    override fun broke() = play(crumble, .7f)
    override fun out() = play(pop, .7f)
    fun release() = pool.release()

    private fun play(id: Int?, volume: Float) { if (on && id != null) pool.play(id, volume, volume, 1, 0, 1f) }

    private fun load(name: String, seconds: Double, wave: (Double) -> Double): Int? = try {
        val file = File(dir, "$name.wav"); val n = (RATE * seconds).toInt()
        // Written once and kept; a half-written file from a killed app never gets the final name.
        if (!file.exists()) {
            val part = File.createTempFile(name, ".part", dir)
            DataOutputStream(part.outputStream().buffered()).use { o ->
                fun le(v: Int, bytes: Int) = repeat(bytes) { o.write(v shr (8 * it)) }
                o.writeBytes("RIFF"); le(36 + n * 2, 4); o.writeBytes("WAVEfmt "); le(16, 4); le(1, 2); le(1, 2); le(RATE, 4); le(RATE * 2, 4); le(2, 2); le(16, 2); o.writeBytes("data"); le(n * 2, 4)
                for (i in 0 until n) le((wave(i / RATE.toDouble()).coerceIn(-1.0, 1.0) * ((n - i) / 1500.0).coerceAtMost(1.0) * 32000).toInt(), 2)
            }
            if (!part.renameTo(file)) throw IOException("cannot rename $part")
        }
        pool.load(file.path, 1)
    } catch (e: IOException) { Log.w("Dalgona", "no sound: $name could not be written", e); null }

    private companion object { const val RATE = 22050 }
}
