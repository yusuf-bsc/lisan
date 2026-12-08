package app.lisan.asr

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** Platform runtime for the streaming encoder. Keeps the encoder caches between calls. */
interface AcousticModel {
    /** x = encoder input [80][frames] row-major. Returns log-probs [outFrames][vocabSize] row-major. */
    fun step(x: FloatArray, frames: Int): FloatArray
    fun reset()
    fun close()
}

class ModelSpec(configJson: String, basisLe: ByteArray, tokensJson: String) {
    private val cfg = Json.parseToJsonElement(configJson).jsonObject
    private val fe = cfg["frontend"]!!.jsonObject
    val blank = cfg["blank_id"]!!.jsonPrimitive.int
    // the token list ends with "<blk>" at blank_id; the vocab proper is everything before it
    val vocab: List<String> = Json.parseToJsonElement(tokensJson).jsonObject["tokens"]!!.jsonArray.map { it.jsonPrimitive.content }.take(blank)
    val vocabSize = blank + 1
    val priorMean = fe["welford_prior_mean"]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
    val priorVar = fe["welford_prior_var"]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
    val priorCount = fe["welford_prior_count"]!!.jsonPrimitive.int
    val melCacheFrames = cfg["cache_shapes"]!!.jsonObject["pre_encode_mel_cache_frames"]!!.jsonPrimitive.int
    val basis = FloatArray(basisLe.size / 4) { i ->
        val o = i * 4
        Float.fromBits((basisLe[o].toInt() and 0xff) or ((basisLe[o + 1].toInt() and 0xff) shl 8) or
            ((basisLe[o + 2].toInt() and 0xff) shl 16) or (basisLe[o + 3].toInt() shl 24))
    }

    init {
        require(basis.size == Frontend.N_MELS * Frontend.BINS) { "mel basis size ${basis.size}" }
        require(vocab.size == blank) { "vocab ${vocab.size} vs blank $blank" }
    }

    fun frontend() = Frontend(basis, priorMean, priorVar, priorCount, melCacheFrames)
}

/** PCM chunk (16 kHz, 160, 560 or 1120 ms; the size may change between calls) -> log-prob frames (80 ms each). */
class Recognizer(val spec: ModelSpec, private val model: AcousticModel) {
    private val frontend = spec.frontend()

    /**
     * Cost (ms) of one call per step size (ms of audio), measured by the platform at warm-up; Note 9 cold defaults.
     * The Pacer only picks from these keys: 560 ms is the smallest on every phone, because 160 ms steps decide errors
     * worse (A52: Salah palsu 3,9% vs 1,9% on the same recording, docs/STATUS.md).
     */
    var stepCostMs: Map<Int, Double> = mapOf(560 to 129.0, 1120 to 180.0)

    fun reset() { frontend.reset(); model.reset() }

    /** Fresh encoder caches; the frontend (normalization statistics) goes on. For Murojaah's blind watchdog. */
    fun resetContext() = model.reset()

    /** Returns log-probs [outFrames][vocabSize]; outFrames = rows. */
    fun push(pcm: FloatArray): FloatArray {
        val (x, frames) = frontend.encoderInput(pcm)
        return model.step(x, frames)
    }

    companion object {
        const val SAMPLE_RATE = 16000
        const val FRAME_MS = 80
    }
}
