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

    /** Long-vowel letters the model often leaves out in connected recitation (cheaper to pass). */
    fun isWeak(c: Char) = c == 'ا' || c == 'و' || c == 'ي'
}
