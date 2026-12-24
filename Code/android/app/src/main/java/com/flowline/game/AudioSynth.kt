package com.flowline.game

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.os.Build
import android.os.VibrationEffect
import android.os.Vibrator
import android.os.VibratorManager
import java.util.concurrent.Executors
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.random.Random

/**
 * Direct port of src/game/audio.ts — the same WebAudio graphs rebuilt as PCM
 * (oscillator shapes, envelopes, biquad filters, filtered noise buffer) and
 * played through AudioTrack; haptics use the same vibration patterns.
 */
class AudioSynth(private val context: Context) {

    var muted = false
    var hapticsEnabled = true

    private val sampleRate = 22050
    private val executor = Executors.newSingleThreadExecutor()
    private val noiseBuffer: FloatArray by lazy { buildNoise() }
    private val vibrator: Vibrator? = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        (context.getSystemService(Context.VIBRATOR_MANAGER_SERVICE) as? VibratorManager)?.defaultVibrator
    } else {
        @Suppress("DEPRECATION")
        context.getSystemService(Context.VIBRATOR_SERVICE) as? Vibrator
    }

    private var lastLeakSoundAt = 0L
    private var lastFlowSoundAt = 0L
    private var lastAcidSoundAt = 0L
    private val rnd = Random(System.nanoTime())

    // ------------------------------------------------------------------ haptics

    private fun vibrateOneShot(ms: Long) {
        if (!hapticsEnabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createOneShot(ms, VibrationEffect.DEFAULT_AMPLITUDE))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(ms)
            }
        } catch (_: Exception) {
        }
    }

    private fun vibratePattern(pattern: LongArray) {
        if (!hapticsEnabled) return
        val v = vibrator ?: return
        if (!v.hasVibrator()) return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                v.vibrate(VibrationEffect.createWaveform(pattern, -1))
            } else {
                @Suppress("DEPRECATION")
                v.vibrate(pattern, -1)
            }
        } catch (_: Exception) {
        }
    }

    // ------------------------------------------------------------------ synthesis primitives

    private enum class Wave { SINE, TRIANGLE, SAWTOOTH }

    private class Curve {
        private val times = ArrayList<Double>()
        private val values = ArrayList<Double>()
        private val kinds = ArrayList<Int>() // 0 = set, 1 = linear, 2 = exponential

        fun set(t: Double, v: Double): Curve { times.add(t); values.add(v); kinds.add(0); return this }
        fun linear(t: Double, v: Double): Curve { times.add(t); values.add(v); kinds.add(1); return this }
        fun exponential(t: Double, v: Double): Curve { times.add(t); values.add(v); kinds.add(2); return this }

        fun valueAt(t: Double): Double {
            if (times.isEmpty()) return 1.0
            if (t <= times[0]) return values[0]
            for (i in 1 until times.size) {
                if (t <= times[i]) {
                    val t0 = times[i - 1]
                    val v0 = values[i - 1]
                    val t1 = times[i]
                    val v1 = values[i]
                    if (t1 <= t0) return v1
                    val u = (t - t0) / (t1 - t0)
                    return when (kinds[i]) {
                        1 -> v0 + (v1 - v0) * u
                        2 -> if (v0 <= 0.0 || v1 <= 0.0) v1 else v0 * (v1 / v0).pow(u)
                        else -> v0
                    }
                }
            }
            return values.last()
        }
    }

    private fun constCurve(v: Double): Curve = Curve().set(0.0, v)

    private fun mixOsc(buf: FloatArray, start: Double, stop: Double, wave: Wave, freq: Curve, gain: Curve) {
        val startI = (start * sampleRate).toInt().coerceAtLeast(0)
        val stopI = (stop * sampleRate).toInt().coerceAtMost(buf.size)
        var phase = 0.0
        for (i in startI until stopI) {
            val t = i.toDouble() / sampleRate
            phase += 2.0 * PI * freq.valueAt(t) / sampleRate
            val s = when (wave) {
                Wave.SINE -> sin(phase)
                Wave.TRIANGLE -> 2.0 / PI * kotlin.math.asin(sin(phase))
                Wave.SAWTOOTH -> 2.0 * (((phase / (2.0 * PI)) % 1.0 + 1.0) % 1.0) - 1.0
            }
            buf[i] += (s * gain.valueAt(t)).toFloat()
        }
    }

    private enum class FilterType { BANDPASS, HIGHPASS, LOWPASS }

    private class Biquad {
        private var b0 = 1.0
        private var b1 = 0.0
        private var b2 = 0.0
        private var a1 = 0.0
        private var a2 = 0.0
        private var x1 = 0.0
        private var x2 = 0.0
        private var y1 = 0.0
        private var y2 = 0.0

        fun set(type: FilterType, freq: Double, q: Double, sampleRate: Int) {
            val f = freq.coerceIn(10.0, sampleRate * 0.45)
            val w0 = 2.0 * PI * f / sampleRate
            val alpha = sin(w0) / (2.0 * q.coerceAtLeast(0.001))
            val cosW0 = cos(w0)
            val a0 = 1.0 + alpha
            when (type) {
                FilterType.BANDPASS -> {
                    b0 = alpha / a0
                    b1 = 0.0
                    b2 = -alpha / a0
                }
                FilterType.HIGHPASS -> {
                    b0 = ((1.0 + cosW0) / 2.0) / a0
                    b1 = -(1.0 + cosW0) / a0
                    b2 = ((1.0 + cosW0) / 2.0) / a0
                }
                FilterType.LOWPASS -> {
                    b0 = ((1.0 - cosW0) / 2.0) / a0
                    b1 = (1.0 - cosW0) / a0
                    b2 = ((1.0 - cosW0) / 2.0) / a0
                }
            }
            a1 = (-2.0 * cosW0) / a0
            a2 = (1.0 - alpha) / a0
        }

        fun process(x: Double): Double {
            val y = b0 * x + b1 * x1 + b2 * x2 - a1 * y1 - a2 * y2
            x2 = x1
            x1 = x
            y2 = y1
            y1 = y
            return y
        }
    }

    private fun mixNoise(buf: FloatArray, start: Double, stop: Double, type: FilterType, freq: Curve, q: Double, gain: Curve) {
        val startI = (start * sampleRate).toInt().coerceAtLeast(0)
        val stopI = (stop * sampleRate).toInt().coerceAtMost(buf.size)
        val bq = Biquad()
        for (i in startI until stopI) {
            val t = i.toDouble() / sampleRate
            bq.set(type, freq.valueAt(t), q, sampleRate)
            val x = noiseBuffer[i % noiseBuffer.size].toDouble()
            val y = bq.process(x)
            buf[i] += (y * gain.valueAt(t)).toFloat()
        }
    }

    private fun filterBuffer(buf: FloatArray, start: Double, stop: Double, type: FilterType, freq: Double, q: Double) {
        val startI = (start * sampleRate).toInt().coerceAtLeast(0)
        val stopI = (stop * sampleRate).toInt().coerceAtMost(buf.size)
        val bq = Biquad()
        bq.set(type, freq, q, sampleRate)
        for (i in startI until stopI) {
            buf[i] = bq.process(buf[i].toDouble()).toFloat()
        }
    }

    private fun buildNoise(): FloatArray {
        val len = (sampleRate * 1.4).toInt()
        val data = FloatArray(len)
        var b0 = 0.0
        var b1 = 0.0
        var b2 = 0.0
        for (i in 0 until len) {
            val w = rnd.nextDouble() * 2 - 1
            b0 = 0.997 * b0 + w * 0.029
            b1 = 0.985 * b1 + w * 0.032
            b2 = 0.95 * b2 + w * 0.048
            data[i] = ((b0 + b1 + b2 + w * 0.22) * 1.55).coerceIn(-1.0, 1.0).toFloat()
        }
        return data
    }

    private fun newBuffer(durationSec: Double): FloatArray =
        FloatArray((sampleRate * durationSec).toInt().coerceAtLeast(1))

    private fun playBuffer(buf: FloatArray) {
        val pcm = ShortArray(buf.size) { i ->
            ((buf[i].coerceIn(-1f, 1f)) * Short.MAX_VALUE).toInt().toShort()
        }
        executor.execute {
            try {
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
                    .setBufferSizeInBytes(pcm.size * 2)
                    .setTransferMode(AudioTrack.MODE_STATIC)
                    .build()
                track.write(pcm, 0, pcm.size)
                track.play()
                Thread.sleep((pcm.size * 1000L / sampleRate) + 40L)
                track.release()
            } catch (_: Exception) {
            }
        }
    }

    private fun nowMs(): Long = System.nanoTime() / 1_000_000L

    // ------------------------------------------------------------------ effects (audio.ts parity)

    fun playRotate(coupled: Boolean = false) {
        if (coupled) vibratePattern(longArrayOf(10, 18, 12)) else vibrateOneShot(9)
        if (muted) return

        val buf = newBuffer(0.12)
        val pitch = if (coupled) 560.0 else 420.0 + (rnd.nextDouble() * 70.0 - 35.0)

        mixOsc(
            buf, 0.0, 0.075, Wave.TRIANGLE,
            Curve().set(0.0, pitch).exponential(0.055, pitch * 0.4),
            Curve().set(0.0, 0.001).linear(0.004, 0.11).exponential(0.07, 0.001)
        )

        val pingFreq = if (coupled) 1240.0 else 980.0 + rnd.nextDouble() * 80.0
        mixOsc(
            buf, 0.008, 0.11, Wave.SINE,
            constCurve(pingFreq),
            Curve().set(0.008, 0.001).linear(0.016, if (coupled) 0.055 else 0.03).exponential(0.095, 0.001)
        )
        playBuffer(buf)
    }

    fun playInvert() {
        vibratePattern(longArrayOf(14, 20, 14))
        if (muted) return
        val buf = newBuffer(0.16)

        mixNoise(
            buf, 0.0, 0.14, FilterType.BANDPASS,
            Curve().set(0.0, 2200.0).exponential(0.11, 900.0), 1.4,
            Curve().set(0.0, 0.001).linear(0.012, 0.06).exponential(0.12, 0.001)
        )

        for ((idx, freq) in doubleArrayOf(680.0, 1020.0).withIndex()) {
            val t = idx * 0.042
            mixOsc(
                buf, t, t + 0.085, Wave.TRIANGLE,
                Curve().set(t, freq).exponential(t + 0.06, freq * 0.55),
                Curve().set(t, 0.001).linear(t + 0.005, 0.085).exponential(t + 0.075, 0.001)
            )
        }
        playBuffer(buf)
    }

    fun playLocked() {
        vibratePattern(longArrayOf(24, 18, 24))
        if (muted) return
        val buf = newBuffer(0.15)
        mixOsc(
            buf, 0.0, 0.13, Wave.SINE,
            Curve().set(0.0, 135.0).exponential(0.11, 62.0),
            Curve().set(0.0, 0.001).linear(0.008, 0.16).exponential(0.12, 0.001)
        )
        playBuffer(buf)
    }

    fun playFlowSurge(intensity: Float = 0.6f) {
        val now = nowMs()
        if (now - lastFlowSoundAt < 180) return
        lastFlowSoundAt = now
        if (muted) return
        val buf = newBuffer(0.4)
        mixNoise(
            buf, 0.0, 0.38, FilterType.BANDPASS,
            Curve().set(0.0, 420.0).exponential(0.16, 1020.0).exponential(0.34, 520.0), 1.6,
            Curve().set(0.0, 0.001).linear(0.06, minOf(0.095, 0.045 * intensity + 0.02).toDouble()).exponential(0.36, 0.001)
        )
        playBuffer(buf)
    }

    fun playCombo(streak: Int) {
        if (muted) return
        val buf = newBuffer(0.28)
        val base = 523.25 * 1.06.pow(minOf(10, streak).toDouble())
        mixOsc(
            buf, 0.0, 0.26, Wave.SINE,
            Curve().set(0.0, base).exponential(0.12, base * 1.18),
            Curve().set(0.0, 0.001).linear(0.015, 0.048).exponential(0.24, 0.001)
        )
        playBuffer(buf)
    }

    fun playLeakPulse() {
        val now = nowMs()
        if (now - lastLeakSoundAt < 420) return
        lastLeakSoundAt = now
        if (muted) return
        val buf = newBuffer(0.18)
        mixNoise(
            buf, 0.0, 0.16, FilterType.HIGHPASS,
            constCurve(2600.0), 1.0,
            Curve().set(0.0, 0.001).linear(0.02, 0.028).exponential(0.14, 0.001)
        )
        playBuffer(buf)
    }

    fun playAcidSizzle() {
        val now = nowMs()
        if (now - lastAcidSoundAt < 380) return
        lastAcidSoundAt = now
        vibratePattern(longArrayOf(18, 25, 18))
        if (muted) return
        val buf = newBuffer(0.32)
        mixNoise(
            buf, 0.0, 0.30, FilterType.BANDPASS,
            Curve().set(0.0, 3400.0).exponential(0.26, 1600.0), 2.4,
            Curve().set(0.0, 0.001).linear(0.02, 0.068).exponential(0.28, 0.001)
        )
        playBuffer(buf)
    }

    fun playBreachAlarm() {
        vibratePattern(longArrayOf(90, 40, 120, 40, 180))
        if (muted) return
        val buf = newBuffer(0.58)
        for ((idx, freq) in doubleArrayOf(160.0, 120.0).withIndex()) {
            val t = idx * 0.22
            mixOsc(
                buf, t, t + 0.32, Wave.SAWTOOTH,
                Curve().set(t, freq).exponential(t + 0.24, freq * 0.72),
                Curve().set(t, 0.001).linear(t + 0.02, 0.09).exponential(t + 0.3, 0.001)
            )
        }
        filterBuffer(buf, 0.0, 0.58, FilterType.LOWPASS, 480.0, 1.0)
        playBuffer(buf)
    }

    fun playTurbineSpin() {
        vibrateOneShot(16)
        if (muted) return
        val buf = newBuffer(0.4)
        for ((i, freq) in doubleArrayOf(523.25, 659.25, 783.99).withIndex()) {
            val t = i * 0.045
            mixOsc(
                buf, t, t + 0.26, Wave.SINE,
                constCurve(freq),
                Curve().set(t, 0.001).linear(t + 0.015, 0.052).exponential(t + 0.24, 0.001)
            )
        }
        playBuffer(buf)
    }

    fun playDrainSeal(isAmber: Boolean = false) {
        vibratePattern(longArrayOf(15, 25, 20))
        if (muted) return
        val buf = newBuffer(0.46)
        val root = if (isAmber) 392.0 else 440.0
        val freqs = doubleArrayOf(root, root * 1.5)
        for (idx in freqs.indices) {
            val freq = freqs[idx]
            val t = idx * 0.05
            mixOsc(
                buf, t, t + 0.38, if (idx == 0) Wave.TRIANGLE else Wave.SINE,
                constCurve(freq),
                Curve().set(t, 0.001).linear(t + 0.015, 0.068).exponential(t + 0.34, 0.001)
            )
        }
        playBuffer(buf)
    }

    fun playHint() {
        vibrateOneShot(10)
        if (muted) return
        val buf = newBuffer(0.38)
        mixOsc(
            buf, 0.0, 0.36, Wave.SINE,
            Curve().set(0.0, 880.0).exponential(0.14, 1174.66),
            Curve().set(0.0, 0.001).linear(0.018, 0.055).exponential(0.34, 0.001)
        )
        playBuffer(buf)
    }

    fun playVictory(stars: Int) {
        vibratePattern(longArrayOf(20, 30, 20, 30, 45))
        if (muted) return
        val notes = when {
            stars >= 3 -> doubleArrayOf(523.25, 659.25, 783.99, 1046.5, 1318.51)
            stars == 2 -> doubleArrayOf(523.25, 659.25, 783.99, 1046.5)
            else -> doubleArrayOf(440.0, 554.37, 659.25)
        }
        val duration = notes.size * 0.08 + 0.78
        val buf = newBuffer(duration)
        for ((i, freq) in notes.withIndex()) {
            val t = i * 0.08
            val g = Curve().set(t, 0.001).linear(t + 0.016, 0.08).exponential(t + 0.72, 0.001)
            mixOsc(buf, t, t + 0.75, Wave.TRIANGLE, constCurve(freq), g)
            mixOsc(buf, t, t + 0.75, Wave.SINE, constCurve(freq * 2), g)
        }
        playBuffer(buf)
    }
}
