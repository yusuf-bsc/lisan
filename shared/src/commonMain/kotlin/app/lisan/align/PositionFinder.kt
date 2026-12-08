package app.lisan.align

/**
 * Finds where the reciter is from recently heard tokens: token-trigram index over the bundled range,
 * votes on the alignment offset. Used at session start and for far jumps (§5.3).
 */
class PositionFinder(tokens: List<IntArray>) {
    private val flatWord: IntArray
    private val flat: IntArray
    private val index = HashMap<Long, MutableList<Int>>()

    init {
        val w = ArrayList<Int>(); val f = ArrayList<Int>()
        tokens.forEachIndexed { i, tk -> for (t in tk) { w += i; f += t } }
        flatWord = w.toIntArray(); flat = f.toIntArray()
        for (p in 0..flat.size - N) index.getOrPut(gram(flat, p)) { ArrayList() } += p
    }

    class Hit(val word: Int, val votes: Int, val runnerUpVotes: Int)

    /** Word index where [heard] ends, or null if fewer than [minVotes] trigrams agree. */
    fun find(heard: IntArray, minVotes: Int = 3): Hit? {
        if (heard.size < N) return null
        val votes = HashMap<Int, Int>()
        for (q in 0..heard.size - N) {
            val occ = index[gram(heard, q)] ?: continue
            if (occ.size > 40) continue // too common to locate anything
            for (p in occ) votes.merge(p - q, 1, Int::plus)
        }
        // neighbouring offsets (insertions/deletions in the heard stream) vote together
        val smooth = votes.keys.associateWith { o -> (-1..1).sumOf { votes[o + it] ?: 0 } }
        val ranked = smooth.entries.sortedByDescending { it.value }
        val best = ranked.firstOrNull() ?: return null
        if (best.value < minVotes) return null
        val far = ranked.firstOrNull { kotlin.math.abs(it.key - best.key) > heard.size }
        // two places fit as well (ٱلْجِبَالُ: An-Naba 78:20 and Al-Qari'ah 101:5): the heard words do not say where
        if (far != null && far.value >= best.value) return null
        val end = (best.key + heard.size - 1).coerceIn(0, flat.size - 1)
        return Hit(flatWord[end], best.value, far?.value ?: 0)
    }

    private fun gram(a: IntArray, p: Int): Long = (a[p].toLong() shl 22) or (a[p + 1].toLong() shl 11) or a[p + 2].toLong()

    companion object { const val N = 3 }
}

/** Two ayahs look alike (mutasyabihat) when their letter skeletons are mostly equal. */
fun similarAyah(a: String, b: String): Boolean {
    val x = a.filter { it !in Aligner.HARAKAT }; val y = b.filter { it !in Aligner.HARAKAT }
    if (x.isEmpty() || y.isEmpty()) return false
    val d = IntArray(y.length + 1) { it }
    for (i in 1..x.length) {
        var p = d[0]; d[0] = i
        for (j in 1..y.length) { val tmp = d[j]; d[j] = minOf(d[j] + 1, d[j - 1] + 1, p + if (x[i - 1] == y[j - 1]) 0 else 1); p = tmp }
    }
    return 1.0 - d[y.length].toDouble() / maxOf(x.length, y.length) >= 0.6
}
