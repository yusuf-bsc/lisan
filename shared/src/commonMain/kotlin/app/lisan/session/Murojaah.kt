package app.lisan.session

import app.lisan.asr.Recognizer
import app.lisan.data.Mushaf
import app.lisan.platform.AudioInput
import app.lisan.platform.CorrectionPlayer
import app.lisan.platform.nowNs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.sqrt

enum class MicState { IDLE, ACTIVE, PAUSED, DENIED }

/** Rolling latency samples for the debug overlay (§8). */
class Metrics {
    private val series = HashMap<String, ArrayDeque<Double>>()
    fun add(name: String, ms: Double) {
        val q = series.getOrPut(name) { ArrayDeque() }
        q.addLast(ms); if (q.size > 300) q.removeFirst()
    }
    fun snapshot(): Map<String, Pair<Double, Double>> = series.toList().associate { (k, q) ->
        val s = q.toList().sorted()
        k to if (s.isEmpty()) (0.0 to 0.0) else (s[s.size / 2] to s[((s.size - 1) * 0.95).toInt()])
    }
    var lastEvent: String = ""
}

class Summary(
    val label: String,
    val wordsRead: Int,
    val errors: List<ErrorRecord>,
    val hints: Int,
    val selfCorrected: Int,
    val score: Int,
    val durationMs: Long,
    val recording: ShortArray,     // 16 kHz session audio, memory only, for "Bacaanmu"
)

/**
 * One murojaah run: mic -> recognizer (inference thread) -> session. The model keeps running while the
 * correction plays; only the session ignores those frames (§5.4).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class Murojaah(
    private val mushaf: Mushaf,
    private val recognizer: Recognizer,
    private val input: AudioInput,
    private val player: CorrectionPlayer,
    val range: IntRange,
    val label: String,
    cfg: SessionConfig,
    private val chunkSamples: Int,
    private val scope: CoroutineScope,
    val metrics: Metrics = Metrics(),
) {
    val session = Session(mushaf, range, recognizer.spec.vocab, recognizer.spec.blank, player, cfg) { e ->
        metrics.lastEvent = e.toString().take(80)
        if (eventLog.size < 5000) eventLog += e
    }
    val ui: StateFlow<SessionUi> = session.uiState
    val mic = MutableStateFlow(MicState.IDLE)
    val level = MutableStateFlow(0f)
    val eventLog = ArrayList<RecitationEvent>()

    private val chunks = Channel<Pair<FloatArray, Long>>(Channel.UNLIMITED)
    private var job: Job? = null
    private var samples = 0L
    private val recording = ArrayList<ShortArray>()
    private var startedNs = 0L

    fun start(): Boolean {
        recognizer.reset()
        player.preload(range.map { mushaf.words[it].audioKey }.take(400))
        samples = 0; startedNs = nowNs()
        val ok = input.start(chunkSamples) { pcm, cap -> chunks.trySend(pcm to cap) }
        if (!ok) { mic.value = MicState.DENIED; return false }
        mic.value = MicState.ACTIVE
        job = scope.launch(Dispatchers.Default.limitedParallelism(1)) {
            val v = recognizer.spec.vocabSize
            for ((pcm, cap) in chunks) {
                recording += ShortArray(pcm.size) { (pcm[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
                var e = 0f; for (x in pcm) e += x * x
                level.value = sqrt(e / pcm.size)
                // shortcut: fixed −45 dBFS speech gate (Note 9 room noise ≈ −70); make it adaptive if real rooms disagree
                val voiced = level.value > 0.0056f
                // graph modes are 160 or 560 ms; a 320 ms tick runs two 160 ms steps
                val step = if (pcm.size == 8960) 8960 else 2560
                for (o in 0 until pcm.size step step) {
                    val t0 = nowNs()
                    val lp = recognizer.push(pcm.copyOfRange(o, o + step))
                    val t1 = nowNs()
                    metrics.add("infer", (t1 - t0) / 1e6)
                    val frames = lp.size / v
                    samples += step
                    val endMs = samples * 1000 / Recognizer.SAMPLE_RATE
                    for (f in 0 until frames) {
                        session.onFrame(lp, f * v, endMs - (frames - 1 - f) * Recognizer.FRAME_MS, cap, voiced)
                    }
                    metrics.add("align", (nowNs() - t1) / 1e6)
                }
                metrics.add("capture→decision", (nowNs() - cap) / 1e6)
                mic.value = if (session.uiState.value.gated) MicState.PAUSED else MicState.ACTIVE
            }
        }
        return true
    }

    fun hint() { session.hint(samples * 1000 / Recognizer.SAMPLE_RATE) }

    fun stop(): Summary {
        input.stop()
        player.stop(30)
        chunks.close()
        job?.cancel()
        mic.value = MicState.IDLE
        val read = maxOf(session.wordsRead, 1)
        val wrong = session.errors.count { it.corrected == null }
        val total = recording.sumOf { it.size }
        val rec = ShortArray(total); var o = 0
        for (c in recording) { c.copyInto(rec, o); o += c.size }
        recording.clear()
        return Summary(label, session.wordsRead, session.errors.toList(), session.hintsUsed.size, session.selfCorrected.size,
            score = (100.0 * (read - wrong) / read).toInt().coerceIn(0, 100), durationMs = (nowNs() - startedNs) / 1_000_000, recording = rec)
    }
}
