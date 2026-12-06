package app.lisan.session

import app.lisan.align.AlignConfig
import app.lisan.align.Aligner
import app.lisan.align.PositionFinder
import app.lisan.align.similarAyah
import app.lisan.data.Mushaf
import app.lisan.platform.CorrectionPlayer
import app.lisan.platform.nowNs
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class SessionConfig(
    val strict: Boolean = true,
    val correction: CorrectionMode = CorrectionMode.LANGSUNG,
    val volume: Float = 0.8f,
    // token goodness = log p expected − log p best (0 is clean). Salah uses the mean token goodness (Aligner.Seg.score),
    // Ragu the worst token (more sensitive, never plays a sound). Tuned by HarnessTest (§8, docs/STATUS.md).
    val okScore: Float = -3f,
    val suspectScore: Float = -6f,
    val errorScore: Float = -6f,
    val confirmDelayFrames: Int = 2,
    val gateTailMs: Int = 200,
    val stallMs: Int = 3000,
    val lostFrames: Int = 15,
    val pauseFrames: Int = 14,     // blank run that counts as a breath pause (§5.5); shorter holds also normal reading
    val holdMaxFrames: Int = 40,   // speech frames after a pause before held decisions are released anyway
    val earlyTokens: Int = 2,      // early Salah: letters heard since the last confirmed word that fit no nearby word
    val align: AlignConfig = AlignConfig(strict = strict),
)

class ErrorRecord(val word: Int, val kind: String, val heard: String?, val startMs: Long, val endMs: Long) {
    var corrected: String? = null // "self" | "listen"
}

data class Banner(val fromWord: Int, val toWord: Int, val mutasyabihat: Boolean)

data class SessionUi(
    val states: List<WordState>,
    val hintLevel: Map<Int, Int>,
    val heard: Map<Int, String>,
    val errorKind: Map<Int, ErrorKind>,
    val marker: Int,
    val gated: Boolean,
    val correctingWord: Int,
    val banner: Banner?,
    val toast: String?,
    val repeating: Boolean,
)

/**
 * Turns aligner snapshots into §5.7 events and word states: Ragu/Salah, skips, repeats (§5.5), self-correction,
 * voice correction with mic gating (§5.4), hints (§5.6) and position jumps. Not thread-safe: one inference thread.
 */
