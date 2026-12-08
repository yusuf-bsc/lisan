package app.lisan.align

/**
 * Letter skeleton shared by the expected text (imla'i spelling) and the model's tokens (docs/ADR/0010): no harakat,
 * one form per letter. Hamzah seats become their letter (أ إ آ ٱ → ا, ؤ → و, ئ → ي), ى → ي, ة → ه; hamzah on the line,
 * tatweel, the small (khanjariyah) alif, small letters, waqf marks, ▁ and spaces are dropped.
 */
object Skeleton {
    private const val LETTERS = "ابتثجحخدذرزسشصضطظعغفقكلمنهوي"

    fun of(s: String): String = buildString {
        for (c in s) when (c) {
            'ٱ', 'أ', 'إ', 'آ' -> append('ا')
            'ى', 'ئ' -> append('ي')
            'ؤ' -> append('و')
            'ة' -> append('ه')
            else -> if (c in LETTERS) append(c)
        }
    }

    /**
     * Letters close in makhraj that the model (and a learner) mix up, each mapped to its class. The app replaces this
     * with files/logat.json "pairs" at start (perlu ditinjau ustadz); this copy is the fallback and the tests' table.
     */
    var close: Map<Char, Char> = mapOf('ع' to 'ا', 'ح' to 'ه', 'ص' to 'س', 'ث' to 'س', 'ض' to 'د', 'ظ' to 'ذ', 'ز' to 'ذ', 'ط' to 'ت', 'ق' to 'ك',
        'خ' to 'ه', 'غ' to 'ك', 'ش' to 'س', 'ف' to 'ب')

    /** A skeleton with letters close in makhraj merged (e.g. عَمَّ heard as أَمَّ still matches). */
    fun lenient(skeleton: String): String = buildString { for (c in skeleton) append(lenient(c)) }
    fun lenient(c: Char): Char = close[c] ?: c

    /** Long-vowel letters the model often leaves out in connected recitation (cheaper to pass). */
    fun isWeak(c: Char) = c == 'ا' || c == 'و' || c == 'ي'
}
