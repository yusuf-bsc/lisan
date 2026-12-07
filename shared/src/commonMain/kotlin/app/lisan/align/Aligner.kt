package app.lisan.align

import kotlin.math.max
import kotlin.math.min

/**
 * Online CTC Viterbi over the expected words (verification, not free recognition), at the level of letters.
 *
 * Inside a word the states are letter positions of its skeleton (imla'i spelling, [Skeleton]), each either between
 * token runs (blank or harakat-only tokens: they carry no letters) or inside the run of one token that covers the next
 * k letters. Any token whose skeleton equals those letters fits, so the model's own spelling and splits (هُمْ as one
 * token or ه ُ م) both match, and harakat never decide a word (docs/ADR/0010). A letter the model did not write is
 * passed with a penalty. Plus one filler state per word slot (speech that is not the expected word: substitution if it
 * exits to w+1, insertion if it exits to w). Word exits go to: next word, skip 1–2 words (deletion), repeat targets
 * (§5.5), or the filler slot.
 * Word evidence: per token run, the best (log p(token) − log p(best)) over its frames, weighted by its letters; a passed
 * letter counts as clearly wrong. [Seg.score] = mean over letters (Salah); [Seg.worst] = worst emitted run (Ragu).
 */
class Aligner(
    letters: List<String>,                // expected letter skeleton per word, reading order (non-empty)
    private val ayahStart: IntArray,      // index of the first word of each word's ayah
    private val blank: Int,
    vocab: List<String>,
    var cfg: AlignConfig = AlignConfig(),
    intro: List<List<String>> = emptyList(), // optional phrases before the first word (isti'adzah, basmalah): never judged
) {
    enum class Kind { WORD, SUBST, INSERT, SKIP, BACK, CUT }

    /** Finished piece of the path, newest first (persistent list shared between hypotheses). */
    class Seg(val prev: Seg?, val word: Int, val kind: Kind, val score: Float, val start: Int, val end: Int, val from: Int = -1,
              val worst: Float = score, val allPassed: Boolean = false) // allPassed: none of the word heard, nothing said instead

    private class Hyp(
        val score: Float, val seg: Seg?, val start: Int,
        val tok: Int = -1,                          // token of the run being emitted, -1 = between runs
        val runK: Int = 0,                          // letters that run covers
        val runGood: Float = 0f,                    // its best goodness so far
        val wordMin: Float = 0f,                    // worst emitted run of the word
        val sum: Float = 0f, val nLet: Int = 0,     // goodness over closed letters (passed ones included)
        val nPass: Int = 0,                         // letters passed
        val absorbed: Int = 0,                      // frames of other speech taken as gaps inside the word
    ) {
        fun at(score: Float) = Hyp(score, seg, start, tok, runK, runGood, wordMin, sum, nLet, nPass, absorbed)
        fun gap(score: Float, speech: Boolean) = Hyp(score, seg, start, tok, runK, runGood, wordMin, sum, nLet, nPass, absorbed + if (speech) 1 else 0)
        fun stayRun(score: Float, good: Float) = Hyp(score, seg, start, tok, runK, max(runGood, good), wordMin, sum, nLet, nPass, absorbed)
        /** The current run (if any) is over. */
        fun closed(score: Float) = if (tok < 0) at(score) else Hyp(score, seg, start, -1, 0, 0f, min(wordMin, runGood), sum + runGood * runK, nLet + runK, nPass, absorbed)
        fun run(score: Float, t: Int, k: Int, good: Float) = closed(score).let { c -> Hyp(score, seg, start, t, k, good, c.wordMin, c.sum, c.nLet, c.nPass, c.absorbed) }
        fun pass(score: Float, good: Float) = closed(score).let { c -> Hyp(score, seg, start, -1, 0, 0f, c.wordMin, c.sum + good, c.nLet + 1, c.nPass + 1, c.absorbed) }
        /** Worst emitted run (Ragu): a letter the model did not write is no evidence of doubt. */
        val worst get() = if (tok < 0) wordMin else min(wordMin, runGood)
        val mean get() = (sum + (if (tok < 0) 0f else runGood * runK)) / maxOf(1, nLet + (if (tok < 0) 0 else runK))
    }

    /** What the best path says after a frame. */
    class Snapshot(
        val frame: Int,
        val word: Int,              // word being read, -1 before the first word
        val inFiller: Boolean,
        val fillerFrames: Int,
        val tokensDone: Int,        // letters of [word] reached
        val tokensTotal: Int,       // letters of [word]
        val runningScore: Float,    // mean letter goodness so far in [word] (0 = clean), as Seg.score
        val runningWorst: Float,    // worst token run so far in [word]
        val trail: Seg?,
        val furthest: Int,
        val blankRun: Int,          // consecutive blank-dominant frames
    )

    private val nWords = letters.size
    // words after nWords are the intro phrases' words; introStart = first word of each phrase
    private val allLetters = letters + intro.flatten()
    private val introStart = intro.runningFold(nWords) { acc, p -> acc + p.size }.dropLast(1).toIntArray()
    private var introOpen = intro.isNotEmpty() // only before the first expected word of the session
    private val gapTokens: IntArray                  // no letters: harakat-only tokens and ▁
    // per word and letter position: tokens spelling the next k letters; [0] exact letters (Ketat), [1] Lancar classes
    private val candTok: Array<Array<Array<IntArray>>>
    private val candK: Array<Array<Array<IntArray>>>
    private var hyps = HashMap<Int, Hyp>()
    private var frame = 0
    private val argmax = ArrayList<Int>()
    var furthest = -1; private set
    private var blankRun = 0
    private var rangeStart = 0
    private var startAt = 0 // word expected after the last reset: the START state lives only until it is reached

    init {
        val skel = vocab.map { Skeleton.of(it) }
        gapTokens = vocab.indices.filter { skel[it].isEmpty() }.toIntArray()
        val tables = listOf<(String) -> String>({ it }, Skeleton::lenient).map { map ->
            val bySkel = vocab.indices.filter { skel[it].isNotEmpty() }.groupBy { map(skel[it]) }
            val maxLen = bySkel.keys.maxOf { it.length }
            val tok = Array(allLetters.size) { w -> val l = map(allLetters[w]); Array(l.length) { i ->
                (1..minOf(maxLen, l.length - i)).flatMap { k -> bySkel[l.substring(i, i + k)].orEmpty() }.toIntArray() } }
            val ks = Array(allLetters.size) { w -> val l = map(allLetters[w]); Array(l.length) { i ->
                (1..minOf(maxLen, l.length - i)).flatMap { k -> List(bySkel[l.substring(i, i + k)]?.size ?: 0) { k } }.toIntArray() } }
            tok to ks
        }
        candTok = Array(2) { tables[it].first }; candK = Array(2) { tables[it].second }
        reset(0)
    }

    /** Start (or restart after a position jump) expecting word [at] next. */
    fun reset(at: Int, keepFurthest: Boolean = false) {
        hyps = HashMap()
        rangeStart = if (keepFurthest) rangeStart else at
        if (!keepFurthest) furthest = at - 1
        if (keepFurthest) introOpen = false // a jump mid-session: no isti'adzah/basmalah
        startAt = at
        hyps[key(at - 1, START)] = Hyp(0f, null, frame)
    }

    fun heard(start: Int, end: Int): IntArray {
        val out = ArrayList<Int>(); var last = -1
        for (t in max(start, 0)..min(end, argmax.size - 1)) {
            val a = argmax[t]; if (a != blank && a != last) out += a; last = a
        }
        return out.toIntArray()
    }

    /** One frame of log-probs (length = blank + 1) at [off] in [lp]. */
    fun step(lp: FloatArray, off: Int = 0): Snapshot {
        var maxAll = Float.NEGATIVE_INFINITY; var am = 0
        for (k in 0..blank) if (lp[off + k] > maxAll) { maxAll = lp[off + k]; am = k }
        var maxSpeech = Float.NEGATIVE_INFINITY
        for (k in 0 until blank) if (lp[off + k] > maxSpeech) maxSpeech = lp[off + k]
        // filler = speech that is not the expected word; silence inside it costs extra so pauses never look like words
        val fillerEmis = max(maxSpeech, lp[off + blank] - cfg.fillerBlank) - cfg.fillerFrame
        argmax += am
        blankRun = if (am == blank) blankRun + 1 else 0
        val t = frame
        val next = HashMap<Int, Hyp>(hyps.size * 2)

        var gapEm = lp[off + blank] // between runs: blank, or a token with no letters (harakat, ▁)
        for (g in gapTokens) gapEm = max(gapEm, lp[off + g])
        val speech = gapEm < maxAll // a letter token leads this frame
        fun relax(k: Int, h: Hyp) { val o = next[k]; if (o == null || h.score > o.score) next[k] = h }
        fun passCost(c: Char) = if (Skeleton.isWeak(c)) cfg.weakSkip else cfg.letterSkip
        fun passGood(c: Char) = if (Skeleton.isWeak(c)) WEAK_PASSED else LETTER_PASSED
        val tab = if (cfg.lenient) 1 else 0
        val total = allLetters.size

        // enter word v at frame t: between runs at letter 0, or a run already covering its first letters
        fun enter(v: Int, base: Float, seg: Seg?) {
            if (v < 0 || v >= total) return
            relax(key(v, 0), Hyp(base + gapEm, seg, t))
            val ts = candTok[tab][v][0]; val ks = candK[tab][v][0]
            for (c in ts.indices) { val e = lp[off + ts[c]]; relax(key(v, 2 * ks[c] + 1), Hyp(base + e, seg, t, ts[c], ks[c], e - maxAll)) }
        }
        fun enterFiller(v: Int, base: Float, seg: Seg?) {
            if (v < 0 || v >= nWords) return
            relax(key(v, FILLER), Hyp(base - cfg.fillerEnter + fillerEmis, seg, t))
        }
        fun repeatTargets(u: Int): Set<Int> {
            val f = max(furthest, u)
            val r = HashSet<Int>()
            for (v in max(rangeStart, f - cfg.repeatBack)..u) r += v
            if (f in 0 until nWords) {
                val a = ayahStart[f]; if (a >= rangeStart) r += a
                if (a - 1 >= rangeStart) {
                    val pa = ayahStart[a - 1]
                    if (a - pa <= cfg.repeatBack) r += pa
                }
            }
            return r
        }
        // word u finished (or cut) along h: all ways to continue
        fun exits(u: Int, h: Hyp, finished: Boolean) {
            if (u >= nWords) { // intro word: its phrase goes on, or the next phrase / the first expected word follows
                if (!finished) return
                val seg = Seg(h.seg, u, Kind.INSERT, 0f, h.start, t - 1)
                if (u + 1 < total && (u + 1) !in introStart) enter(u + 1, h.score, seg)
                else { introStart.filter { it > u }.forEach { enter(it, h.score, seg) }; enter(startAt, h.score, seg) }
                return
            }
            val seg = Seg(h.seg, u, if (finished) Kind.WORD else Kind.CUT, h.mean, h.start, t - 1, worst = h.worst,
                allPassed = finished && h.nPass == allLetters[u].length && h.absorbed <= 1)
            if (finished) {
                enter(u + 1, h.score, seg)
                enterFiller(u + 1, h.score, seg)
                var skipped: Seg = seg
                for (d in 1..cfg.maxSkip) {
                    val v = u + 1 + d
                    if (v >= nWords) break
                    skipped = Seg(skipped, v - 1, Kind.SKIP, 0f, t, t)
                    enter(v, h.score - cfg.skipPenalty * d, skipped)
                }
            }
            for (v in repeatTargets(u)) {
                enter(v, h.score - cfg.repeatPenalty, Seg(seg, v, Kind.BACK, 0f, t, t, from = u))
            }
            // inside a repeat of an ayah already read to its end, the next ayah's first word may follow any word: the
            // reader repeats its last words to recall what comes next, and the marker must move as soon as it is said
            val f = furthest
            if (u < f && f + 1 < nWords && ayahStart[f + 1] == f + 1 && u >= ayahStart[f]) enter(f + 1, h.score - cfg.resumePenalty, seg)
        }

        for ((k, h) in hyps) {
            val w = k / STRIDE - 1
            val s = k % STRIDE
            if (w >= nWords && s != START && !introOpen) continue // the intro ends once reading reached the range
            when {
                s == START -> { // before the first expected word: silence or anything (isti'adzah, basmalah)
                    // once reading reached the start word this "anything" state is gone: it is cheaper than the filler
                    // and only leads back to the start word, so a long session could lock into it
                    if (furthest < startAt) relax(k, Hyp(h.score + max(lp[off + blank], maxAll - cfg.fillerFrame), null, t))
                    enter(w + 1, h.score, null)
                    if (introOpen) for (p in introStart) enter(p, h.score, null)
                }
                s == FILLER -> {
                    relax(k, Hyp(h.score + fillerEmis, h.seg, h.start))
                    enter(w, h.score, Seg(h.seg, w, Kind.INSERT, 0f, h.start, t - 1))
                    enter(w + 1, h.score, Seg(h.seg, w, Kind.SUBST, Float.NEGATIVE_INFINITY, h.start, t - 1))
                }
                else -> {
                    val word = allLetters[w]; val n = word.length
                    val i = s / 2 // letters done
                    if (h.tok < 0) relax(k, h.gap(h.score + gapEm, speech))
                    else {
                        val e = lp[off + h.tok]
                        relax(k, h.stayRun(h.score + e, e - maxAll))       // the same token continues
                        relax(key(w, 2 * i), h.closed(h.score + gapEm))    // its run is over
                    }
                    if (i < n) {
                        val ts = candTok[tab][w][i]; val ks = candK[tab][w][i]
                        for (c in ts.indices) { // a new token run spelling the next letters (CTC: the same token needs a gap)
                            if (ts[c] == h.tok) continue
                            val e = lp[off + ts[c]]
                            relax(key(w, 2 * (i + ks[c]) + 1), h.run(h.score + e, ts[c], ks[c], e - maxAll))
                        }
                        // a letter the model did not write (connected recitation, its own spelling): pass it
                        relax(key(w, 2 * (i + 1)), h.pass(h.score - passCost(word[i]) + gapEm, passGood(word[i])))
                    }
                    if (i == n) exits(w, h.closed(h.score), true)
                    else if (i >= 1) exits(w, h.closed(h.score), false) // cut mid-word: only repeat targets apply
                }
            }
        }
        // prune and renormalize
        var best = Float.NEGATIVE_INFINITY; var bestK = 0
        for ((k, h) in next) if (h.score > best) { best = h.score; bestK = k }
        val pruned = HashMap<Int, Hyp>()
        for ((k, h) in next) if (h.score >= best - cfg.beam) pruned[k] = h.at(h.score - best)
        hyps = pruned
        frame++

        val bh = pruned[bestK]!!
        val w = bestK / STRIDE - 1
        val s = bestK % STRIDE
        val inFiller = s == FILLER
        val inWord = !inFiller && s != START && w < nWords
        if (inWord && s / 2 >= 1) introOpen = false
        val pos = if (inWord) s / 2 else 0
        if (inWord && pos >= 1) furthest = max(furthest, w)
        return Snapshot(
            frame = t, word = if (s == START || w >= nWords) -1 else w, inFiller = inFiller,
            fillerFrames = if (inFiller) t - bh.start + 1 else 0,
            tokensDone = pos, tokensTotal = if (inWord) allLetters[w].length else 0,
            runningScore = if (inWord && pos >= 1) bh.mean else 0f,
            runningWorst = if (inWord && pos >= 1) bh.worst else 0f,
            trail = bh.seg, furthest = furthest, blankRun = blankRun,
        )
    }

    private fun key(w: Int, s: Int) = (w + 1) * STRIDE + s

    companion object {
        private const val STRIDE = 128   // word states 2 * letters + 1 < 126
        private const val LETTER_PASSED = -10f // a word passed whole is Salah, one letter of five is not
        private const val WEAK_PASSED = -4f    // long vowels (ا و ي) the model often leaves out
        private const val FILLER = 126
        private const val START = 127
        const val HARAKAT = "ًٌٍَُِّْٰٕٓٔۡۥۦ"
    }
}

class AlignConfig(
    val skipPenalty: Float = 8f,
    val maxSkip: Int = 2,
    val repeatPenalty: Float = 6f,
    val repeatBack: Int = 7,
    val resumePenalty: Float = 2f, // from inside a repeat of a finished ayah straight to the next ayah's first word
    val fillerEnter: Float = 4f,
    val fillerFrame: Float = 2.5f, // HarnessTest (natural, repeats and whole-surah sessions included), docs/STATUS.md
    val fillerBlank: Float = 3f,
    val beam: Float = 40f,
    val letterSkip: Float = 2f, // path penalty for a letter the model did not write
    val weakSkip: Float = 1.5f, // ... a long vowel (ا و ي)
    val lenient: Boolean = true, // Lancar: letters close in makhraj match each other (Skeleton.lenient)
)
