package app.lisan.align

import kotlin.math.max

/**
 * Where did the reciter go after leaving the expected words (§5.3)? Scores the first words of every ayah in the range,
 * and the expected continuation, against the full log-probs since the last confirmed word, relative to "any speech".
 * Same letter matching as [Aligner] (imla'i skeleton, a token may spell several letters, harakat are gaps, a letter
 * the model did not write is passed), so it finds the ayah as soon as a few letters fit (docs/ADR/0011).
 */
class AyahSpotter(
    private val words: List<String>,        // letter skeleton per word of the range
    ayahStarts: List<Int>,
    private val blank: Int,
    vocab: List<String>,
    private val prefixWords: Int = 4,
) {
    var lenient = true // Lancar letter classes, as the aligner
    private val starts = (ayahStarts + 0).toIntArray() // last slot: the expected continuation (set at reset)
    private val gap: IntArray
    private val bySkel: Array<Map<String, IntArray>>
    private val maxLen: Int
    private val cLetters = arrayOfNulls<String>(starts.size)  // original letters (pass costs)
    private val cWordEnd = arrayOfNulls<IntArray>(starts.size) // letter count at the end of each word
    private val cTok = Array(2) { arrayOfNulls<Array<IntArray>>(starts.size) }
    private val cK = Array(2) { arrayOfNulls<Array<IntArray>>(starts.size) }
    private val g = arrayOfNulls<FloatArray>(starts.size)     // between runs after i letters
    private val r = arrayOfNulls<FloatArray>(starts.size)     // in a token run ending at i letters
    private val tid = arrayOfNulls<IntArray>(starts.size)
    private var free = 0f
    var frames = 0; private set
    private var ng = FloatArray(0); private var nr = FloatArray(0); private var nt = IntArray(0) // scratch, reused

    init {
        val skel = vocab.map { Skeleton.of(it) }
        gap = vocab.indices.filter { skel[it].isEmpty() }.toIntArray()
        bySkel = Array(2) { m -> vocab.indices.filter { skel[it].isNotEmpty() }
            .groupBy { if (m == 1) Skeleton.lenient(skel[it]) else skel[it] }.mapValues { it.value.toIntArray() } }
        maxLen = bySkel[0].keys.maxOf { it.length }
        for (c in starts.indices) build(c, starts[c])
    }

    private fun build(c: Int, start: Int) {
        starts[c] = start
        val ws = (start until minOf(start + prefixWords, words.size)).map { words[it] }
        val l = ws.joinToString("")
        cLetters[c] = l
        cWordEnd[c] = ws.runningFold(0) { a, w -> a + w.length }.drop(1).toIntArray()
        for (m in 0..1) {
            val lm = if (m == 1) Skeleton.lenient(l) else l
            val tok = Array(lm.length) { i -> (1..minOf(maxLen, lm.length - i)).flatMap { k -> bySkel[m][lm.substring(i, i + k)]?.toList().orEmpty() }.toIntArray() }
            val ks = Array(lm.length) { i -> (1..minOf(maxLen, lm.length - i)).flatMap { k -> List(bySkel[m][lm.substring(i, i + k)]?.size ?: 0) { k } }.toIntArray() }
            cTok[m][c] = tok; cK[m][c] = ks
        }
        g[c] = FloatArray(l.length + 1) { NEG }; r[c] = FloatArray(l.length + 1) { NEG }; tid[c] = IntArray(l.length + 1) { -1 }
        if (l.length + 1 > ng.size) { ng = FloatArray(l.length + 1); nr = FloatArray(l.length + 1); nt = IntArray(l.length + 1) }
    }

    /** Start scoring at the next frame, with [expected] (word index) as the on-track candidate. */
    fun reset(expected: Int) {
        build(starts.size - 1, expected.coerceIn(0, words.size - 1))
        for (c in starts.indices) { g[c]!!.fill(NEG); r[c]!!.fill(NEG); tid[c]!!.fill(-1) }
        free = 0f; frames = 0
    }

    /** The winner is the expected continuation, not a different ayah. */
    fun isExpected(hit: Pair<Int, Int>) = hit.first == starts.last()

    fun step(lp: FloatArray, off: Int) {
        var mx = Float.NEGATIVE_INFINITY
        for (k in 0..blank) mx = max(mx, lp[off + k])
        var gapEm = lp[off + blank]
        for (t in gap) gapEm = max(gapEm, lp[off + t])
        val m = if (lenient) 1 else 0
        for (c in starts.indices) {
            val l = cLetters[c]!!; val n = l.length
            val gc = g[c]!!; val rc = r[c]!!; val tc = tid[c]!!
            val tok = cTok[m][c]!!; val ks = cK[m][c]!!
            if (frames == 0) {
                gc[0] = gapEm
                for (j in tok[0].indices) { val v = lp[off + tok[0][j]]; if (v > rc[ks[0][j]]) { rc[ks[0][j]] = v; tc[ks[0][j]] = tok[0][j] } }
                continue
            }
            ng.fill(NEG, 0, n + 1); nr.fill(NEG, 0, n + 1); nt.fill(-1, 0, n + 1)
            for (i in 0..n) {
                val from = max(gc[i], rc[i])
                if (from <= NEG / 2) continue
                ng[i] = max(ng[i], from + gapEm)
                if (tc[i] >= 0 && rc[i] + lp[off + tc[i]] > nr[i]) { nr[i] = rc[i] + lp[off + tc[i]]; nt[i] = tc[i] } // the run goes on
                if (i < n) {
                    for (j in tok[i].indices) {
                        val t = tok[i][j]; val src = if (t == tc[i]) gc[i] else from // CTC: the same token needs a gap
                        val v = src + lp[off + t]; val e = i + ks[i][j]
                        if (v > nr[e]) { nr[e] = v; nt[e] = t }
                    }
                    // a letter the model did not write may be passed, but not the first one: a real ayah start is heard
                    // from its start (otherwise a lone word of another ayah, said by mistake, looks like a jump there)
                    if (i > 0 || Skeleton.isWeak(l[0])) ng[i + 1] = max(ng[i + 1], from - (if (Skeleton.isWeak(l[i])) WEAK_PASS else LETTER_PASS) + gapEm)
                }
            }
            ng.copyInto(gc, 0, 0, n + 1); nr.copyInto(rc, 0, 0, n + 1); nt.copyInto(tc, 0, 0, n + 1)
        }
        free += mx; frames++
    }

    /** Ayah start (word index) and the words of it already said, when one candidate leads clearly. */
    fun best(margin: Float = 3f, minLetters: Int = 3): Pair<Int, Int>? {
        val v = FloatArray(starts.size); val at = IntArray(starts.size)
        var c1 = -1
        for (c in starts.indices) {
            val gc = g[c]!!; val rc = r[c]!!
            var bi = 0; var bv = NEG
            for (i in gc.indices) { val x = max(gc[i], rc[i]); if (x > bv) { bv = x; bi = i } }
            v[c] = bv - free; at[c] = bi
            if (c1 < 0 || v[c] > v[c1]) c1 = c
        }
        var b2 = NEG // runner-up at a different position (the expected slot can duplicate an ayah start)
        for (c in starts.indices) if (starts[c] != starts[c1] && v[c] > b2) b2 = v[c]
        if (at[c1] < minLetters || v[c1] - b2 < margin) return null
        return starts[c1] to cWordEnd[c1]!!.count { it <= at[c1] }
    }

    private companion object {
        const val NEG = -1e9f
        const val LETTER_PASS = 2f
        const val WEAK_PASS = 1.5f
    }
}
