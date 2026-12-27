package com.example.game.audio

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin
import kotlin.random.Random

enum class RtsSound {
    SELECT,
    ORDER_MOVE,
    ORDER_ATTACK,
    WAR_HORN,
    PEACE_CHORD,
    BUILD_START,
    BUILD_COMPLETE,
    GATHER_WOOD,
    GATHER_MINE,
    COMBAT_HIT,
    ARROW_SHOT,
    EXPLOSION,
    SETTLEMENT_FOUNDED,
    SETTLEMENT_CONQUERED,
    ROC_CRY,
    ALERT_WARNING,
    VICTORY,
    DEFEAT
}

/**
 * Offline procedural PCM sound synthesizer producing crisp classic RTS audio cues
 * inspired by Empire Earth 1 (brass war horns, sword clashes, bow twangs, hammer knocks,
 * mining clinks, settlement fanfares, and eagle/roc calls).
 * Runs off the main thread with per-sound throttling and graceful failure fallback.
 */
class GameSoundManager {

    @Volatile
    var enabled: Boolean = true

    private val sampleRate = 22050
    private val executor = Executors.newSingleThreadExecutor { r ->
        Thread(r, "rokhalis-audio").apply { isDaemon = true }
    }
    private val lastPlayedMs = ConcurrentHashMap<RtsSound, Long>()
    private val pcmCache = ConcurrentHashMap<RtsSound, ShortArray>()

    private fun minCooldownMs(sound: RtsSound): Long = when (sound) {
        RtsSound.COMBAT_HIT, RtsSound.ARROW_SHOT -> 180L
        RtsSound.GATHER_WOOD, RtsSound.GATHER_MINE -> 650L
        RtsSound.EXPLOSION -> 280L
        RtsSound.SELECT -> 70L
        RtsSound.ORDER_MOVE, RtsSound.ORDER_ATTACK -> 120L
        RtsSound.WAR_HORN, RtsSound.PEACE_CHORD, RtsSound.SETTLEMENT_CONQUERED, RtsSound.VICTORY, RtsSound.DEFEAT -> 900L
        RtsSound.ALERT_WARNING -> 1600L
        else -> 160L
    }

    fun play(sound: RtsSound) {
        if (!enabled) return
        val now = System.currentTimeMillis()
        val prev = lastPlayedMs[sound] ?: 0L
        if (now - prev < minCooldownMs(sound)) return
        lastPlayedMs[sound] = now

        runCatching {
            executor.execute {
                if (!enabled) return@execute
                runCatching {
                    val pcm = pcmCache.getOrPut(sound) { synthesize(sound) }
                    playPcm(pcm)
                }
            }
        }
    }

    fun release() {
        runCatching { executor.shutdownNow() }
    }

