package app.lisan.align

import kotlin.math.max
import kotlin.math.min

/**
 * Online CTC Viterbi over the expected words (verification, not free recognition).
 *
 * States per word w with tokens e1..ek: CTC topology b0 e1 b1 .. ek bk (s = 0..2k), plus one filler state
 * per word slot (speech that is not the expected word: substitution if it exits to w+1, insertion if it exits to w).
 * Word exits go to: next word, skip 1–2 words (deletion), repeat targets (§5.5), or the filler slot.
 * Each word carries goodness scores: per token, the best (log p(expected) − log p(best)) over its frames.
 * [Seg.worst] is the worst token (sensitive: Ragu); [Seg.score] is the mean token goodness used for Salah, so one or
 * two tokens swallowed in connected recitation (wasl, alif lam) do not make a correctly read word wrong.
 * 0 = the model heard exactly the expected tokens.
 */
class Aligner(
    private val tokens: List<IntArray>,   // expected tokens per word, reading order
    private val ayahStart: IntArray,      // index of the first word of each word's ayah
    private val blank: Int,
    vocab: List<String>,
    var cfg: AlignConfig = AlignConfig(),
) {
    enum class Kind { WORD, SUBST, INSERT, SKIP, BACK, CUT }

    /** Finished piece of the path, newest first (persistent list shared between hypotheses). */
    class Seg(val prev: Seg?, val word: Int, val kind: Kind, val score: Float, val start: Int, val end: Int, val from: Int = -1,
              val worst: Float = score)

    private class Hyp(
        val score: Float, val seg: Seg?, val start: Int,
        val tokBest: Float, val wordMin: Float,       // current token's best goodness, worst finished token
        val wordSum: Float = 0f, val nTok: Int = 0,   // sum and count of finished tokens
    ) {
        fun stay(score: Float, tokBest: Float = this.tokBest) = Hyp(score, seg, start, tokBest, wordMin, wordSum, nTok)
        /** Next token starts; the current one (if any) is finished. */
        fun nextToken(score: Float, tok: Float, finishCurrent: Boolean): Hyp {
            if (!finishCurrent) return Hyp(score, seg, start, tok, wordMin, wordSum, nTok)
            return Hyp(score, seg, start, tok, min(wordMin, tokBest), wordSum + tokBest, nTok + 1)
        }
        val worst get() = min(wordMin, tokBest)
        // mean token goodness: on natural recitation it halves false Salah vs the worst token at equal recall (STATUS.md)
        val mean get() = (wordSum + tokBest) / (nTok + 1)
    }

    /** What the best path says after a frame. */
    class Snapshot(
        val frame: Int,
        val word: Int,              // word being read, -1 before the first word
        val inFiller: Boolean,
        val fillerFrames: Int,
        val tokensDone: Int,        // tokens of [word] reached
        val tokensTotal: Int,
        val runningScore: Float,    // mean token goodness so far in [word] (0 = clean), as Seg.score
        val runningWorst: Float,    // worst token so far in [word]
        val trail: Seg?,
        val furthest: Int,
        val blankRun: Int,          // consecutive blank-dominant frames
    )

    private val nWords = tokens.size
    private val letterGroup: Array<IntArray>   // tokens with the same letters ignoring harakat (Lancar)
    private val harakatOnly: BooleanArray
    private var hyps = HashMap<Int, Hyp>()
    private var frame = 0
    private val argmax = ArrayList<Int>()
    var furthest = -1; private set
    private var blankRun = 0
    private var rangeStart = 0

    init {
        val skel = vocab.map { it.filter { c -> c !in HARAKAT } }
        harakatOnly = BooleanArray(vocab.size + 1) { it < vocab.size && skel[it].replace("▁", "").isEmpty() }
        val bySkel = vocab.indices.groupBy { skel[it] }
        letterGroup = Array(vocab.size) { bySkel[skel[it]]!!.toIntArray() }
        reset(0)
    }

    /** Start (or restart after a position jump) expecting word [at] next. */
    fun reset(at: Int, keepFurthest: Boolean = false) {
        hyps = HashMap()
        rangeStart = if (keepFurthest) rangeStart else at
        if (!keepFurthest) furthest = at - 1
        hyps[key(at - 1, START)] = Hyp(0f, null, frame, 0f, 0f)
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

        // Lancar: any token with the same letters counts (harakat ignored)
        fun emis(e: Int): Float = if (cfg.strict) lp[off + e]
            else { var m = Float.NEGATIVE_INFINITY; for (g in letterGroup[e]) m = max(m, lp[off + g]); m }
        fun tokScore(e: Int): Float = if (!cfg.strict && harakatOnly[e]) 0f else emis(e) - maxAll
        fun relax(k: Int, h: Hyp) { val o = next[k]; if (o == null || h.score > o.score) next[k] = h }

        // enter word v at frame t (state 0 = leading blank, 1 = first token)
        fun enter(v: Int, base: Float, seg: Seg?) {
            if (v < 0 || v >= nWords) return
            relax(key(v, 0), Hyp(base + lp[off + blank], seg, t, 0f, 0f))
            val e = tokens[v][0]
            relax(key(v, 1), Hyp(base + emis(e), seg, t, tokScore(e), 0f))
        }
        fun enterFiller(v: Int, base: Float, seg: Seg?) {
            if (v < 0 || v >= nWords) return
            relax(key(v, FILLER), Hyp(base - cfg.fillerEnter + fillerEmis, seg, t, 0f, 0f))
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
            val seg = Seg(h.seg, u, if (finished) Kind.WORD else Kind.CUT, h.mean, h.start, t - 1, worst = h.worst)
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
        }

        for ((k, h) in hyps) {
            val w = k / STRIDE - 1
            val s = k % STRIDE
            when {
                s == START -> { // before the first expected word: silence or anything (isti'adzah, basmalah)
                    relax(k, Hyp(h.score + max(lp[off + blank], maxAll - cfg.fillerFrame), null, t, 0f, 0f))
                    enter(w + 1, h.score, null)
                }
                s == FILLER -> {
                    relax(k, Hyp(h.score + fillerEmis, h.seg, h.start, 0f, 0f))
                    enter(w, h.score, Seg(h.seg, w, Kind.INSERT, 0f, h.start, t - 1))
                    enter(w + 1, h.score, Seg(h.seg, w, Kind.SUBST, Float.NEGATIVE_INFINITY, h.start, t - 1))
                }
                else -> {
                    val tk = tokens[w]
                    val last = 2 * tk.size
                    // stay
                    if (s % 2 == 0) relax(k, h.stay(h.score + lp[off + blank]))
                    else { val e = tk[s / 2]; relax(k, h.stay(h.score + emis(e), max(h.tokBest, tokScore(e)))) }
                    // advance to the next token (from blank s even -> s+1, or token -> token skipping the blank)
                    for (ns in intArrayOf(s + 1, s + 2)) {
                        if (ns > last || ns % 2 == 0 && ns == s + 2) continue
                        if (ns % 2 == 1) {
                            val e = tk[ns / 2]
                            if (ns == s + 2 && s % 2 == 1 && tk[s / 2] == e) continue // CTC: repeated token needs a blank
                            relax(key(w, ns), h.nextToken(h.score + emis(e), tokScore(e), finishCurrent = s >= 1))
                        } else relax(key(w, ns), h.stay(h.score + lp[off + blank]))
                    }
                    if (s >= last - 1) exits(w, h, true)
                    else if (s >= 1) exits(w, h, false) // cut mid-word: only repeat targets apply
                }
            }
        }
        // prune and renormalize
        var best = Float.NEGATIVE_INFINITY; var bestK = 0
        for ((k, h) in next) if (h.score > best) { best = h.score; bestK = k }
        val pruned = HashMap<Int, Hyp>()
        for ((k, h) in next) if (h.score >= best - cfg.beam) pruned[k] = h.stay(h.score - best)
        hyps = pruned
        frame++

        val bh = pruned[bestK]!!
        val w = bestK / STRIDE - 1
        val s = bestK % STRIDE
        val inFiller = s == FILLER
        if (!inFiller && s != START && s >= 1) furthest = max(furthest, w)
        val tokensDone = if (s == START || inFiller) 0 else (s + 1) / 2
        return Snapshot(
            frame = t, word = if (s == START) -1 else w, inFiller = inFiller,
            fillerFrames = if (inFiller) t - bh.start + 1 else 0,
            tokensDone = tokensDone, tokensTotal = if (w in 0 until nWords) tokens[w].size else 0,
            runningScore = if (s >= 1 && !inFiller && s != START) bh.mean else 0f,
            runningWorst = if (s >= 1 && !inFiller && s != START) bh.worst else 0f,
            trail = bh.seg, furthest = furthest, blankRun = blankRun,
        )
    }

    private fun key(w: Int, s: Int) = (w + 1) * STRIDE + s

    companion object {
        private const val STRIDE = 128
        private const val FILLER = 126
        private const val START = 127
        const val HARAKAT = "ًٌٍَُِّْٰٕٓٔۡۥۦ"
    }
}

class AlignConfig(
    val strict: Boolean = true,
    val skipPenalty: Float = 8f,
    val maxSkip: Int = 2,
    val repeatPenalty: Float = 6f,
    val repeatBack: Int = 7,
    val fillerEnter: Float = 4f,
    val fillerFrame: Float = 2.5f, // HarnessTest grid (natural recitation included), docs/STATUS.md
    val fillerBlank: Float = 3f,
    val beam: Float = 40f,
)
