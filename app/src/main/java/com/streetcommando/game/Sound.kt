package com.streetcommando.game

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.media.SoundPool
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

/** Sound effects and music, synthesized on first launch and cached as WAV files. */
class Sound(private val context: Context) {

    companion object {
        const val SHOT = 0
        const val SNIPER = 1
        const val BOOM = 2
        const val PICK = 3
        const val JUMP = 4
        const val HIT = 5
        const val ENEMY_SHOT = 6
        const val CLICK = 7
        private const val RATE = 22050
    }

    @Volatile
    var sfxOn = true
    @Volatile
    var musicOn = true

    private val pool: SoundPool = SoundPool.Builder()
        .setMaxStreams(10)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_GAME)
                .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                .build()
        ).build()
    private val ids = IntArray(8)
    @Volatile
    private var ready = false
    private var player: MediaPlayer? = null
    private var musicFile: File? = null
    @Volatile
    private var wantMusic = false

    init {
        Thread {
            try {
                val dir = File(context.cacheDir, "sfx_v1").apply { mkdirs() }
                val gens: List<() -> ShortArray> = listOf(
                    { shot(0.09f, 900f) }, { shot(0.22f, 420f) }, { boom() }, { pick() },
                    { jump() }, { hit() }, { shot(0.07f, 1300f) }, { click() }
                )
                for (i in gens.indices) {
                    val f = File(dir, "s$i.wav")
                    if (!f.exists()) writeWav(f, gens[i]())
                    ids[i] = pool.load(f.absolutePath, 1)
                }
                val m = File(dir, "music.wav")
                if (!m.exists()) writeWav(m, music())
                musicFile = m
                ready = true
                if (wantMusic) startMusic()
            } catch (e: Exception) {
            }
        }.start()
    }

    fun play(id: Int, vol: Float = 1f) {
        if (!sfxOn || !ready) return
        pool.play(ids[id], vol, vol, 1, 0, 1f)
    }

    @Synchronized
    fun startMusic() {
        wantMusic = true
        if (!musicOn || !ready) return
        try {
            val p = player ?: MediaPlayer().also {
                it.setDataSource(musicFile!!.absolutePath)
                it.isLooping = true
                it.setVolume(0.35f, 0.35f)
                it.prepare()
                player = it
            }
            if (!p.isPlaying) p.start()
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun pauseMusic() {
        try {
            player?.let { if (it.isPlaying) it.pause() }
        } catch (e: Exception) {
        }
    }

    @Synchronized
    fun stopAll() {
        wantMusic = false
        pauseMusic()
    }

    // ------------------------------------------------------------ synthesis

    private val rnd = Random(7)

    private fun shot(len: Float, tone: Float): ShortArray {
        val n = (RATE * len).toInt()
        val out = ShortArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i / RATE.toFloat()
            val env = exp(-t * (14f / len) * 0.35f)
            val noise = rnd.nextFloat() * 2f - 1f
            lp += (noise - lp) * 0.45f
            val body = sin(2f * PI.toFloat() * tone * t * (1f - t * 2f)) * exp(-t * 40f)
            out[i] = ((lp * 0.75f + body * 0.5f) * env * 26000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun boom(): ShortArray {
        val n = (RATE * 0.9f).toInt()
        val out = ShortArray(n)
        var lp = 0f
        for (i in 0 until n) {
            val t = i / RATE.toFloat()
            val env = exp(-t * 4.5f)
            lp += ((rnd.nextFloat() * 2f - 1f) - lp) * 0.08f
            val rumble = sin(2f * PI.toFloat() * (60f - t * 30f) * t)
            out[i] = ((lp * 2.4f + rumble * 0.5f) * env * 22000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun tone(len: Float, f0: Float, f1: Float, decay: Float): ShortArray {
        val n = (RATE * len).toInt()
        val out = ShortArray(n)
        var ph = 0f
        for (i in 0 until n) {
            val t = i / RATE.toFloat()
            val f = f0 + (f1 - f0) * (t / len)
            ph += 2f * PI.toFloat() * f / RATE
            val sq = if (sin(ph) > 0f) 1f else -1f
            out[i] = ((sin(ph) * 0.6f + sq * 0.2f) * exp(-t * decay) * 16000f).toInt().toShort()
        }
        return out
    }

    private fun pick() = tone(0.18f, 700f, 1500f, 8f)
    private fun jump() = tone(0.15f, 300f, 650f, 10f)
    private fun hit() = tone(0.3f, 300f, 90f, 6f)
    private fun click() = tone(0.05f, 1200f, 900f, 40f)

    /** 8-bar driving synth loop, about 12.8 s */
    private fun music(): ShortArray {
        val bpm = 150f
        val step = 60f / bpm / 2f
        val steps = 64
        val n = (RATE * step * steps).toInt()
        val out = FloatArray(n)
        val roots = floatArrayOf(110f, 110f, 87.31f, 98f, 110f, 110f, 130.81f, 98f)
        val arp = floatArrayOf(1f, 1.5f, 2f, 1.5f, 1.2f, 1.5f, 2f, 2.4f)
        for (s in 0 until steps) {
            val bar = s / 8
            val root = roots[bar]
            val start = (s * step * RATE).toInt()
            val len = (step * RATE).toInt()
            for (j in 0 until len) {
                val i = start + j
                if (i >= n) break
                val t = j / RATE.toFloat()
                // bass
                val bf = root / 2f
                val bass = (if (sin(2f * PI.toFloat() * bf * (i / RATE.toFloat())) > 0f) 1f else -1f) * 0.18f * exp(-t * 6f)
                // arp lead
                val lf = root * 2f * arp[s % 8]
                val lead = sin(2f * PI.toFloat() * lf * t) * 0.16f * exp(-t * 9f)
                // kick on beats, hat on offbeats
                val kick = if (s % 4 == 0) sin(2f * PI.toFloat() * (120f - t * 400f).coerceAtLeast(40f) * t) * 0.5f * exp(-t * 18f) else 0f
                val hat = if (s % 2 == 1) (rnd.nextFloat() * 2f - 1f) * 0.06f * exp(-t * 60f) else 0f
                val snare = if (s % 8 == 4) (rnd.nextFloat() * 2f - 1f) * 0.22f * exp(-t * 20f) else 0f
                out[i] += bass + lead + kick + hat + snare
            }
        }
        return ShortArray(n) { (out[it] * 24000f).toInt().coerceIn(-32767, 32767).toShort() }
    }

    private fun writeWav(f: File, data: ShortArray) {
        val bytes = data.size * 2
        FileOutputStream(f).use { os ->
            val h = java.nio.ByteBuffer.allocate(44).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            h.put("RIFF".toByteArray()); h.putInt(36 + bytes); h.put("WAVE".toByteArray())
            h.put("fmt ".toByteArray()); h.putInt(16); h.putShort(1); h.putShort(1)
            h.putInt(RATE); h.putInt(RATE * 2); h.putShort(2); h.putShort(16)
            h.put("data".toByteArray()); h.putInt(bytes)
            os.write(h.array())
            val b = java.nio.ByteBuffer.allocate(bytes).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (s in data) b.putShort(s)
            os.write(b.array())
        }
    }
}