    private fun playPcm(samples: ShortArray) {
        if (samples.isEmpty()) return
        val bytes = samples.size * 2
        val minBuf = AudioTrack.getMinBufferSize(
            sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(bytes)
        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        try {
            track.write(samples, 0, samples.size)
            track.play()
            val durationMs = (samples.size * 1000L / sampleRate) + 40L
            Thread.sleep(durationMs.coerceAtMost(2200L))
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    private fun synthesize(sound: RtsSound): ShortArray = toPcm(when (sound) {
        RtsSound.SELECT -> sequence(
            tone(580.0, 0.045, 0.30, Wave.TRIANGLE),
            tone(840.0, 0.055, 0.25, Wave.SINE)
        )
        RtsSound.ORDER_MOVE -> mix(
            tone(145.0, 0.14, 0.42, Wave.SINE, slideTo = 78.0),
            sequence(silence(0.02), tone(330.0, 0.09, 0.20, Wave.TRIANGLE))
        )
        RtsSound.ORDER_ATTACK -> mix(
            noiseBurst(0.11, 0.28, decay = 18.0),
            tone(220.0, 0.18, 0.34, Wave.BRASS, slideTo = 294.0)
        )
        RtsSound.WAR_HORN -> {
            // Iconic deep Empire Earth-style medieval brass war horn chord
            val horn1 = tone(110.0, 0.85, 0.45, Wave.BRASS, attack = 0.09, decay = 2.0)
            val horn2 = tone(165.0, 0.85, 0.32, Wave.BRASS, attack = 0.12, decay = 2.2)
            val horn3 = tone(220.0, 0.78, 0.18, Wave.BRASS, attack = 0.16, decay = 2.5)
            mix(horn1, horn2, horn3)
        }
        RtsSound.PEACE_CHORD -> sequence(
            tone(262.0, 0.18, 0.24, Wave.SINE),
            tone(330.0, 0.18, 0.24, Wave.SINE),
            tone(392.0, 0.24, 0.26, Wave.SINE),
            tone(523.0, 0.36, 0.22, Wave.TRIANGLE)
        )
        RtsSound.BUILD_START -> sequence(
            mix(tone(190.0, 0.07, 0.36, Wave.TRIANGLE, slideTo = 110.0), noiseBurst(0.05, 0.22, 30.0)),
            silence(0.06),
            mix(tone(215.0, 0.07, 0.34, Wave.TRIANGLE, slideTo = 125.0), noiseBurst(0.05, 0.20, 30.0))
        )
        RtsSound.BUILD_COMPLETE -> sequence(
            tone(392.0, 0.11, 0.26, Wave.BRASS),
            tone(494.0, 0.11, 0.26, Wave.BRASS),
            tone(587.0, 0.28, 0.32, Wave.BRASS)
        )
        RtsSound.GATHER_WOOD -> mix(
            tone(160.0, 0.08, 0.28, Wave.TRIANGLE, slideTo = 92.0),
            noiseBurst(0.06, 0.18, 28.0)
        )
        RtsSound.GATHER_MINE -> mix(
            tone(1480.0, 0.10, 0.18, Wave.SINE, decay = 22.0),
            tone(2140.0, 0.09, 0.14, Wave.SINE, decay = 26.0),
            noiseBurst(0.04, 0.14, 40.0)
        )
        RtsSound.COMBAT_HIT -> mix(
            noiseBurst(0.09, 0.26, 22.0),
            tone(680.0, 0.09, 0.16, Wave.SAW, decay = 24.0, slideTo = 410.0)
        )
        RtsSound.ARROW_SHOT -> mix(
            tone(520.0, 0.09, 0.18, Wave.TRIANGLE, slideTo = 180.0, decay = 24.0),
            noiseBurst(0.06, 0.12, 30.0)
        )
        RtsSound.EXPLOSION -> mix(
            noiseBurst(0.38, 0.42, 6.5),
            tone(92.0, 0.38, 0.46, Wave.SINE, slideTo = 34.0, decay = 5.5)
        )
        RtsSound.SETTLEMENT_FOUNDED -> sequence(
            tone(294.0, 0.14, 0.28, Wave.BRASS),
            tone(440.0, 0.32, 0.34, Wave.BRASS)
        )
        RtsSound.SETTLEMENT_CONQUERED -> sequence(
            tone(262.0, 0.13, 0.30, Wave.BRASS),
            tone(330.0, 0.13, 0.30, Wave.BRASS),
            tone(392.0, 0.15, 0.32, Wave.BRASS),
            mix(
                tone(523.0, 0.50, 0.34, Wave.BRASS, attack = 0.03, decay = 2.6),
                tone(392.0, 0.50, 0.22, Wave.BRASS, attack = 0.03, decay = 2.6)
            )
        )
        RtsSound.ROC_CRY -> mix(
            tone(1680.0, 0.34, 0.20, Wave.TRIANGLE, slideTo = 1120.0, attack = 0.04, decay = 4.2),
            tone(2240.0, 0.28, 0.10, Wave.SINE, slideTo = 1480.0, attack = 0.04, decay = 5.5),
            noiseBurst(0.24, 0.08, 7.0)
        )
        RtsSound.ALERT_WARNING -> sequence(
            mix(
                tone(440.0, 0.14, 0.32, Wave.BRASS, attack = 0.01, decay = 4.0),
                tone(880.0, 0.12, 0.14, Wave.TRIANGLE, attack = 0.01, decay = 6.0)
            ),
            silence(0.05),
            mix(
                tone(554.0, 0.24, 0.34, Wave.BRASS, attack = 0.01, decay = 3.0),
                tone(1108.0, 0.20, 0.16, Wave.TRIANGLE, attack = 0.01, decay = 5.0)
            )
        )
        RtsSound.VICTORY -> sequence(
            tone(294.0, 0.14, 0.32, Wave.BRASS),
            tone(370.0, 0.14, 0.32, Wave.BRASS),
            tone(440.0, 0.18, 0.34, Wave.BRASS),
            mix(
                tone(587.0, 0.65, 0.36, Wave.BRASS, attack = 0.04, decay = 2.0),
                tone(440.0, 0.65, 0.24, Wave.BRASS, attack = 0.04, decay = 2.0)
            )
        )
        RtsSound.DEFEAT -> sequence(
            tone(294.0, 0.24, 0.30, Wave.BRASS),
            tone(262.0, 0.24, 0.30, Wave.BRASS),
            tone(220.0, 0.28, 0.30, Wave.BRASS),
            tone(175.0, 0.60, 0.34, Wave.BRASS, decay = 2.2)
        )
    })

    private enum class Wave { SINE, TRIANGLE, SAW, BRASS }

    private fun silence(durationSec: Double): FloatArray = FloatArray((sampleRate * durationSec).toInt())

    private fun tone(
        freqHz: Double,
        durationSec: Double,
        volume: Double,
        wave: Wave,
        slideTo: Double = freqHz,
        attack: Double = 0.015,
        decay: Double = 4.5
    ): FloatArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = FloatArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val p = i.toDouble() / count
            val f = freqHz + (slideTo - freqHz) * p
            phase += 2.0 * PI * f / sampleRate
            val sample = when (wave) {
                Wave.SINE -> sin(phase)
                Wave.TRIANGLE -> (2.0 / PI) * kotlin.math.asin(sin(phase))
                Wave.SAW -> 2.0 * ((phase / (2.0 * PI)) - kotlin.math.floor(0.5 + phase / (2.0 * PI)))
                Wave.BRASS -> {
                    // Warm medieval horn timbre from rich odd/even harmonics
                    sin(phase) * 0.56 + sin(phase * 2.0) * 0.28 + sin(phase * 3.0) * 0.16
                }
            }
            val envAttack = if (t < attack) (t / attack) else 1.0
            val envRelease = exp(-decay * t)
            val tailFade = if (p > 0.88) (1.0 - p) / 0.12 else 1.0
            out[i] = (sample * volume * envAttack * envRelease * tailFade).toFloat()
        }
        return out
    }

    private fun noiseBurst(durationSec: Double, volume: Double, decay: Double): FloatArray {
        val count = (sampleRate * durationSec).toInt().coerceAtLeast(1)
        val out = FloatArray(count)
        val rng = Random(42)
        var prev = 0f
        for (i in 0 until count) {
            val t = i.toDouble() / sampleRate
            val white = rng.nextFloat() * 2f - 1f
            // Mild low-pass smoothing for punchier impact sound
            val filtered = prev * 0.55f + white * 0.45f
            prev = filtered
            out[i] = (filtered * volume * exp(-decay * t)).toFloat()
        }
        return out
    }

    private fun sequence(vararg parts: FloatArray): FloatArray {
        val total = parts.sumOf { it.size }
        val out = FloatArray(total)
        var idx = 0
        parts.forEach { part ->
            part.copyInto(out, idx)
            idx += part.size
        }
        return out
    }

    private fun mix(vararg parts: FloatArray): FloatArray {
        val maxLen = parts.maxOfOrNull { it.size } ?: 0
        val out = FloatArray(maxLen)
        for (i in 0 until maxLen) {
            var sum = 0f
            parts.forEach { p -> if (i < p.size) sum += p[i] }
            out[i] = sum
        }
        return out
    }

    private fun toPcm(samples: FloatArray): ShortArray {
        val out = ShortArray(samples.size)
        for (i in samples.indices) {
            out[i] = (samples[i].coerceIn(-1f, 1f) * Short.MAX_VALUE).toInt().toShort()
        }
        return out
    }
}
