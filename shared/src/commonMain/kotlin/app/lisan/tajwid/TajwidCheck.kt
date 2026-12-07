package app.lisan.tajwid

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One automatic tajwid note on a word of an ayah (never a verdict: the summary says it can be wrong). */
data class TajwidNote(val verseKey: String, val word: Int, val kind: String, val nameAr: String)

/** tajweed-v2 (Hisnlabs, Apache-2.0) on one ayah's audio: log-probs [frames × vocab] over the Quran phonetic script. */
interface TajwidModel {
    /** [mel] = [80 × t] mel-major (t even); returns log-probs [frames × vocab] and frames. */
    fun run(mel: FloatArray, t: Int): Pair<FloatArray, Int>
}

/**
 * Per-ayah tajwid notes (docs/ADR/0015): the model's phonetic script against the reference of files/tajwid30.json
 * (tools/make_tajwid.py), aligned letter by letter. Checked: obligatory madd heard short, ghunnah, ikhfa (heard as
 * izhar), qalqalah, ta marbutah at waqf heard as ت. Same rules as tools/tajwid_check.py (2 false notes in 86 rules on
 * correct recitation, 80 ayat).
 */
class TajwidCheck(jsons: List<String>) { // juz 30 (bundled) and the downloaded packages' tajwid.json
    constructor(json: String) : this(listOf(json))
    private class Ref(val ph: String, val rules: List<Rule>)
    private class Rule(val s: Int, val e: Int, val kind: String, val nameAr: String, val word: Int)

    val vocab: List<String>
    private val ayat: Map<String, Ref>

    init {
        val os = jsons.map { Json.parseToJsonElement(it).jsonObject }
        vocab = os.first()["phonemes"]!!.jsonArray.map { it.jsonPrimitive.content }
        ayat = os.flatMap { it["ayat"]!!.jsonObject.entries }.associate { (k, v) -> k to v }.mapValues { (_, v) ->
            val a = v.jsonObject
            Ref(a["ph"]!!.jsonPrimitive.content, a["rules"]!!.jsonArray.map { r -> r.jsonArray.let {
                Rule(it[0].jsonPrimitive.int, it[1].jsonPrimitive.int, it[2].jsonPrimitive.content, it[3].jsonPrimitive.content, it[4].jsonPrimitive.int) } })
        }
    }

    fun covers(verseKey: String) = ayat[verseKey]?.rules?.isNotEmpty() == true

    /** Greedy CTC text of log-probs [frames × vocab] (index 0 = blank). */
    fun decode(lp: FloatArray, frames: Int): String = buildString {
        val v = vocab.size; var last = -1
        for (f in 0 until frames) {
            var am = 0; for (k in 1 until v) if (lp[f * v + k] > lp[f * v + am]) am = k
            if (am != 0 && am != last) append(vocab[am])
            last = am
        }
    }

    fun notes(verseKey: String, heard: String): List<TajwidNote> {
        val ref = ayat[verseKey] ?: return emptyList()
        val a = align(ref.ph, heard)
        return ref.rules.filter { r ->
            val got = (r.s until r.e).map { a[it] }
            when (r.kind) {
                "madd_long" -> got.count { it != null && it in MADD } <= 2
                "ghunnah" -> got.indices.count { got[it] == ref.ph[r.s + it] } < 2
                "ikhfa" -> got.none { it == 'ں' || it == '۾' }
                "qalqalah" -> 'ڇ' !in got
                "ta_marbutah" -> got.lastOrNull() == 'ت'
                else -> false
            }
        }.map { TajwidNote(verseKey, it.word, it.kind, it.nameAr) }
    }

    /** For each reference letter: the heard letter aligned to it (match or substitution), or null (not heard). */
    private fun align(ref: String, hyp: String): Array<Char?> {
        val n = ref.length; val m = hyp.length
        val d = Array(n + 1) { i -> IntArray(m + 1) { j -> if (i == 0) j else if (j == 0) i else 0 } }
        for (i in 1..n) for (j in 1..m)
            d[i][j] = minOf(d[i - 1][j] + 1, d[i][j - 1] + 1, d[i - 1][j - 1] + if (ref[i - 1] == hyp[j - 1]) 0 else 1)
        val out = arrayOfNulls<Char>(n); var i = n; var j = m
        while (i > 0 && j > 0) when {
            d[i][j] == d[i - 1][j - 1] + (if (ref[i - 1] == hyp[j - 1]) 0 else 1) -> { out[i - 1] = hyp[j - 1]; i--; j-- }
            d[i][j] == d[i - 1][j] + 1 -> i--
            else -> j--
        }
        return out
    }

    private companion object {
        const val MADD = "اۦۥ"
    }
}

/**
 * Pieces of at most [maxS] seconds for tajweed-v2 (trained on clips up to 30 s), cut at the quietest 80 ms of the last
 * third of each piece: a long ayah is read with breath pauses, so a cut there splits no letter.
 */
fun splitForModel(pcm: FloatArray, maxS: Int = 28): List<IntRange> {
    val max = maxS * 16000; val win = 1280
    val out = ArrayList<IntRange>(); var a = 0
    while (pcm.size - a > max) {
        var best = a + max; var bestE = Float.MAX_VALUE
        var s = a + max * 2 / 3
        while (s + win <= a + max) {
            var e = 0f; for (i in s until s + win) e += pcm[i] * pcm[i]
            if (e < bestE) { bestE = e; best = s + win / 2 }
            s += win
        }
        out += a until best; a = best
    }
    out += a until pcm.size
    return out
}

/** What a note says in the summary (heard, not judged). */
fun TajwidNote.text() = when (kind) {
    "madd_long" -> "mad terdengar pendek"
    "ghunnah" -> "ghunnah terdengar kurang"
    "ikhfa" -> "terdengar jelas (izhar), bukan samar"
    "qalqalah" -> "qalqalah tidak terdengar"
    "ta_marbutah" -> "saat waqaf terdengar ت, bukan ه"
    else -> kind
}

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
suspend fun loadTajwid(packs: List<String> = emptyList()) = TajwidCheck(listOf(app.lisan.res.Res.readBytes("files/tajwid30.json").decodeToString()) + packs)
