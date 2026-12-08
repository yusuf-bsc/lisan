package app.lisan.asr

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Streaming log-mel + causal Welford normalization for the cache-aware FastConformer
 * (contract in docs/ADR/0003-runtime-native.md, reference tools/stream_ref.py).
 */
class Frontend(
    private val basis: FloatArray,          // [80 * 257] row-major
    private val priorMean: FloatArray,
    private val priorVar: FloatArray,
    private val priorCount: Int = 50,
    private val melCacheFrames: Int = 9,
) {
    private val window = FloatArray(N_FFT).also {
        for (n in 0 until WIN) it[56 + n] = (0.5 - 0.5 * cos(2 * PI * n / (WIN - 1))).toFloat()
    }
    private val cosT = FloatArray(N_FFT / 2) { cos(-2 * PI * it / N_FFT).toFloat() }
    private val sinT = FloatArray(N_FFT / 2) { sin(-2 * PI * it / N_FFT).toFloat() }
    private val re = FloatArray(N_FFT)
    private val im = FloatArray(N_FFT)
    private val power = FloatArray(BINS)

    private var buf = FloatArray(0)
    private var prev = 0f
    private var started = false
    private val n = DoubleArray(N_MELS)
    private val mean = DoubleArray(N_MELS)
    private val m2 = DoubleArray(N_MELS)
    private var melCache = FloatArray(N_MELS * melCacheFrames)

    init { reset() }

    fun reset() {
        buf = FloatArray(N_FFT / 2) // center=True: 256 zeros before t=0
        prev = 0f; started = false
        for (m in 0 until N_MELS) {
            n[m] = priorCount.toDouble(); mean[m] = priorMean[m].toDouble(); m2[m] = priorVar[m] * (priorCount - 1.0)
        }
        melCache = FloatArray(N_MELS * melCacheFrames)
    }

    /** New normalized mel frames for [pcm] as [80][T] row-major, T = returned frame count. */
    fun mel(pcm: FloatArray): Pair<FloatArray, Int> {
        val b = FloatArray(buf.size + pcm.size)
        buf.copyInto(b)
        for (i in pcm.indices) {
            b[buf.size + i] = if (i == 0 && !started) pcm[0] else pcm[i] - PREEMPH * (if (i == 0) prev else pcm[i - 1])
        }
        if (pcm.isNotEmpty()) { prev = pcm.last(); started = true }
        val frames = if (b.size < N_FFT) 0 else 1 + (b.size - N_FFT) / HOP
        val out = FloatArray(N_MELS * frames)
        val col = FloatArray(N_MELS)
        for (t in 0 until frames) {
            for (i in 0 until N_FFT) { re[i] = b[t * HOP + i] * window[i]; im[i] = 0f }
            fft()
            for (k in 0 until BINS) power[k] = re[k] * re[k] + im[k] * im[k]
            var silent = true
            for (m in 0 until N_MELS) {
                var e = 0.0
                val o = m * BINS
                for (k in 0 until BINS) { val w = basis[o + k]; if (w != 0f) e += w * power[k] }
                col[m] = ln(e + LOG_GUARD).toFloat()
                if (e >= LOG_GUARD) silent = false
            }
            for (m in 0 until N_MELS) {
                val x = col[m].toDouble()
                // digital silence (the mic's first ~1-1.5 s on Note 9/A52 is exact zeros) stays out of the running
                // statistics: 0.5 s of prior against 1.5 s of log(guard) dragged the mean down, and the first word
                // was heard far too loud (عَمَّ as أَ), docs/ADR/0021
                if (!silent) {
                    n[m] += 1.0
                    val d = x - mean[m]
                    mean[m] += d / n[m]
                    m2[m] += d * (x - mean[m])
                }
                val std = sqrt(max(m2[m] / (n[m] - 1.0), 1e-10)) + 1e-5
                out[m * frames + t] = ((x - mean[m]) / std).toFloat()
            }
        }
        buf = b.copyOfRange(frames * HOP, b.size)
        return out to frames
    }

    /** Encoder input [80][9 + T]: cached frames from the previous chunk followed by the new ones. */
    fun encoderInput(pcm: FloatArray): Pair<FloatArray, Int> {
        val (new, t) = mel(pcm)
        val c = melCacheFrames
        val total = c + t
        val x = FloatArray(N_MELS * total)
        for (m in 0 until N_MELS) {
            melCache.copyInto(x, m * total, m * c, m * c + c)
            new.copyInto(x, m * total + c, m * t, m * t + t)
        }
        for (m in 0 until N_MELS) x.copyInto(melCache, m * c, m * total + total - c, m * total + total)
        return x to total
    }

    private fun fft() {
        var j = 0
        for (i in 1 until N_FFT) {
            var bit = N_FFT shr 1
            while (j and bit != 0) { j = j xor bit; bit = bit shr 1 }
            j = j xor bit
            if (i < j) { var tmp = re[i]; re[i] = re[j]; re[j] = tmp; tmp = im[i]; im[i] = im[j]; im[j] = tmp }
        }
        var len = 2
        while (len <= N_FFT) {
            val step = N_FFT / len
            for (s in 0 until N_FFT step len) for (k in 0 until len / 2) {
                val wr = cosT[k * step]; val wi = sinT[k * step]
                val a = s + k; val b = a + len / 2
                val xr = re[b] * wr - im[b] * wi; val xi = re[b] * wi + im[b] * wr
                re[b] = re[a] - xr; im[b] = im[a] - xi; re[a] += xr; im[a] += xi
            }
            len = len shl 1
        }
    }

    companion object {
        const val N_MELS = 80
        const val N_FFT = 512
        const val BINS = 257
        const val WIN = 400
        const val HOP = 160
        const val PREEMPH = 0.97f
        const val LOG_GUARD = 5.960464477539063e-08
    }
}
