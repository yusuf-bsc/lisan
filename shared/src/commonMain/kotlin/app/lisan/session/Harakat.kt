package app.lisan.session

private fun isMark(c: Char) = c in 'ً'..'ٟ' || c == 'ٰ' || c in 'ۖ'..'ۭ'

/** Letter + its harakat, in reading order. */
fun clusters(s: String): List<String> {
    val out = ArrayList<String>()
    for (c in s) if (isMark(c) && out.isNotEmpty()) out[out.size - 1] += c else if (!c.isWhitespace()) out += c.toString()
    return out
}

class HarakatDiff(val heard: String, val expected: String, val name: String)

/** First letter whose harakat differ between what was heard and what is written. */
fun harakatDiff(heard: String, expected: String): HarakatDiff? {
    val h = clusters(heard); val e = clusters(expected)
    for (i in 0 until minOf(h.size, e.size)) {
        if (h[i][0] != e[i][0]) return null
        if (h[i] != e[i]) return HarakatDiff(h[i], e[i], harakatName(e[i].drop(1)))
    }
    return null
}

fun harakatName(marks: String): String = when {
    'ّ' in marks -> "syaddah"
    'ً' in marks -> "fathatain"
    'ٌ' in marks -> "dhammatain"
    'ٍ' in marks -> "kasratain"
    'َ' in marks -> "fathah"
    'ُ' in marks -> "dhammah"
    'ِ' in marks -> "kasrah"
    'ْ' in marks || 'ۡ' in marks -> "sukun"
    else -> "tanpa harakat"
}
