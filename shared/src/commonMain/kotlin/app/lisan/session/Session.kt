package app.lisan.session

import app.lisan.align.AlignConfig
import app.lisan.align.AyahSpotter
import app.lisan.align.Skeleton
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
    // letter goodness = log p token − log p best (0 is clean). Salah uses the mean over the word's letters
    // (Aligner.Seg.score), Ragu the worst token run (never plays a sound). Both modes match letters close in makhraj
    // as one (Lancar: the Indonesian/South-East Asian accent is fine); Ketat notes them as Ragu with the letter, and
    // its Ragu is stricter. Harakat decide nothing. The app takes these from files/logat.json (docs/ADR/0014).
    val okScore: Float = -1.25f,
    val suspectScore: Float = if (strict) -4f else -6f,
    val errorScore: Float = -2.5f,
    val confirmDelayFrames: Int = 2,
    val openLetters: Int = 2,      // optimistic reveal: a word is shown once this many of its first letters fit cleanly
    val openScore: Float = -0.5f,  // ... (mean letter goodness; one letter passed is below it), taken back if wrong after all
    val gateTailMs: Int = 200,
    val stallMs: Int = 3000,       // silence mid-ayah before hint 1 (then 2x, 3x)
    val ayahStallMs: Int = 4000,   // silence at an ayah end before hint 1, then +2 s hint 2, +3 s hint 3
    val ayahStuckMs: Int = 3000,   // ... or speech there without entering the next ayah (repeating, mumbling)
    val ayahRepeats: Int = 2,      // ... or this many repeats of the ayah's last words
    val finishMs: Int = 1500,      // silence after the last word of the range before the session ends
    val hints: Boolean = true,     // false in Mode Baca: the text is on screen
    val lostFrames: Int = 15,
    val pauseFrames: Int = 14,     // blank run that counts as a breath pause (§5.5); shorter holds also normal reading
    val holdMaxFrames: Int = 40,   // speech frames after a pause before held decisions are released anyway
    // ... or this many once a new word past the held ones was read (back on track): a mark after a breath pause
    // shows <= ~2.5 s after the reading goes on (model lag + step wait included), docs/ADR/0019
    val holdSoftFrames: Int = 20,
    val earlyTokens: Int = 2,      // early Salah: letters heard since the last confirmed word that fit no nearby word
    val jumpForeign: Int = 1,      // position jump: foreign letters (exact) that open the spotter decision
    val jumpMargin: Float = 3f,    // ... lead of the new ayah over every other candidate (log-prob)
    val jumpLetters: Int = 5,      // ... letters of it already matched
    val jumpWords: Int = 1,        // ... words of it already completed (one word alone may be a substituted word)
    // voice correction only on strong evidence (the red mark uses errorScore / earlyTokens)
    val soundScore: Float = -7f,   // mean letter goodness of a wrong word (sounding at the red mark only added false sounds, ADR 0013)
    val soundForeign: Int = 2,     // foreign letters for an early Salah
    val soundSubst: Boolean = true, // the expected word not matched at all (filler path)
    val soundSkip: Boolean = true,  // a skipped word
    val align: AlignConfig = AlignConfig(lenient = true),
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
    val finished: Boolean = false, // last word of the range read, then silence: show the summary
    val notes: Map<Int, String> = emptyMap(), // Ketat: makhraj letters per word (Ragu, no sound)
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
        letters = range.map { words[it].letters }, ayahStart = IntArray(range.count()) { maxOf(0, ayahStartAbs[base + it] - base) },
        blank = blank, vocab = vocab, cfg = cfg.align,
        // isti'adzah and basmalah before the first word are not part of the range (except Al-Fatihah, where the
        // basmalah is its first ayah): optional, never judged
        intro = if (words[range.first].verseKey == "1:1") listOf(ISTIADZAH) else listOf(ISTIADZAH, BASMALAH),
    )
    // the finders match what the model emits, so they use its own spelling where known
    private val finder = PositionFinder(range.map { words[it].tokens2 ?: words[it].tokens })
    private val spotter = AyahSpotter(range.map { words[it].letters }, range.filter { ayahStartAbs[it] == it }.map { it - base }, blank, vocab)
    private var spotting = true // the spotter runs from the last confirmed word (and from the session start)

    val states = Array(words.size) { WordState.HIDDEN }
    private val hintLevel = HashMap<Int, Int>()
    private val heard = HashMap<Int, String>()
    private val errorKind = HashMap<Int, ErrorKind>()
    val errors = ArrayList<ErrorRecord>()
    val notes = LinkedHashMap<Int, String>() // Ketat: word -> letters said with an imperfect makhraj (no sound)
    /** Waqf and ibtida' notes (no sound, summary only): word index -> kind, docs/ADR/0017. */
    val waqfNotes = LinkedHashMap<Int, String>()
    private var stopAfter = -1       // last word read before the newest stop (silence >= STOP_MS by the mic level)
    private var stopOpen = false     // a stop happened and nothing new was read since
    private var stopped = false      // the current silence was already counted as a stop
    /** An ayah read through for the first time: its audio span (ms) for the per-ayah tajwid notes. */
    var onAyahRead: ((verseKey: String, startMs: Long, endMs: Long) -> Unit)? = null
    private val ayahFirstMs = HashMap<String, Long>()
    val hintsUsed = HashSet<Int>()
    val selfCorrected = HashSet<Int>()
    private val confirmed = HashSet<Int>()
    private val provisional = HashSet<Int>() // shown early (optimistic reveal), not decided yet
    private var lastConfirmFrame = 0
    private var lastConfirmedWord = -1 // newest confirmed word: at an ayah end the path idles in its last word, so
                                       // lastWord (decided when the next word starts) is one behind
    private var finished = false
    private val processed = HashSet<Aligner.Seg>()
    private val frameMs = ArrayList<Long>()

    private var lastWord = base - 1        // last word decided on the path (absolute index)
    private var front = base - 1           // furthest word read in this pass (a jump starts a new pass)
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
    private var playedLetters = "" // letters of the correction being played: hearing them is not barge-in
    private val skel = vocab.map { Skeleton.of(it) }
    private val skelLenient = skel.map { Skeleton.lenient(it) }
    private fun tokLetters(t: Int) = if (cfg.align.lenient) skelLenient[t] else skel[t]
    private fun wordLetters(w: Int) = words[w].letters.let { if (cfg.align.lenient) Skeleton.lenient(it) else it }
    // barge-in: frames heard while a correction plays go to the aligner with the played word's own tokens masked (we
    // know exactly what the reciter says); words overlapping those frames are never marked
    private val masked = FloatArray(blank + 1)
    private val playback = ArrayList<IntRange>() // aligner frames heard during playback
    private var bargeIn = 0
    private var awaitingRepeat = -1
    private val queued = ArrayList<Int>()
    private var stallLevel = 0
    private var silentSinceMs = -1L
    private var lastVoicedMs = -1L
    // forgot the next ayah: at an ayah end the reader repeats its last words or mumbles rather than staying silent
    private var atEnd = false   // [front] ends an ayah and the next ayah is not begun
    private var endOf = -1      // the ayah end the counters below belong to
    private var endVoicedMs = 0L // speech there since the last clean word: a fluent re-read of the ayah is not stuck
    private var endPaused = false // ... counted once the reader went quiet: the last word may still be sounding (a madd)
    private var endRepeats = 0
    private var lastHintMs = 0L
    private var lastCleanMs = 0L     // a word read cleanly (re-reads too): the reader is not stuck
    private var repeatsAtHint = 0

    // §5.5: after a breath pause, Salah/skip marks and jump corrections wait until the reading is back on track
    // (2 good words past everything held), so a repeat (waqf then ibtida') settles before anything sounds.
    private class Held(val w: Int, val kind: ErrorKind?, val heard: String, val startMs: Long, val endMs: Long, val sound: Boolean) // kind null = skipped
    private var holding = false
    private var holdFrom = -1
    private var holdGood = 0
    private var holdFrames = 0
    private var holdBreath = false // the hold began with a real breath pause (mic silence), not only model blanks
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
    fun onFrame(frameLp: FloatArray, frameOff: Int, tMs: Long, capturedNs: Long, voiced: Boolean = false) {
        var lp = frameLp; var off = frameOff
        if (gatedAt(capturedNs)) {
            for (t in 0..blank) masked[t] = if (t < blank && tokLetters(t).let { it.isNotEmpty() && it in playedLetters }) MASKED else frameLp[frameOff + t]
            lp = masked; off = 0
            bargeInCheck()
            val f = frameMs.size
            if (playback.lastOrNull()?.last == f - 1) playback[playback.lastIndex] = playback.last().first..f else playback += f..f
        }
        frameMs += tMs
        if (voiced) lastVoicedMs = tMs
        val snap = aligner.step(lp, off)
        val f = snap.frame
        if (snap.blankRun >= cfg.pauseFrames && lastWord >= base && !holding) {
            holding = true; holdFrom = maxReached; holdGood = 0; holdFrames = 0; holdBreath = false
        }
        if (holding && snap.blankRun < cfg.pauseFrames && (++holdFrames > cfg.holdMaxFrames || holdFrames > cfg.holdSoftFrames && holdGood >= 1 && holdBreath)) release(tMs)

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
            else if (firstTime && snap.runningWorst < cfg.suspectScore && undecided(w)) {
                retract(w, tMs)
                states[w] = WordState.SUSPECT
                emit(RecitationEvent.WordSuspect(id(w), snap.runningWorst, tMs))
            } else if (firstTime && cfg.openLetters > 0 && (states[w] == WordState.HIDDEN || states[w] == WordState.HINTED) && w !in confirmed &&
                snap.tokensDone >= minOf(cfg.openLetters, snap.tokensTotal) && snap.runningScore >= cfg.openScore) {
                states[w] = WordState.REVEALED; provisional += w // its opening fits: show it now, the decision comes later
                emit(RecitationEvent.WordOpened(id(w), tMs))
            }
        } else if (snap.inFiller && snap.fillerFrames >= 3) {
            val w = base + snap.word
            if (w > maxReached && w <= range.last && undecided(w)) {
                retract(w, tMs)
                states[w] = WordState.SUSPECT
                emit(RecitationEvent.WordSuspect(id(w), -99f, tMs))
            }
        }

        // 3. off track: a far jump is found by the finder (§5.3) as soon as foreign letters are heard; otherwise the
        // next word is being said wrong (early Salah, §5.4)
        // after a jump nothing may be confirmed yet: the finder measures against the last known position too
        val lostAt = if (lastWord < base && confirmed.isEmpty()) -1 else maxOf(confirmed.maxOrNull() ?: -1, lastWord) + 1
        // evidence of leaving the text, on exact letters in both modes (Lancar's merged classes would hide a jump)
        val foreign = if (lostAt < 0) null else foreignSinceConfirm(f, lostAt, exact = true, need = cfg.jumpForeign)
        val atStart = lastWord < base && confirmed.isEmpty() // nothing read yet: where did the reciter start?
        var jumped = false
        if (spotting) {
            spotter.lenient = cfg.align.lenient
            spotter.step(lp, off)
            val hit = spotter.best(cfg.jumpMargin, cfg.jumpLetters)
            when {
                // only with evidence of leaving the text: a lagging path or a similar ayah opening is not a jump
                hit != null && hit.second >= cfg.jumpWords && (foreign != null || atStart) && !spotter.isExpected(hit) && isJump(base + hit.first) -> {
                    jump(lastWord + 1, base + hit.first + maxOf(hit.second, 1) - 1, tMs); jumped = true
                }
                hit != null || spotter.frames >= SPOT_FRAMES -> spotting = false // on track, or nothing clear
            }
        }
        if (!jumped && (foreign != null || snap.inFiller && snap.fillerFrames >= cfg.lostFrames || snap.word < 0 && f >= cfg.lostFrames && snap.blankRun < 3)) {
            val hit = finder.find(aligner.heard(if (foreign != null) maxOf(lastConfirmFrame + 1, f - 30) else f - 30, f))
            if (hit != null) {
                val to = base + hit.word
                if (isJump(to)) { jump(lastWord + 1, to, tMs); jumped = true }
                else if (lastWord >= base && (snap.word < 0 || snap.inFiller) && to > lastWord) { resync(to); jumped = true }
            }
        }
        if (!jumped && !inPlayback(lastConfirmFrame + 1, f)) confirmed.maxOrNull()?.let { c -> foreignSinceConfirm(f, c + 1)?.let { earlySalah(it, c + 1, tMs) } }

        // 4. silence: Di akhir ayat corrections, hints like a teacher, end of the range
        val silentMs = if (lastVoicedMs < 0) snap.blankRun * 80L else minOf(snap.blankRun * 80L, tMs - lastVoicedMs)
        if (snap.blankRun == 1) silentSinceMs = tMs
        // waqf (docs/ADR/0017): a stop is silence of STOP_MS by the mic level after something was read
        if (silentMs < STOP_MS) stopped = false
        else if (!stopped && front >= base) {
            stopped = true
            if (holding) holdBreath = true
            // in the first half of a word only: at a word's end the aligner may still lack its last letters (harness)
            val inWord = snap.word >= 0 && !snap.inFiller && snap.tokensDone in 1..snap.tokensTotal / 2 && base + snap.word > front
            if (inWord) waqfNotes.putIfAbsent(base + snap.word, "tengah_kata")
            else {
                stopAfter = front; stopOpen = true
                if (words[front].waqf == 'ۙ') waqfNotes.putIfAbsent(front, "berhenti_la")
            }
        }
        val at = readTo()
        if (queued.isNotEmpty() && silentMs >= 400 && isAyahEnd(at)) { correct(queued.toList(), queued.first(), tMs); queued.clear() }
        val gated = correctingWord >= 0 || nowNs() < gateEndNs
        val inNext = snap.word >= 0 && !snap.inFiller && snap.tokensDone > 0 && base + snap.word > front
        atEnd = front >= base && front < range.last && isAyahEnd(front) && !inNext
        if (front != endOf) { endOf = front; endVoicedMs = 0; endRepeats = 0; endPaused = false }
        if (atEnd && !voiced) endPaused = true
        if (atEnd && endPaused && !gated && (voiced || snap.blankRun == 0)) endVoicedMs += 80
        if (gated) lastHintMs = tMs // the next hint level counts from the end of the reciter's voice
        val next = at + 1
        // stuck at an ayah end, silent or not (repeats included): first letter, then the reciter's opening words (+2 s),
        // then the ayah (+3 s), each as long as the next ayah has not begun
        if (atEnd) {
            if (cfg.hints && stallLevel < 3 && !gated && when (stallLevel) {
                    0 -> silentMs >= cfg.ayahStallMs || endVoicedMs >= cfg.ayahStuckMs || endRepeats >= cfg.ayahRepeats
                    // the next level only while still stuck: no clean word since, or another round of repeats
                    else -> (AYAH_HINT_STEPS[stallLevel] - AYAH_HINT_STEPS[stallLevel - 1]).let { step ->
                        tMs - lastHintMs >= step && (tMs - maxOf(lastHintMs, lastCleanMs) >= step || endRepeats > repeatsAtHint) }
                }) hint(tMs)
        } else if (at >= base && !repeating) when {
            next > range.last -> if (!finished && silentMs >= cfg.finishMs) finished = true
            !cfg.hints || stallLevel >= 3 -> {}
            // waqf at an ayah end is normal: wait longer, then the first letter, the reciter's opening words, the ayah
            ayahStartAbs[next] == next -> if (silentMs >= cfg.ayahStallMs + AYAH_HINT_STEPS[stallLevel]) hint(tMs)
            silentMs >= cfg.stallMs * (stallLevel + 1) -> hint(tMs)
        }
        if (toast != null && nowNs() > toastUntil) toast = null
        publish()
    }

    /**
     * Mid-word Salah (§5.4): the reciter is clearly saying something else in place of the next word, so do not wait
     * for the word after it. Path-independent: with peaky CTC the best path idles in the previous word's blank.
     */
    private fun earlySalah(heardIds: IntArray, w: Int, tMs: Long) {
        if (w > range.last || w <= maxReached || !(undecided(w) || states[w] == WordState.SUSPECT) || holding) return
        val foreign = heardIds.count { tokLetters(it).isNotEmpty() }
        wrong(w, ErrorKind.SUBSTITUTION, text(heardIds), frameMs.getOrElse(lastConfirmFrame + 1) { tMs } - 80, tMs, tMs,
            sound = foreign >= cfg.soundForeign)
    }

    /** Letters heard since the last confirmed word, if at least [SessionConfig.earlyTokens] of them fit no word near [w]. */
    private fun foreignSinceConfirm(f: Int, w: Int, exact: Boolean = false, need: Int = cfg.earlyTokens): IntArray? {
        if (w > range.last) return null
        val heardIds = aligner.heard(lastConfirmFrame + 1, f)
        if (heardIds.size < need) return null
        // letters of the next 3 words and of the repeat targets behind (a repeat is not a substitution, §5.5)
        val ws = maxOf(base, w - cfg.align.repeatBack)..minOf(w + 2, range.last)
        val near = ws.joinToString("") { if (exact) words[it].letters else wordLetters(it) }
        return heardIds.takeIf { ids -> ids.count { (if (exact) skel[it] else tokLetters(it)).let { k -> k.isNotEmpty() && k !in near } } >= need }
    }

    /**
     * A position is a jump when it is outside the current ayah (and the 8 words before it: repeats are the aligner's,
     * §5.5) and more than 3 words ahead of where the reciter is now. "Now" is the word on the best path or the newest
     * confirmed one; lastWord lags a word or more (decided only when the next word starts).
     */
    private fun isJump(to: Int): Boolean {
        val cur = maxOf(readTo(), marker, lastWord)
        if (cur < base) return to !in base - 8..base + 3
        return to !in ayahStartAbs[cur] - 8..cur + 3
    }

    /** Last word read: the path's decided word, or the newly confirmed one just ahead of it. */
    private fun readTo() = if (lastConfirmedWord in lastWord + 1..lastWord + 3) lastConfirmedWord else lastWord

    private fun isAyahEnd(w: Int) = w >= 0 && (w + 1 >= words.size || words[w + 1].verseKey != words[w].verseKey)

    private fun decide(seg: Aligner.Seg, tMs: Long) {
        if (seg.word >= range.count()) return // isti'adzah / basmalah before the range
        val w = base + seg.word
        when (seg.kind) {
            Aligner.Kind.BACK -> { // repeat candidate; becomes a repeat once 2 words after it are read
                if (isAyahEnd(front) && ayahStartAbs[w] == ayahStartAbs[front]) endRepeats++
                stopOpen = false // went back after the stop: a proper ibtida'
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
        front = maxOf(front, w)
        if (seg.kind == Aligner.Kind.WORD && seg.score >= cfg.okScore) { endVoicedMs = 0; lastCleanMs = tMs }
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

        // read while a correction was playing: the evidence is mixed with the reciter's voice, so no mark either way
        val overlapped = inPlayback(seg.start, seg.end)
        when (seg.kind) {
            Aligner.Kind.WORD -> when {
                overlapped && seg.score < cfg.okScore -> if (!reRead) confirmGood(w, tMs)
                seg.score >= cfg.okScore -> {
                    confirmGood(w, tMs)
                    val slips = if (cfg.strict && !reRead && !overlapped) makhrajSlips(w, heardTxt) else ""
                    if (slips.isNotEmpty()) notes[w] = slips
                    if (!reRead && (seg.worst < cfg.suspectScore || slips.isNotEmpty()) && states[w] == WordState.REVEALED) { // Ragu
                        states[w] = WordState.SUSPECT; emit(RecitationEvent.WordSuspect(id(w), seg.worst, tMs))
                    }
                }
                reRead -> {} // repeats never add marks (§5.5)
                // the session's first word: the model often drops letters at the very start of the stream (عَمَّ heard
                // as أَ), so letters missing and nothing else is a Ragu there. Everything heard since the word began
                // counts (the aligner may put a wrong letter into an insert after it): any letter foreign to this word
                // and the next keeps it Salah
                seg.score >= cfg.errorScore || w == base && !seg.allPassed && onlyMissing(
                    words[w].letters + (if (w + 1 <= range.last) words[w + 1].letters else ""), text(aligner.heard(seg.start, frameMs.lastIndex))) ->
                    if (states[w] != WordState.SUSPECT) {
                    retract(w, tMs)
                    states[w] = WordState.SUSPECT; emit(RecitationEvent.WordSuspect(id(w), seg.score, tMs))
                }
                seg.allPassed -> skipped(w, startMs, endMs, tMs, sound = cfg.soundSkip) // no letter of it heard: not said
                // Ketat: a letter heard as its makhraj partner (ذ as ز, ح as ه) is evidence enough for the voice too
                else -> wrong(w, if (Skeleton.of(heardTxt) == words[w].letters) ErrorKind.HARAKAT else ErrorKind.SUBSTITUTION, heardTxt, startMs, endMs, tMs,
                    sound = seg.score < cfg.soundScore || cfg.strict && makhrajSlips(w, heardTxt).isNotEmpty())
            }
            Aligner.Kind.SUBST -> if (!reRead && !overlapped) wrong(w, ErrorKind.SUBSTITUTION, heardTxt, startMs, endMs, tMs, sound = cfg.soundSubst)
            Aligner.Kind.SKIP -> if (!reRead && !overlapped) skipped(w, startMs, endMs, tMs, sound = cfg.soundSkip)
            else -> {}
        }
        if (!reRead) {
            val first = ayahFirstMs.getOrPut(words[w].verseKey) { startMs }
            if (isAyahEnd(w)) onAyahRead?.invoke(words[w].verseKey, first, endMs)
        }
    }

    /** Every letter heard is one of [expected]'s, in order (merged makhraj pairs as one): only letters went missing. */
    private fun onlyMissing(expected: String, heardTxt: String): Boolean {
        val e = Skeleton.lenient(expected); val h = Skeleton.lenient(Skeleton.of(heardTxt))
        var i = 0
        for (c in h) { while (i < e.length && e[i] != c) i++; if (i == e.length) return false; i++ }
        return true
    }

    /**
     * Ketat: letters of [w] the model heard as their makhraj partner (logat.json pairs), e.g. ق said as ك. Heard and
     * expected letters are aligned where they match up to the pairs (longest common subsequence).
     */
    private fun makhrajSlips(w: Int, heardTxt: String): String {
        val e = words[w].letters; val h = Skeleton.of(heardTxt)
        if (h == e) return ""
        fun same(i: Int, j: Int) = Skeleton.lenient(e[i]) == Skeleton.lenient(h[j])
        val d = Array(e.length + 1) { IntArray(h.length + 1) }
        for (i in e.length - 1 downTo 0) for (j in h.length - 1 downTo 0)
            d[i][j] = if (same(i, j)) d[i + 1][j + 1] + 1 else maxOf(d[i + 1][j], d[i][j + 1])
        val out = StringBuilder(); var i = 0; var j = 0
        while (i < e.length && j < h.length) when {
            same(i, j) && d[i][j] == d[i + 1][j + 1] + 1 -> { if (e[i] != h[j] && e[i] !in out) out.append(e[i]); i++; j++ }
            d[i + 1][j] >= d[i][j + 1] -> i++
            else -> j++
        }
        return out.toString()
    }

    // [sound]: the mark is red either way; the voice correction plays only when the evidence is strong (far stricter
    // than the mark, docs/ADR/0010), because a correction sounding over a correct reading is the costliest mistake
    private fun skipped(w: Int, startMs: Long, endMs: Long, tMs: Long, sound: Boolean) {
        if (muqattaat(w)) { raguOnly(w, tMs); return }
        retract(w, tMs)
        if (holding && w > holdFrom) { held += Held(w, null, "", startMs, endMs, sound); heldOk -= w; states[w] = WordState.SUSPECT; return }
        states[w] = WordState.SKIPPED
        errors += ErrorRecord(w, "skipped", null, startMs, endMs)
        emit(RecitationEvent.WordSkipped(id(w), tMs))
        if (sound) requestCorrection(w, tMs)
    }

    private fun wrong(w: Int, kind: ErrorKind, heardTxt: String, startMs: Long, endMs: Long, tMs: Long, sound: Boolean) {
        if (states[w] == WordState.ERROR) return
        if (muqattaat(w)) { raguOnly(w, tMs); return }
        retract(w, tMs)
        if (holding && w > holdFrom) { held += Held(w, kind, heardTxt, startMs, endMs, sound); heldOk -= w; states[w] = WordState.SUSPECT; return }
        states[w] = WordState.ERROR
        heard[w] = heardTxt; errorKind[w] = kind
        errors += ErrorRecord(w, kind.name.lowercase(), heardTxt, startMs, endMs)
        emit(RecitationEvent.WordError(id(w), kind, heardTxt.ifBlank { null }, tMs))
        if (sound) requestCorrection(w, tMs)
    }

    /**
     * Huruf muqatta'ah (الم، المص، كهيعص, ...) are read as the letters' names, held long, and the model writes them
     * unevenly (Husary 7:1 "Alif Lam Mim Shad" as أَنِ مِن ص): never a Salah or a sound there, at most a Ragu.
     */
    private fun muqattaat(w: Int) = words[w].position == 1 && words[w].verseKey in MUQATTAAT

    private fun raguOnly(w: Int, tMs: Long) {
        if (states[w] == WordState.SUSPECT) return
        retract(w, tMs)
        states[w] = WordState.SUSPECT; emit(RecitationEvent.WordSuspect(id(w), -99f, tMs))
    }

    /** Not decided yet: hidden, hinted, or only shown early. */
    private fun undecided(w: Int) = states[w] == WordState.HIDDEN || states[w] == WordState.HINTED || w in provisional

    /** An early-shown word turned out doubtful or wrong: its state is set by the caller. */
    private fun retract(w: Int, tMs: Long) { if (provisional.remove(w)) emit(RecitationEvent.WordRetracted(id(w), tMs)) }

    private fun confirmGood(w: Int, tMs: Long) {
        provisional -= w
        val st = states[w]
        if (w in confirmed && st !in setOf(WordState.ERROR, WordState.SKIPPED, WordState.SUSPECT)) return
        confirmed += w
        front = maxOf(front, w)
        lastConfirmFrame = frameMs.size - 1
        lastConfirmedWord = w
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
        if (w > base && w - 1 != stopAfter && words[w - 1].waqf == 'ۘ' && w - 1 in confirmed) waqfNotes.putIfAbsent(w - 1, "lewat_lazim")
        // stopped where there is no waqf mark, mid-ayah, then went straight on: ibtida' from mid-sentence
        if (stopOpen && w == stopAfter + 1 && !isAyahEnd(stopAfter) && words[stopAfter].waqf == null) waqfNotes.putIfAbsent(w, "ibtida")
        stopOpen = false
        if (awaitingRepeat in 0 until w) awaitingRepeat = -1 // reading on without repeating: never replay (§5.4)
        if (holding) heldOk += w
        spotter.reset(w + 1 - base); spotting = true
        if (holding && w > holdFrom && w > (held.maxOfOrNull { it.w } ?: -1) && ++holdGood >= 2) release(tMs)
    }

    /** End of a hold: marks that the settled path did not overturn are emitted now. */
    private fun release(tMs: Long) {
        holding = false
        val hs = held.toList(); held.clear()
        val ok = heldOk.toSet(); heldOk.clear()
        for (h in hs) {
            if (h.w in ok) continue // read correctly after all (repeat, path revision)
            if (h.kind != null) wrong(h.w, h.kind, h.heard, h.startMs, h.endMs, tMs, h.sound)
            else skipped(h.w, h.startMs, h.endMs, tMs, h.sound)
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
        playedLetters = ws.joinToString("") { wordLetters(it) }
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
    /** The reciter keeps reading over the correction: stop it at once with a 30 ms fade (§5.4). [masked] = this frame. */
    private fun bargeInCheck() {
        var am = 0
        for (k in 0..blank) if (masked[k] > masked[am]) am = k
        if (am != blank && tokLetters(am).isNotEmpty() && ++bargeIn >= 2 && player?.playing == true) player.stop(30)
    }

    private fun inPlayback(a: Int, b: Int) = playback.any { it.first <= b && a <= it.last }

    // ---- hints (§5.6) ----

    /** Silence > 3 s mid-ayah, stuck at an ayah end, or the Petunjuk button. */
    fun hint(tMs: Long) {
        val next = (if (atEnd) front else readTo()) + 1 // at an ayah end the path may sit in a repeat behind it
        if (next !in range || stallLevel >= 3) return
        stallLevel++
        lastHintMs = tMs; repeatsAtHint = endRepeats
        hintsUsed += next
        when (stallLevel) {
            1 -> { states[next] = WordState.HINTED; hintLevel[next] = 1 }
            2 -> { // the word, or at an ayah start the reciter's first 2-3 words, like a teacher prompting
                states[next] = WordState.HINTED; hintLevel[next] = 2
                correctSilently(if (ayahStartAbs[next] == next) (next until minOf(next + 3, range.last + 1)).filter { ayahStartAbs[it] == next } else listOf(next))
            }
            3 -> { var w = next; while (w in range && words[w].verseKey == words[next].verseKey) { states[w] = WordState.HINTED; hintLevel[w] = 3; w++ } }
        }
        emit(RecitationEvent.Stall(id(next), stallLevel, tMs))
        publish()
    }

    private fun correctSilently(ws: List<Int>) {
        val p = player ?: return
        playStartNs = nowNs(); gateEndNs = Long.MAX_VALUE
        playedLetters = ws.joinToString("") { wordLetters(it) }
        if (!p.play(ws.map { words[it].audioKey }, cfg.volume) { gateEndNs = it + cfg.gateTailMs * 1_000_000L }) gateEndNs = Long.MIN_VALUE
    }

    // ---- position (§5.3) ----

    private fun jump(expected: Int, to: Int, tMs: Long) {
        for (w in provisional.toList()) { retract(w, tMs); if (states[w] == WordState.REVEALED) states[w] = WordState.HIDDEN } // not read there
        val atStart = lastWord < base
        aligner.reset(to + 1 - base, keepFurthest = true)
        lastWord = to; maxReached = maxOf(maxReached, to); front = to
        lastConfirmFrame = frameMs.size - 1; lastConfirmedWord = -1
        spotter.reset(to + 1 - base); spotting = true
        val mut = !atStart && expected in range &&
            (mushaf.isMutasyabihat(words[expected].verseKey, words[to].verseKey) || similarAyah(ayahText(expected), ayahText(to)))
        emit(RecitationEvent.PositionJump(id(expected.coerceIn(range)), id(to), mut, tMs))
        if (!atStart) {
            banner = Banner(expected, to, mut)
            val ws = (expected until minOf(expected + 3, range.last + 1)).filter { words[it].verseKey == words[expected].verseKey }
            if (cfg.correction == CorrectionMode.LANGSUNG && ws.isNotEmpty() && !holding) correct(ws, expected, tMs)
        }
    }

    /**
     * Lost but the finder puts the reciter close ahead: follow them without a banner or correction. The words passed
     * while lost are shown as read; they were not checked.
     */
    private fun resync(to: Int) {
        for (w in lastWord + 1..to) if (provisional.remove(w) || states[w] == WordState.HIDDEN || states[w] == WordState.SUSPECT) { states[w] = WordState.REVEALED; confirmed += w }
        aligner.reset(to + 1 - base, keepFurthest = true)
        lastWord = to; maxReached = maxOf(maxReached, to); front = to
        lastConfirmFrame = frameMs.size - 1; lastConfirmedWord = -1
        spotter.reset(to + 1 - base); spotting = true
    }

    /** Banner "Kembali": continue from where the reciter should be. */
    fun backToExpected() {
        val b = banner ?: return
        aligner.reset(b.fromWord - base, keepFurthest = true)
        lastWord = b.fromWord - 1; lastConfirmedWord = -1; front = lastWord
        banner = null
        publish()
    }

    fun dismissBanner() { banner = null; publish() }

    private fun ayahText(w: Int) = words.filter { it.verseKey == words[w].verseKey }.joinToString(" ") { it.norm }

    private fun text(ids: IntArray) = ids.joinToString("") { vocab[it] }.replace('▁', ' ').trim()


    private companion object {
        const val SPOT_FRAMES = 40
        const val STOP_MS = 1100 // a breath stop (waqf); shorter gaps are part of connected reading
        const val MASKED = -30f // log-prob of a token the playing reciter is known to say
        val ISTIADZAH = listOf("اعوذ", "بالله", "من", "الشيطان", "الرجيم")
        val BASMALAH = listOf("بسم", "الله", "الرحمن", "الرحيم")
        val AYAH_HINT_STEPS = intArrayOf(0, 2000, 5000) // after cfg.ayahStallMs: hint 1, +2 s hint 2, +3 s hint 3
        // ayat whose first word is huruf muqatta'ah
        val MUQATTAAT = setOf("2:1", "3:1", "7:1", "10:1", "11:1", "12:1", "13:1", "14:1", "15:1", "19:1", "20:1", "26:1", "27:1", "28:1",
            "29:1", "30:1", "31:1", "32:1", "36:1", "38:1", "40:1", "41:1", "42:1", "42:2", "43:1", "44:1", "45:1", "46:1", "50:1", "68:1")
    }

    private fun showToast(t: String) { toast = t; toastUntil = nowNs() + 2_500_000_000L }

    private fun ui() = SessionUi(
        states.toList(), HashMap(hintLevel), HashMap(heard), HashMap(errorKind), marker, notes = HashMap(notes),
        gated = correctingWord >= 0 || nowNs() < gateEndNs, correctingWord = correctingWord, banner = banner,
        toast = toast, repeating = repeating, finished = finished,
    )

    private fun publish() { _ui.value = ui() }

    val wordsRead get() = maxReached - base + 1
}
