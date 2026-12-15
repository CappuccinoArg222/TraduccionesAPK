package com.ejemplo.personajes

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/**
 * Sonidos y música hechos en el momento (sin archivos): efectos tiernos para cada gesto
 * y una melodía tranquila que cambia de día a de noche.
 */
object Sound {
    private const val RATE = 22050
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val cache = HashMap<String, ShortArray>()
    private var music: AudioTrack? = null
    private var musicNight: Boolean? = null
    var sfxOn = true
        private set
    var musicOn = true
        private set

    fun load(ctx: Context) {
        val p = ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
        sfxOn = p.getBoolean("sfx", true)
        musicOn = p.getBoolean("music", true)
    }

    fun setSfx(ctx: Context, on: Boolean) { sfxOn = on; ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE).edit().putBoolean("sfx", on).apply() }

    fun setMusic(ctx: Context, on: Boolean, night: Boolean) {
        musicOn = on
        ctx.getSharedPreferences("ajustes", Context.MODE_PRIVATE).edit().putBoolean("music", on).apply()
        if (on) startMusic(night) else stopMusic()
    }

    /** Sonido de cada emoción del personaje. */
    fun forEmotion(e: String) = when (e) {
        "saluda" -> "hello"; "feliz" -> "sparkle"; "riendo" -> "boing"; "sonrojado" -> "heart"; "sorprendido" -> "surprise"
        "pensativo" -> "hmm"; "triste" -> "sad"; "enojado" -> "angry"; "asustado" -> "shiver"; else -> "pop"
    }

    fun play(name: String) {
        if (!sfxOn) return
        scope.launch {
            val s = synchronized(cache) { cache.getOrPut(name) { synth(name) } }
            val t = track(s, loop = false, volume = 0.7f)
            t.play()
            delay(s.size * 1000L / RATE + 150)
            t.release()
        }
    }

    fun startMusic(night: Boolean) {
        if (!musicOn || (music != null && musicNight == night)) return
        stopMusic()
        musicNight = night
        scope.launch {
            val t = track(song(night), loop = true, volume = 0.35f)
            if (musicNight == night && music == null) { music = t; t.play() } else t.release()
        }
    }

    fun stopMusic() { music?.run { stop(); release() }; music = null; musicNight = null }
    fun pauseMusic() { music?.pause() }
    fun resumeMusic() { if (musicOn) music?.play() }

    private fun track(samples: ShortArray, loop: Boolean, volume: Float): AudioTrack {
        val t = AudioTrack.Builder()
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_GAME).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
            .setAudioFormat(AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT).setSampleRate(RATE).setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
            .setBufferSizeInBytes(samples.size * 2)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        t.write(samples, 0, samples.size)
        if (loop) t.setLoopPoints(0, samples.size, -1)
        t.setVolume(volume)
        return t
    }

    // ---- síntesis ----

    private class Buf(seconds: Double) { val d = DoubleArray((seconds * RATE).toInt()) }

    /** Tono con barrido de frecuencia y envolvente suave. wave: 0 seno, 1 triángulo, 2 ruido. */
    private fun Buf.tone(at: Double, dur: Double, f0: Double, f1: Double = f0, vol: Double = 0.5, wave: Int = 0, attack: Double = 0.01, vibrato: Double = 0.0) {
        val start = (at * RATE).toInt()
        val n = (dur * RATE).toInt()
        var phase = 0.0
        for (i in 0 until n) {
            val idx = start + i
            if (idx >= d.size) break
            val t = i.toDouble() / RATE
            val f = f0 + (f1 - f0) * (i.toDouble() / n) + vibrato * sin(2 * PI * 7 * t)
            phase += 2 * PI * f / RATE
            val env = minOf(1.0, t / attack) * exp(-3.5 * t / dur)
            val v = when (wave) { 1 -> 2 / PI * kotlin.math.asin(sin(phase)); 2 -> Random.nextDouble(-1.0, 1.0); else -> sin(phase) }
            d[idx] += v * env * vol
        }
    }

    private fun Buf.pcm(): ShortArray {
        val peak = d.maxOf { abs(it) }.coerceAtLeast(1.0)
        return ShortArray(d.size) { (d[it] / peak * 0.9 * Short.MAX_VALUE).toInt().toShort() }
    }

    private fun synth(name: String): ShortArray = when (name) {
        "pop" -> Buf(0.12).apply { tone(0.0, 0.1, 380.0, 900.0) }
        "send" -> Buf(0.14).apply { tone(0.0, 0.05, 880.0, vol = 0.4); tone(0.05, 0.08, 1320.0, vol = 0.4) }
        "hello" -> Buf(0.4).apply { tone(0.0, 0.12, 660.0, wave = 1); tone(0.12, 0.25, 990.0, wave = 1) }
        "sparkle" -> Buf(0.4).apply { listOf(1320.0, 1760.0, 2093.0, 2637.0).forEachIndexed { i, f -> tone(i * 0.06, 0.15, f, vol = 0.35, wave = 1) } }
        "boing" -> Buf(0.45).apply { tone(0.0, 0.42, 260.0, 520.0, vibrato = 40.0) }
        "heart" -> Buf(0.45).apply { tone(0.0, 0.2, 587.0, wave = 1, attack = 0.03); tone(0.16, 0.28, 880.0, wave = 1, attack = 0.03) }
        "surprise" -> Buf(0.25).apply { tone(0.0, 0.22, 450.0, 1300.0, wave = 1) }
        "hmm" -> Buf(0.5).apply { tone(0.0, 0.45, 300.0, 340.0, vol = 0.4, vibrato = 6.0, attack = 0.08) }
        "sad" -> Buf(0.75).apply { tone(0.0, 0.3, 523.0, 494.0, wave = 1); tone(0.3, 0.45, 392.0, 370.0, wave = 1) }
        "angry" -> Buf(0.35).apply { repeat(3) { tone(it * 0.1, 0.09, 160.0, 120.0, vol = 0.5, wave = 2) }; tone(0.0, 0.3, 110.0, 90.0, vol = 0.4) }
        "shiver" -> Buf(0.45).apply { tone(0.0, 0.42, 700.0, 650.0, vol = 0.35, vibrato = 60.0) }
        "splash" -> Buf(0.4).apply { tone(0.0, 0.38, 200.0, vol = 0.6, wave = 2) }
        "bite" -> Buf(0.2).apply { tone(0.0, 0.08, 1200.0, vol = 0.4); tone(0.09, 0.08, 1200.0, vol = 0.4) }
        "catch" -> Buf(0.6).apply { listOf(523.0, 659.0, 784.0, 1047.0).forEachIndexed { i, f -> tone(i * 0.08, 0.3, f, vol = 0.4, wave = 1) } }
        else -> Buf(0.1).apply { tone(0.0, 0.08, 600.0) }
    }.pcm()

    /** 8 compases de música tranquila: acordes suaves y una melodía pentatónica (de noche más lenta y menor). */
    private fun song(night: Boolean): ShortArray {
        val bpm = if (night) 72.0 else 92.0
        val beat = 60 / bpm
        val bars = 8
        val b = Buf(bars * 4 * beat)
        val rnd = Random(if (night) 7 else 3)
        val root = if (night) 196.0 else 261.6
        // Progresión de acordes (en semitonos desde la raíz).
        val chords = if (night) listOf(listOf(0, 3, 7), listOf(-4, 0, 3), listOf(-2, 2, 5), listOf(-5, -2, 2))
            else listOf(listOf(0, 4, 7), listOf(-3, 0, 4), listOf(-7, -3, 0), listOf(-5, -1, 2))
        val scale = if (night) listOf(0, 3, 5, 7, 10, 12, 15) else listOf(0, 2, 4, 7, 9, 12, 14)
        fun freq(semi: Int) = root * Math.pow(2.0, semi / 12.0)
        for (bar in 0 until bars) {
            val chord = chords[bar % chords.size]
            chord.forEach { b.tone(bar * 4 * beat, 4 * beat, freq(it - 12), vol = 0.12, attack = 0.6) }
            for (step in 0 until 8) {
                if (rnd.nextDouble() < if (night) 0.45 else 0.6) {
                    b.tone(bar * 4 * beat + step * beat / 2, beat * 1.2, freq(scale[rnd.nextInt(scale.size)]), vol = 0.18, wave = 1, attack = 0.005)
                }
            }
        }
        return b.pcm()
    }
}