class Session(
    private val mushaf: Mushaf,
    private val range: IntRange,              // word indices into mushaf.words
    private val vocab: List<String>,
    private val blank: Int,
    private val player: CorrectionPlayer?,
    cfg: SessionConfig = SessionConfig(),
    private val onEvent: (RecitationEvent) -> Unit = {},
) {
    var cfg = cfg; set(v) { field = v; aligner.cfg = v.align }
    private val words = mushaf.words
    private val base = range.first
    private val ayahStartAbs = IntArray(words.size).also { a ->
        for (i in words.indices) a[i] = if (i > 0 && words[i - 1].verseKey == words[i].verseKey) a[i - 1] else i
    }
    private val aligner = Aligner(
        tokens = range.map { words[it].tokens }, ayahStart = IntArray(range.count()) { maxOf(0, ayahStartAbs[base + it] - base) },
        blank = blank, vocab = vocab, cfg = cfg.align,
    )
    private val finder = PositionFinder(range.map { words[it].tokens })

    val states = Array(words.size) { WordState.HIDDEN }
    private val hintLevel = HashMap<Int, Int>()
    private val heard = HashMap<Int, String>()
    private val errorKind = HashMap<Int, ErrorKind>()
    val errors = ArrayList<ErrorRecord>()
    val hintsUsed = HashSet<Int>()
    val selfCorrected = HashSet<Int>()
    private val confirmed = HashSet<Int>()
    private var lastConfirmFrame = 0
    private val processed = HashSet<Aligner.Seg>()
    private val frameMs = ArrayList<Long>()

    private var lastWord = base - 1        // last word decided on the path (absolute index)
    private var maxReached = base - 1      // furthest word ever decided: re-reads up to here are repeats
    private var marker = -1
    private var pendingBack: Aligner.Seg? = null
    private var pendingBackWords = 0
    private var repeating = false
    private var repeatFrom = -1
    private var banner: Banner? = null
    private var toast: String? = null
    private var toastUntil = 0L

    // correction playback
    private var correctingWord = -1
    private var correctingPrev = WordState.ERROR
    private var playStartNs = Long.MAX_VALUE
    private var gateEndNs = Long.MIN_VALUE
    private var playedTokens = emptySet<Int>()
    private var bargeIn = 0
    private var awaitingRepeat = -1
    private val queued = ArrayList<Int>()
    private var stallLevel = 0
    private var silentSinceMs = -1L
    private var lastVoicedMs = -1L

    // §5.5: after a breath pause, Salah/skip marks and jump corrections wait until the reading is back on track
    // (2 good words past everything held), so a repeat (waqf then ibtida') settles before anything sounds.
    private class Held(val w: Int, val kind: ErrorKind?, val heard: String, val startMs: Long, val endMs: Long) // kind null = skipped
    private var holding = false
    private var holdFrom = -1
    private var holdGood = 0
    private var holdFrames = 0
    private val held = ArrayList<Held>()
    private val heldOk = HashSet<Int>()   // held words confirmed good afterwards

    private val _ui = MutableStateFlow(ui())
    val uiState: StateFlow<SessionUi> = _ui

    private fun id(w: Int) = words[w].id

    private fun emit(e: RecitationEvent) = onEvent(e)

    /**
     * One 80 ms log-prob frame. [tMs] = audio time of the frame end, [capturedNs] = its capture time, [voiced] = the
     * mic heard speech around it (the model can emit only blanks for a repeated stretch, so blanks alone are not silence).
     */
    fun onFrame(lp: FloatArray, off: Int, tMs: Long, capturedNs: Long, voiced: Boolean = false) {
        if (gatedAt(capturedNs)) { bargeInCheck(lp, off); publish(); return }
        frameMs += tMs
        if (voiced) lastVoicedMs = tMs
        val snap = aligner.step(lp, off)
        val f = snap.frame
        if (snap.blankRun >= cfg.pauseFrames && lastWord >= base && !holding) {
            holding = true; holdFrom = maxReached; holdGood = 0; holdFrames = 0
        }
        if (holding && snap.blankRun < cfg.pauseFrames && ++holdFrames > cfg.holdMaxFrames) release(tMs)

        // 1. trail: decisions with enough right context
        val fresh = ArrayList<Aligner.Seg>()
        var s = snap.trail; var depth = 0
        while (s != null && s !in processed && depth < 60) { fresh += s; s = s.prev; depth++ }
        for (seg in fresh.asReversed()) {
            if (seg.end > f - cfg.confirmDelayFrames && seg.kind != Aligner.Kind.BACK) break
            processed += seg
            decide(seg, tMs)
        }

        // 2. the word being read right now: early confirm / Ragu
        if (snap.word >= 0 && !snap.inFiller) {
            val w = base + snap.word
            if (snap.tokensDone > 0) marker = w
            val firstTime = w > maxReached
            if (snap.tokensDone == snap.tokensTotal && snap.runningScore >= cfg.okScore) confirmGood(w, tMs)
            else if (firstTime && snap.runningWorst < cfg.suspectScore && states[w] in setOf(WordState.HIDDEN, WordState.HINTED)) {
                states[w] = WordState.SUSPECT
                emit(RecitationEvent.WordSuspect(id(w), snap.runningWorst, tMs))
            }
        } else if (snap.inFiller && snap.fillerFrames >= 3) {
            val w = base + snap.word
            if (w > maxReached && w <= range.last && states[w] in setOf(WordState.HIDDEN, WordState.HINTED)) {
                states[w] = WordState.SUSPECT
                emit(RecitationEvent.WordSuspect(id(w), -99f, tMs))
            }
        }
        earlySalah(f, tMs)

        // 3. lost: far jump or start elsewhere
        if (snap.inFiller && snap.fillerFrames >= cfg.lostFrames || snap.word < 0 && f >= cfg.lostFrames && snap.blankRun < 3) {
            val hit = finder.find(aligner.heard(f - 30, f))
            if (hit != null) {
                val to = base + hit.word
                val expected = lastWord + 1
                if (to !in expected - 8..expected + 3) jump(expected, to, tMs)
            }
        }

        // 4. silence: Di akhir ayat corrections, stalls
        val silentMs = if (lastVoicedMs < 0) snap.blankRun * 80L else minOf(snap.blankRun * 80L, tMs - lastVoicedMs)
        if (snap.blankRun == 1) silentSinceMs = tMs
        if (queued.isNotEmpty() && silentMs >= 400 && isAyahEnd(lastWord)) { correct(queued.toList(), queued.first(), tMs); queued.clear() }
        val next = lastWord + 1
        if (next in range && !repeating && ayahStartAbs[next] != next && lastWord >= base && silentMs >= cfg.stallMs * (stallLevel + 1) && stallLevel < 3) {
            hint(tMs)
        }
        if (toast != null && nowNs() > toastUntil) toast = null
        publish()
    }

    /**
     * Mid-word Salah (§5.4): the reciter is clearly saying something else in place of the next word, so do not wait
     * for the word after it. Path-independent: with peaky CTC the best path idles in the previous word's blank.
     */
    private fun earlySalah(f: Int, tMs: Long) {
        val w = (confirmed.maxOrNull() ?: return) + 1
        if (w > range.last || w <= maxReached || states[w] !in setOf(WordState.HIDDEN, WordState.HINTED, WordState.SUSPECT) || holding) return
        val heardIds = aligner.heard(lastConfirmFrame + 1, f)
        if (heardIds.size < cfg.earlyTokens) return
        // letters of the next 3 words and of the repeat targets behind (a repeat is not a substitution, §5.5)
        val near = (maxOf(base, w - cfg.align.repeatBack)..minOf(w + 2, range.last)).flatMap { words[it].tokens.toList() }
            .joinToString("") { skeleton(vocab[it]) }
        if (heardIds.count { skeleton(vocab[it]).let { k -> k.isNotEmpty() && k !in near } } >= cfg.earlyTokens)
            wrong(w, ErrorKind.SUBSTITUTION, text(heardIds), frameMs.getOrElse(lastConfirmFrame + 1) { tMs } - 80, tMs, tMs)
    }

    private fun isAyahEnd(w: Int) = w >= 0 && (w + 1 >= words.size || words[w + 1].verseKey != words[w].verseKey)

    private fun decide(seg: Aligner.Seg, tMs: Long) {
        val w = base + seg.word
        when (seg.kind) {
            Aligner.Kind.BACK -> { // repeat candidate; becomes a repeat once 2 words after it are read
                lastWord = w - 1
                pendingBack = seg; pendingBackWords = 0
                return
            }
            Aligner.Kind.CUT -> return
            Aligner.Kind.INSERT -> { // extra speech before word w: w itself is still to come
                val txt = text(aligner.heard(seg.start, seg.end))
                if (w > base && w > maxReached && txt.isNotBlank()) emit(RecitationEvent.WordInserted(id(w - 1), txt, tMs))
                return
            }
            else -> {}
        }
        if (w <= lastWord) return // path revision of an already-decided word, not a re-read
        lastWord = w
        val reRead = w <= maxReached
        maxReached = maxOf(maxReached, w)
        val startMs = frameMs.getOrElse(seg.start) { tMs } - 80
        val endMs = frameMs.getOrElse(seg.end) { tMs }
        val heardTxt = text(aligner.heard(seg.start, seg.end))

        if (seg.kind == Aligner.Kind.WORD || seg.kind == Aligner.Kind.SUBST) pendingBack?.let { b ->
            pendingBackWords++
            val from = base + b.from
            if (pendingBackWords >= minOf(2, from - (base + b.word) + 1)) {
                repeating = true; repeatFrom = maxOf(repeatFrom, from)
                emit(RecitationEvent.RepeatStarted(id(from), id(base + b.word), tMs))
                pendingBack = null
            }
        }
        if (repeating && w > repeatFrom) { repeating = false; emit(RecitationEvent.RepeatEnded(id(w), tMs)); repeatFrom = -1 }

        when (seg.kind) {
            Aligner.Kind.WORD -> when {
                seg.score >= cfg.okScore -> {
                    confirmGood(w, tMs)
                    if (!reRead && seg.worst < cfg.suspectScore && states[w] == WordState.REVEALED) { // Ragu: one doubtful token
                        states[w] = WordState.SUSPECT; emit(RecitationEvent.WordSuspect(id(w), seg.worst, tMs))
                    }
                }
                reRead -> {} // repeats never add marks (§5.5)
                seg.score >= cfg.errorScore -> if (states[w] != WordState.SUSPECT) {
                    states[w] = WordState.SUSPECT; emit(RecitationEvent.WordSuspect(id(w), seg.score, tMs))
                }
                else -> wrong(w, if (skeleton(heardTxt) == skeleton(words[w].norm)) ErrorKind.HARAKAT else ErrorKind.SUBSTITUTION, heardTxt, startMs, endMs, tMs)
            }
            Aligner.Kind.SUBST -> if (!reRead) wrong(w, ErrorKind.SUBSTITUTION, heardTxt, startMs, endMs, tMs)
            Aligner.Kind.SKIP -> if (!reRead) {
                if (holding && w > holdFrom) { held += Held(w, null, "", startMs, endMs); heldOk -= w; states[w] = WordState.SUSPECT; return }
                states[w] = WordState.SKIPPED
                errors += ErrorRecord(w, "skipped", null, startMs, endMs)
                emit(RecitationEvent.WordSkipped(id(w), tMs))
                requestCorrection(w, tMs)
            }
            else -> {}
        }
    }

    private fun wrong(w: Int, kind: ErrorKind, heardTxt: String, startMs: Long, endMs: Long, tMs: Long) {
        if (states[w] == WordState.ERROR) return
        if (holding && w > holdFrom) { held += Held(w, kind, heardTxt, startMs, endMs); heldOk -= w; states[w] = WordState.SUSPECT; return }
        states[w] = WordState.ERROR
        heard[w] = heardTxt; errorKind[w] = kind
        errors += ErrorRecord(w, kind.name.lowercase(), heardTxt, startMs, endMs)
        emit(RecitationEvent.WordError(id(w), kind, heardTxt.ifBlank { null }, tMs))
        requestCorrection(w, tMs)
    }

    private fun confirmGood(w: Int, tMs: Long) {
        val st = states[w]
        if (w in confirmed && st !in setOf(WordState.ERROR, WordState.SKIPPED, WordState.SUSPECT)) return
        confirmed += w
        lastConfirmFrame = frameMs.size - 1
        when {
            w == awaitingRepeat -> {
                states[w] = WordState.CORRECTED_AFTER_LISTEN; awaitingRepeat = -1
                errors.lastOrNull { it.word == w }?.corrected = "listen"
                emit(RecitationEvent.RepeatedAfterCorrection(id(w), tMs))
            }
            st == WordState.ERROR || st == WordState.SKIPPED -> {
                states[w] = WordState.SELF_CORRECTED; selfCorrected += w
                errors.lastOrNull { it.word == w }?.corrected = "self"
                showToast("Bagus, sudah dibenarkan")
                emit(RecitationEvent.SelfCorrected(id(w), tMs))
            }
            else -> {
                states[w] = WordState.REVEALED
                emit(RecitationEvent.WordConfirmed(id(w), tMs))
            }
        }
        stallLevel = 0
        if (awaitingRepeat in 0 until w) awaitingRepeat = -1 // reading on without repeating: never replay (§5.4)
        if (holding) heldOk += w
        if (holding && w > holdFrom && w > (held.maxOfOrNull { it.w } ?: -1) && ++holdGood >= 2) release(tMs)
    }

    /** End of a hold: marks that the settled path did not overturn are emitted now. */
    private fun release(tMs: Long) {
        holding = false
        val hs = held.toList(); held.clear()
        val ok = heldOk.toSet(); heldOk.clear()
        for (h in hs) {
            if (h.w in ok) continue // read correctly after all (repeat, path revision)
            if (h.kind != null) wrong(h.w, h.kind, h.heard, h.startMs, h.endMs, tMs)
            else {
                states[h.w] = WordState.SKIPPED
                errors += ErrorRecord(h.w, "skipped", null, h.startMs, h.endMs)
                emit(RecitationEvent.WordSkipped(id(h.w), tMs))
                requestCorrection(h.w, tMs)
            }
        }
    }

    // ---- voice correction (§5.4) ----

    private fun requestCorrection(w: Int, tMs: Long) {
        when (cfg.correction) {
            CorrectionMode.MATI -> {}
            CorrectionMode.AKHIR_AYAT -> queued += w
            CorrectionMode.LANGSUNG -> correct(listOf(w), w, tMs)
        }
    }

    private fun correct(ws: List<Int>, mark: Int, tMs: Long) {
        val p = player ?: return
        if (correctingWord >= 0) return
        val keys = ws.map { words[it].audioKey }
        correctingPrev = states[mark]
        correctingWord = mark
        states[mark] = WordState.CORRECTING
        playedTokens = ws.flatMap { words[it].tokens.toList() }.toSet()
        bargeIn = 0
        playStartNs = nowNs()
        gateEndNs = Long.MAX_VALUE
        val ok = p.play(keys, cfg.volume) { endNs ->
            gateEndNs = endNs + cfg.gateTailMs * 1_000_000L
            if (states[mark] == WordState.CORRECTING) states[mark] = correctingPrev
            awaitingRepeat = mark
            correctingWord = -1
        }
        if (!ok) { states[mark] = correctingPrev; correctingWord = -1; gateEndNs = Long.MIN_VALUE; return }
        emit(RecitationEvent.CorrectionPlayed(id(mark), tMs, tMs))
    }

    private fun gatedAt(capturedNs: Long) = capturedNs >= playStartNs && capturedNs <= gateEndNs

    /** User keeps reading over the correction: stop it with a 30 ms fade (§5.4). */
    private fun bargeInCheck(lp: FloatArray, off: Int) {
        var am = 0
        for (k in 0..blank) if (lp[off + k] > lp[off + am]) am = k
        if (am != blank && am !in playedTokens && ++bargeIn >= 2 && player?.playing == true) player.stop(30)
    }

    // ---- hints (§5.6) ----

    /** Silence > 3 s mid-ayah, or the Petunjuk button. */
    fun hint(tMs: Long) {
        val next = lastWord + 1
        if (next !in range || stallLevel >= 3) return
        stallLevel++
        hintsUsed += next
        when (stallLevel) {
            1 -> { states[next] = WordState.HINTED; hintLevel[next] = 1 }
            2 -> { states[next] = WordState.HINTED; hintLevel[next] = 2; correctSilently(next) }
            3 -> { var w = next; while (w in range && words[w].verseKey == words[next].verseKey) { states[w] = WordState.HINTED; hintLevel[w] = 3; w++ } }
        }
        emit(RecitationEvent.Stall(id(next), stallLevel, tMs))
        publish()
    }

    private fun correctSilently(w: Int) {
        val p = player ?: return
        playStartNs = nowNs(); gateEndNs = Long.MAX_VALUE
        playedTokens = words[w].tokens.toSet()
        if (!p.play(listOf(words[w].audioKey), cfg.volume) { gateEndNs = it + cfg.gateTailMs * 1_000_000L }) gateEndNs = Long.MIN_VALUE
    }

    // ---- position (§5.3) ----

    private fun jump(expected: Int, to: Int, tMs: Long) {
        val atStart = lastWord < base
        aligner.reset(to + 1 - base, keepFurthest = true)
        lastWord = to; maxReached = maxOf(maxReached, to)
        val mut = !atStart && expected in range && similarAyah(ayahText(expected), ayahText(to))
        emit(RecitationEvent.PositionJump(id(expected.coerceIn(range)), id(to), mut, tMs))
        if (!atStart) {
            banner = Banner(expected, to, mut)
            val ws = (expected until minOf(expected + 3, range.last + 1)).filter { words[it].verseKey == words[expected].verseKey }
            if (cfg.correction == CorrectionMode.LANGSUNG && ws.isNotEmpty() && !holding) correct(ws, expected, tMs)
        }
    }

    /** Banner "Kembali": continue from where the reciter should be. */
    fun backToExpected() {
        val b = banner ?: return
        aligner.reset(b.fromWord - base, keepFurthest = true)
        lastWord = b.fromWord - 1
        banner = null
        publish()
    }

    fun dismissBanner() { banner = null; publish() }

    private fun ayahText(w: Int) = words.filter { it.verseKey == words[w].verseKey }.joinToString(" ") { it.norm }

    private fun text(ids: IntArray) = ids.joinToString("") { vocab[it] }.replace('▁', ' ').trim()

    private fun skeleton(s: String) = s.filter { it !in Aligner.HARAKAT && it != ' ' }

    private fun showToast(t: String) { toast = t; toastUntil = nowNs() + 2_500_000_000L }

    private fun ui() = SessionUi(
        states.toList(), HashMap(hintLevel), HashMap(heard), HashMap(errorKind), marker,
        gated = correctingWord >= 0 || nowNs() < gateEndNs, correctingWord = correctingWord, banner = banner,
        toast = toast, repeating = repeating,
    )

    private fun publish() { _ui.value = ui() }

    val wordsRead get() = maxReached - base + 1
}
