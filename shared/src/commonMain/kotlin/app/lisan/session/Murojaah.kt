package app.lisan.session

import app.lisan.asr.Recognizer
import app.lisan.data.Mushaf
import app.lisan.platform.AudioInput
import app.lisan.platform.CorrectionPlayer
import app.lisan.platform.nowNs
import app.lisan.tajwid.TajwidCheck
import app.lisan.tajwid.TajwidModel
import app.lisan.tajwid.TajwidNote
import app.lisan.tajwid.WhisperMel
import app.lisan.tajwid.splitForModel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlin.math.log10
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
    val notes: Map<Int, String> = emptyMap(), // Ketat: makhraj letters per word (not errors)
    val tajwid: List<TajwidNote> = emptyList(), // per-ayah automatic tajwid notes (can be wrong)
    val waqf: Map<Int, String> = emptyMap(),    // waqf / ibtida' notes per word (no sound)
)

/** Local session log for diagnosis (no audio): one JSON line per inference step and per event, pulled over adb. */
interface SessionLog {
    fun line(json: String)
    /** Debug builds: the session audio beside the log, to replay a reading that went wrong (`--es feed`, FeedTest). */
    fun audio(pcm16k: ShortArray) {}
    fun close()
}

/**
 * One murojaah run: mic (80 ms pieces) -> recognizer (inference thread, step size from [Pacer]) -> session.
 * The model keeps running while the correction plays; only the session ignores those frames (§5.4).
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
    private val scope: CoroutineScope,
    private val log: SessionLog? = null,
    val metrics: Metrics = Metrics(),
    private val tajwid: TajwidCheck? = null,
    private val tajwidModel: () -> TajwidModel? = { null }, // loaded on first use, off the inference thread
    private val isHot: () -> Boolean = { false },
    val prompt: Pair<String, String>? = null, // Kuis: what is shown (title, Arabic text) before reading from memory
) {
    val session = Session(mushaf, range, recognizer.spec.vocab, recognizer.spec.blank, player, cfg) { e ->
        metrics.lastEvent = e.toString().take(80)
        if (eventLog.size < 5000) eventLog += e
        log?.line("""{"t":${wallMs()},"ev":"${e.toString().replace("\\", "\\\\").replace("\"", "'")}"}""")
    }
    val ui: StateFlow<SessionUi> = session.uiState
    val mic = MutableStateFlow(MicState.IDLE)
    val level = MutableStateFlow(0f)
    val noiseDb = MutableStateFlow(Float.NaN)
    val eventLog = ArrayList<RecitationEvent>()
    val pacer = Pacer(recognizer.stepCostMs)

    // per-ayah tajwid notes (docs/ADR/0015): after an ayah is read, on its own thread, only while the phone is cool and
    // the listener keeps up; an ayah that meets a hot phone is skipped. Results are logged at stop (one log writer).
    private val tajwidNotes = MutableStateFlow<List<TajwidNote>>(emptyList())
    private val tajwidLines = MutableStateFlow<List<String>>(emptyList())
    private val tajwidThread = Dispatchers.Default.limitedParallelism(1)
    private val queuedMs = MutableStateFlow(0)
    private val whisperMel = WhisperMel()

    init { session.onAyahRead = { vk, a, b -> tajwidAyah(vk, a, b) } }

    private fun tajwidAyah(vk: String, fromMs: Long, toMs: Long) {
        val check = tajwid ?: return
        if (!check.covers(vk)) return
        // word times come from the aligner, which hears a letter ~0.3-0.5 s after it is said: the ayah starts earlier,
        // and its last word "ends" when the next ayah's first letter is heard
        val pcm = audio(fromMs - 700, toMs - 200) ?: return // copied here, on the inference thread that owns it
        scope.launch(tajwidThread) {
            if (isHot()) { tajwidLines.update { it + """{"tajwid":"$vk","skip":"panas"}""" }; return@launch }
            while (queuedMs.value > pacer.stepMs) delay(250) // the listener is behind: it comes first
            val model = tajwidModel() ?: return@launch
            val t0 = nowNs()
            // the model takes at most 30 s: a long ayah is heard in pieces cut at its breath pauses
            val heard = splitForModel(pcm).joinToString("") { r ->
                val piece = pcm.copyOfRange(r.first, r.last + 1)
                val full = whisperMel.frames(piece.size)
                val t = full and 1.inv() // even, as the model was trained
                if (t < 2) return@joinToString ""
                val mel = whisperMel.compute(piece)
                val x = if (t == full) mel else FloatArray(80 * t) { mel[(it / t) * full + it % t] }
                val (lp, frames) = model.run(x, t)
                check.decode(lp, frames)
            }
            val ns = check.notes(vk, heard)
            val ms = (nowNs() - t0) / 1_000_000
            tajwidNotes.update { it + ns }
            tajwidLines.update { it + """{"tajwid":"$vk","ms":$ms,"audio":${pcm.size / 16},"notes":"${ns.joinToString(" ") { "${it.word}:${it.kind}" }}"}""" }
        }
    }

    /** Session audio [fromMs, toMs) from the recording kept for "Bacaanmu". */
    private fun audio(fromMs: Long, toMs: Long): FloatArray? {
        val a = maxOf(0L, fromMs) * 16; val b = minOf(samples, toMs * 16)
        if (b - a < 16 * 500) return null
        val out = FloatArray((b - a).toInt()); var pos = 0L; var o = 0
        for (c in recording) {
            val s = maxOf(a, pos); val e = minOf(b, pos + c.size)
            for (i in s until e) out[o++] = c[(i - pos).toInt()] / 32768f
            pos += c.size; if (pos >= b) break
        }
        return out
    }

    private class Piece(val pcm: FloatArray, val capNs: Long, val voiced: Boolean, val db: Float)
    private val pieces = Channel<Piece>(Channel.UNLIMITED)
    private val noise = NoiseFloor()
    private var job: Job? = null
    private var samples = 0L
    private val recording = ArrayList<ShortArray>()
    private var startedNs = 0L

    private fun wallMs() = (nowNs() - startedNs) / 1_000_000

    fun start(): Boolean {
        recognizer.reset()
        player.preload(range.map { mushaf.words[it].audioKey }.take(400))
        samples = 0; startedNs = nowNs()
        log?.line("""{"t":0,"start":"$label","range":[${range.first},${range.last}],"cost":{${recognizer.stepCostMs.entries.joinToString(",") { (k, v) -> "\"$k\":${v.toInt()}" }}},"step":${pacer.stepMs}}""")
        val ok = input.start(PIECE_MS * 16) { pcm, cap ->
            var e = 0f; for (x in pcm) e += x * x
            val rms = sqrt(e / pcm.size)
            level.value = rms
            val db = 20f * log10(rms + 1e-9f)
            val voiced = noise.update(db)
            noiseDb.value = noise.floorDb
            pieces.trySend(Piece(pcm, cap, voiced, db))
        }
        if (!ok) { mic.value = MicState.DENIED; return false }
        mic.value = MicState.ACTIVE
        job = scope.launch(Dispatchers.Default.limitedParallelism(1)) {
            val v = recognizer.spec.vocabSize
            val blank = recognizer.spec.blank
            val queue = ArrayDeque<Piece>()
            var voicedMs = 0
            // blind watchdog (docs/ADR/0022): the streaming encoder's memory sometimes holds back what it hears (an
            // ayah repeating words just read: 78:5 after 78:4). Blank wins frame after frame while the right letters
            // stay close behind. Then the encoder starts fresh and hears that stretch again.
            val recent = ArrayDeque<Pair<Piece, Long>>() // last pieces with their audio end time (ms)
            var hidden = 0          // frames since the last written letter where blank won but a letter was within HIDDEN_LP
            var sinceLetter = 0L    // audio time of the last frame that wrote a letter
            fun watch(lp: FloatArray, off: Int, t: Long) {
                var am = 0; var letter = -99f
                for (k in 0 until v) if (lp[off + k] > lp[off + am]) am = k
                for (k in 0 until blank) if (lp[off + k] > letter) letter = lp[off + k]
                if (am != blank) { hidden = 0; sinceLetter = t } else if (letter >= HIDDEN_LP) hidden++
            }
            fun rehear() {
                // the speech since the last written letter (from 2 pieces before its first voiced piece: a pause in
                // between is not heard again); it starts up to 6 pieces earlier so the steps are whole (560 ms), and
                // those extra pieces only warm the fresh encoder (their letters were decided)
                val firstVoiced = recent.firstOrNull { it.second > sinceLetter && it.first.voiced }?.second ?: return
                val from = maxOf(sinceLetter - 2 * PIECE_MS, firstVoiced - 3 * PIECE_MS) // pieces ending after this
                val after = recent.count { it.second > from }
                var n = minOf(recent.size, (after + STEP_PIECES - 1) / STEP_PIECES * STEP_PIECES)
                n -= n % STEP_PIECES
                if (n == 0) return
                val ps = recent.toList().takeLast(n)
                val warm = n - minOf(after, n)
                val t0 = nowNs()
                recognizer.resetContext()
                for ((c, chunk) in ps.chunked(STEP_PIECES).withIndex()) {
                    val pcm = FloatArray(chunk.sumOf { it.first.pcm.size }); var o = 0
                    for ((p, _) in chunk) { p.pcm.copyInto(pcm, o); o += p.pcm.size }
                    val lp = recognizer.push(pcm)
                    for (f in 0 until lp.size / v) {
                        if (c * STEP_PIECES + f < warm) continue
                        val (p, t) = chunk[minOf(f, chunk.lastIndex)]
                        session.onFrame(lp, f * v, t, p.capNs, p.voiced) // the stretch again, at its own times
                    }
                }
                hidden = 0; sinceLetter = ps.last().second
                metrics.add("dengar ulang", (nowNs() - t0) / 1e6)
                log?.line("""{"t":${wallMs()},"rehear":${(n - warm) * PIECE_MS},"warm":${warm * PIECE_MS},"cost":${(nowNs() - t0) / 1_000_000}}""")
            }
            while (true) {
                while (true) queue += pieces.tryReceive().getOrNull() ?: break
                pacer.opening = voicedMs < OPENING_VOICED_MS
                val step = pacer.next(queue.size * PIECE_MS)
                if (step == 0) { queue += pieces.receiveCatching().getOrNull() ?: break; continue }
                val take = List(step / PIECE_MS) { queue.removeFirst() }
                voicedMs += take.count { it.voiced } * PIECE_MS
                val pcm = FloatArray(take.sumOf { it.pcm.size })
                var o = 0
                for (p in take) {
                    p.pcm.copyInto(pcm, o); o += p.pcm.size
                    recording += ShortArray(p.pcm.size) { (p.pcm[it].coerceIn(-1f, 1f) * 32767).toInt().toShort() }
                }
                val t0 = nowNs()
                val lp = recognizer.push(pcm)
                val t1 = nowNs()
                val cost = (t1 - t0) / 1e6
                metrics.add("infer", cost)
                val frames = lp.size / v
                samples += pcm.size
                val endMs = samples * 1000 / Recognizer.SAMPLE_RATE
                for (f in 0 until frames) { // one 80 ms frame per piece
                    val p = take[minOf(f, take.lastIndex)]
                    val t = endMs - (frames - 1 - f) * Recognizer.FRAME_MS
                    session.onFrame(lp, f * v, t, p.capNs, p.voiced)
                    watch(lp, f * v, t)
                    recent.addLast(p to t); if (recent.size > REHEAR_MAX_PIECES) recent.removeFirst()
                }
                if (hidden >= HIDDEN_FRAMES) rehear()
                val now = nowNs()
                metrics.add("align", (now - t1) / 1e6)
                val lag = (now - take.last().capNs) / 1e6
                metrics.add("capture→decision", lag)
                while (true) queue += pieces.tryReceive().getOrNull() ?: break
                pacer.done(step, cost, queue.size * PIECE_MS)
                queuedMs.value = queue.size * PIECE_MS
                metrics.add("antrean", queue.size * PIECE_MS.toDouble())
                mic.value = if (session.uiState.value.gated) MicState.PAUSED else MicState.ACTIVE
                log?.line("""{"t":${wallMs()},"a":$endMs,"step":$step,"cost":${cost.toInt()},"lag":${lag.toInt()},"q":${queue.size * PIECE_MS},""" +
                    """"next":${pacer.stepMs},"slow":${(pacer.slow * 100).toInt() / 100.0},"db":${take.maxOf { it.db }.toInt()},""" +
                    """"floor":${noise.floorDb.toInt()},"voiced":${take.count { it.voiced }},"mark":${session.uiState.value.marker - range.first},"read":${session.wordsRead}}""")
            }
        }
        return true
    }

    fun hint() { session.hint(samples * 1000 / Recognizer.SAMPLE_RATE) }

    fun stop(): Summary {
        input.stop()
        player.stop(30)
        pieces.close()
        job?.cancel()
        tajwidLines.value.forEach { log?.line(it) }
        log?.line("""{"t":${wallMs()},"end":true,"read":${session.wordsRead},"errors":${session.errors.size}}""")
        mic.value = MicState.IDLE
        val read = maxOf(session.wordsRead, 1)
        val wrong = session.errors.count { it.corrected == null }
        val total = recording.sumOf { it.size }
        val rec = ShortArray(total); var o = 0
        // pieces are let go as they are copied: a long session (1 juz ~ 2 MB a minute) never sits in memory twice
        for (i in recording.indices) { recording[i].copyInto(rec, o); o += recording[i].size; recording[i] = EMPTY }
        recording.clear()
        log?.audio(rec)
        log?.close()
        return Summary(label, session.wordsRead, session.errors.toList(), session.hintsUsed.size, session.selfCorrected.size,
            score = (100.0 * (read - wrong) / read).toInt().coerceIn(0, 100), durationMs = (nowNs() - startedNs) / 1_000_000, recording = rec,
            notes = session.notes.toMap(), tajwid = tajwidNotes.value, waqf = session.waqfNotes.toMap())
    }
}

private val EMPTY = ShortArray(0)
private const val OPENING_VOICED_MS = 2000 // speech heard with the largest step at the session start (Pacer.opening)
// blind watchdog (docs/ADR/0022): 6 frames (0.5 s) where blank won with a letter >= -5 behind it (a madd's blank
// frames keep letters near -9). Owner's An-Naba 1-16: 2 Salah palsu + 1 jump -> 0; Husary/Qahtani An-Naba 1-8 never
// fired; Husary Al-Baqarah 1-6 fired once (one word Ragu instead of confirmed)
private const val HIDDEN_LP = -5f
private const val HIDDEN_FRAMES = 6
private const val STEP_PIECES = 7           // 560 ms
private const val REHEAR_MAX_PIECES = 63    // ~5 s heard again at most
private const val PIECE_MS = 80 // mic read size = one model frame; inference steps are whole pieces (160, 560, 1120 ms)
