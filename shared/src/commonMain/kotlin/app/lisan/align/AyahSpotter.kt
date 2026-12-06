package app.lisan.align

import kotlin.math.max

/**
 * Where did the reciter go after leaving the expected words (§5.3)? Scores the first words of every ayah in the range
 * against the full log-probs since the deviation (CTC Viterbi, free end), relative to "any speech". Reacts about a
 * second earlier than token-trigram voting, which needs several correctly decoded tokens first (docs/STATUS.md).
 */
class AyahSpotter(private val tokens: List<IntArray>, ayahStarts: List<Int>, private val blank: Int, private val prefixWords: Int = 4) {
    // candidates: every ayah start, plus one slot for the expected continuation (set at reset)
    private val starts = (ayahStarts + 0).toIntArray()
    private val labels = arrayOfNulls<IntArray>(starts.size)
    private val tokenWord = arrayOfNulls<IntArray>(starts.size)
    private val dp = arrayOfNulls<FloatArray>(starts.size)
    private var free = 0f
    var frames = 0; private set

    init { for (c in starts.indices) build(c, starts[c]) }

    private fun build(c: Int, start: Int) {
        starts[c] = start
        val ws = start until minOf(start + prefixWords, tokens.size)
        val tk = ws.flatMap { tokens[it].toList() }
        labels[c] = IntArray(2 * tk.size + 1) { s -> if (s % 2 == 0) blank else tk[s / 2] }
        tokenWord[c] = ws.flatMap { w -> List(tokens[w].size) { w - start } }.toIntArray()
        dp[c] = FloatArray(labels[c]!!.size) { NEG }
    }

    /** Start scoring at the next frame, with [expected] (word index) as the on-track candidate. */
    fun reset(expected: Int) {
        build(starts.size - 1, expected.coerceIn(0, tokens.size - 1))
        for (d in dp) d!!.fill(NEG); free = 0f; frames = 0
    }

    /** The winner is the expected continuation, not a different ayah. */
    fun isExpected(hit: Pair<Int, Int>) = hit.first == starts.last()

    fun step(lp: FloatArray, off: Int) {
        var mx = Float.NEGATIVE_INFINITY
        for (k in 0..blank) mx = max(mx, lp[off + k])
        for (c in starts.indices) {
            val lab = labels[c]!!; val d = dp[c]!!
            if (frames == 0) { d[0] = lp[off + blank]; d[1] = lp[off + lab[1]]; continue }
            var s = lab.size - 1
            while (s >= 0) { // in place, high to low: d[s-1], d[s-2] still hold the previous frame
                var v = d[s]
                if (s > 0) v = max(v, d[s - 1])
                if (s > 1 && lab[s] != blank && lab[s] != lab[s - 2]) v = max(v, d[s - 2])
                d[s] = v + lp[off + lab[s]]
                s--
            }
        }
        free += mx; frames++
    }

    /** Ayah start (word index) and the words of it already completed, when one candidate leads clearly. */
    fun best(margin: Float = 3f, minTokens: Int = 2): Pair<Int, Int>? {
        val v = FloatArray(starts.size); val at = IntArray(starts.size)
        var c1 = -1
        for (c in starts.indices) {
            val d = dp[c]!!
            var bs = 0; for (s in d.indices) if (d[s] > d[bs]) bs = s
            v[c] = d[bs] - free; at[c] = bs
            if (c1 < 0 || v[c] > v[c1]) c1 = c
        }
        val b1 = v[c1]; val s1 = at[c1]
        var b2 = NEG // runner-up at a different position (the expected slot can duplicate an ayah start)
        for (c in starts.indices) if (starts[c] != starts[c1] && v[c] > b2) b2 = v[c]
        val reached = (s1 + 1) / 2
        if (c1 < 0 || reached < minTokens || b1 - b2 < margin) return null
        // words fully passed: the token after the last reached one starts a new word
        val tw = tokenWord[c1]!!
        val done = if (reached >= tw.size) tw.last() + 1 else tw[reached]
        return starts[c1] to done
    }

    private companion object { const val NEG = -1e9f }
}
