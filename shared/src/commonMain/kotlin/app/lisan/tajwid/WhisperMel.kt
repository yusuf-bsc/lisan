package app.lisan.tajwid

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log10
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin

/**
 * Whisper 80-bin log-mel of a whole clip, as faster-whisper FeatureExtractor(padding=0), which Hisnlabs/tajweed-v2 was
 * trained with (port of the M0 src/ml/mel.ts, without its streaming cache). 16 kHz in, [80 × T] mel-major out.
 */
class WhisperMel {
    private val factors = ArrayList<Int>().also { f -> var m = N_FFT; var p = 4
        while (m > 1) { while (m % p != 0) p = if (p == 4) 2 else p + (if (p == 2) 1 else 2); f += p; m /= p } }
    private val cs = DoubleArray(N_FFT) { cos(-2 * PI * it / N_FFT) }
    private val sn = DoubleArray(N_FFT) { sin(-2 * PI * it / N_FFT) }
    private val hann = DoubleArray(N_FFT) { 0.5 - 0.5 * cos(2 * PI * it / N_FFT) }
    private val frame = DoubleArray(N_FFT); private val re = DoubleArray(N_FFT); private val im = DoubleArray(N_FFT)
    private val tr = DoubleArray(8); private val ti = DoubleArray(8)
    private val filters: List<Pair<Int, DoubleArray>> = run { // Slaney mel filters: first bin + weights
        fun melToHz(m: Double) = if (m < 15) 200.0 / 3 * m else 1000 * exp(ln(6.4) / 27 * (m - 15))
        val f = DoubleArray(N_MELS + 2) { melToHz(45.245640471924965 * it / (N_MELS + 1)) }
        List(N_MELS) { i ->
            val enorm = 2 / (f[i + 2] - f[i]); val w = ArrayList<Double>(); var start = -1
            for (b in 0 until N_BINS) {
                val hz = b * 16000.0 / N_FFT
                val v = max(0.0, min((hz - f[i]) / (f[i + 1] - f[i]), (f[i + 2] - hz) / (f[i + 2] - f[i + 1])))
                if (v > 0) { if (start < 0) start = b; w += v * enorm } else if (start >= 0) break
            }
            max(start, 0) to w.toDoubleArray()
        }
    }

    /** Frames for [samples] samples: floor(samples / 160). */
    fun frames(samples: Int) = samples / HOP

    /** [80 × T] mel-major, T = frames(x.size) (x must be longer than 200 samples). */
    fun compute(x: FloatArray): FloatArray {
        val l = x.size; val t = frames(l)
        val mel = FloatArray(N_MELS * t)
        fun at(i: Int) = x[if (i < 0) -i else if (i >= l) 2 * (l - 1) - i else i].toDouble() // numpy 'reflect'
        for (f in 0 until t) {
            val s0 = f * HOP - N_FFT / 2
            for (n in 0 until N_FFT) frame[n] = at(s0 + n) * hann[n]
            rec(0, 1, N_FFT, 0, 0)
            for (m in 0 until N_MELS) {
                val (start, w) = filters[m]; var acc = 0.0
                for (j in w.indices) { val b = start + j; acc += w[j] * (re[b] * re[b] + im[b] * im[b]) }
                mel[m * t + f] = log10(max(acc, 1e-10)).toFloat()
            }
        }
        val floor = (mel.maxOrNull() ?: 0f) - 8
        for (i in mel.indices) mel[i] = (max(mel[i], floor) + 4) / 4
        return mel
    }

    // mixed-radix decimation in time over 400 = 4·4·5·5: X[k + m·q] = Σ_r W^{r(k+m·q)} · FFT_m(x[r::p])[k]
    private fun rec(off: Int, stride: Int, n: Int, o: Int, fi: Int) {
        if (n == 1) { re[o] = frame[off]; im[o] = 0.0; return }
        val p = factors[fi]; val m = n / p; val scale = N_FFT / n
        for (r in 0 until p) rec(off + r * stride, stride * p, m, o + r * m, fi + 1)
        for (k in 0 until m) {
            for (r in 0 until p) { tr[r] = re[o + r * m + k]; ti[r] = im[o + r * m + k] }
            for (q in 0 until p) {
                var sr = 0.0; var si = 0.0
                for (r in 0 until p) {
                    val e = (r * (k + m * q)) % n * scale
                    sr += tr[r] * cs[e] - ti[r] * sn[e]; si += tr[r] * sn[e] + ti[r] * cs[e]
                }
                re[o + q * m + k] = sr; im[o + q * m + k] = si
            }
        }
    }

    companion object {
        const val N_FFT = 400 // Whisper's filters are defined on 201 bins: no zero-padding to 512
        const val HOP = 160
        const val N_BINS = N_FFT / 2 + 1
        const val N_MELS = 80
    }
}
