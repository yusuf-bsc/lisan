package app.lisan

import app.lisan.data.Mushaf
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class MushafTest {
    private fun juz(page: Int, surah: Int, ids: IntRange, mut: String = "") = """{"pages":[$page],
        "surahs":[{"id":$surah,"name_arabic":"x","name":"S$surah","name_id":"x","verses":9}],"header_lines":[],
        "words":[${ids.joinToString(",") { """{"id":$it,"verse_key":"$surah:${it - ids.first + 1}","position":1,"page_number":$page,
        "line_number":1,"char_type_name":"word","code_v2":"x","text_uthmani":"w","hizb":${if (surah == 2) 1 else 59}}""" }}]$mut}"""

    // a downloaded juz before the bundled juz 30: reading order, juz from the hizb, mutasyabihat both ways
    @Test fun packagesMergeInReadingOrder() {
        val m = Mushaf(listOf(juz(2, 2, 10..12, ""","mutasyabihat":[["2:1","2:3"]]"""), juz(582, 78, 100..101)))
        assertEquals(listOf(2, 582), m.pages)
        assertEquals(listOf("10", "11", "12", "100", "101"), m.words.map { it.id })
        assertEquals(listOf(1, 1, 1, 30, 30), m.words.map { it.juz })
        assertTrue(m.isMutasyabihat("2:3", "2:1"))
        assertFalse(m.isMutasyabihat("2:1", "2:2"))
    }
}
