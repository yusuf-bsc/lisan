package app.lisan

import app.lisan.tajwid.TajwidCheck
import app.lisan.tajwid.WhisperMel
import app.lisan.tajwid.splitForModel
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class TajwidTest {
    // faster-whisper FeatureExtractor(padding=0) on the same tone (tajweed-v2's training frontend)
    @Test fun melMatchesFasterWhisper() {
        val x = FloatArray(8000) { val t = it / 16000.0; (0.3 * sin(2 * PI * 440 * t) + 0.2 * sin(2 * PI * 1200 * t)).toFloat() }
        val mel = WhisperMel()
        val t = mel.frames(x.size); val m = mel.compute(x)
        assertEquals(50, t)
        for ((row, col, want) in listOf(Triple(0, 0, 0.91848987), Triple(10, 25, 1.2378136), Triple(40, 25, -0.6727207),
            Triple(79, 49, -0.48219419), Triple(5, 49, 0.43598819)))
            assertTrue(abs(m[row * t + col] - want) < 1e-4, "mel[$row][$col] = ${m[row * t + col]}, want $want")
    }

    // a 70 s ayah with quiet breaths every ~20 s: pieces <= 28 s, each cut inside a quiet stretch
    @Test fun longAyahIsCutAtPauses() {
        val pcm = FloatArray(70 * 16000) { i -> if ((i / 16000) % 20 == 19) 0f else 0.3f * sin(i * 0.05).toFloat() }
        val parts = splitForModel(pcm)
        assertEquals(pcm.size, parts.sumOf { it.last - it.first + 1 })
        assertTrue(parts.all { it.last - it.first + 1 <= 28 * 16000 }, parts.toString())
        assertTrue(parts.dropLast(1).all { (it.last + 1) / 16000 % 20 == 19 }, "cuts in the quiet seconds: $parts")
    }

    private val check = TajwidCheck("""{"phonemes":["∅"],"ayat":{
        "112:1":{"ph":"قُلهُوَللَااهُءَحَدڇ","rules":[[18,20,"qalqalah","قلقلة",4]]},
        "78:40":{"ph":"ءِننننَااااءَںںںذَرنَا","rules":[[2,6,"ghunnah","نون مشددة",1],[13,16,"ikhfa","إخفاء حقيقي",2]]},
        "104:1":{"ph":"هُمَزَه","rules":[[6,7,"ta_marbutah","التاء المربوطة عند الوقف",4]]}}}""")

    @Test fun notesOnlyWhereTheRuleIsMissing() {
        assertTrue(check.notes("112:1", "قُلهُوَللَااهُءَحَدڇ").isEmpty())
        assertEquals(listOf("qalqalah"), check.notes("112:1", "قُلهُوَللَااهُءَحَد").map { it.kind })
        assertTrue(check.notes("78:40", "ءِننننَااااءَںںںذَرنَا").isEmpty())
        assertEquals(listOf("ghunnah", "ikhfa"), check.notes("78:40", "ءِنَااااءَنذَرنَا").map { it.kind })
        assertEquals(listOf("ta_marbutah"), check.notes("104:1", "هُمَزَت").map { it.kind })
        assertEquals(4, check.notes("104:1", "هُمَزَت").single().word)
    }
}
