package app.lisan

import app.lisan.data.Waktu
import app.lisan.data.jadwal
import app.lisan.data.kota
import app.lisan.data.waktuSekarang
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.LocalDate
import kotlinx.datetime.LocalDateTime
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.toInstant
import kotlinx.datetime.toLocalDateTime
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class WaktuTest {
    private val wib = FixedOffsetTimeZone(UtcOffset(hours = 7))
    private fun at(h: Int, m: Int, d: Int = 8) = LocalDateTime(2026, 12, d, h, m).toInstant(wib)
    private fun hm(i: kotlinx.datetime.Instant) = i.toLocalDateTime(wib).let { it.hour * 60 + it.minute }

    // Jakarta in early December (Kemenag tables): Subuh ~04:00, Terbit ~05:20, Zhuhur ~11:45, Ashar ~15:10,
    // Maghrib ~17:55, Isya ~19:10 WIB; the library must land within 10 minutes of these
    @Test fun jakartaTimesAreSane() {
        val t = jadwal(kota("Jakarta"), LocalDate(2026, 12, 8))
        println("Jakarta 8-12-2026: " + listOf(t.fajr, t.sunrise, t.dhuhr, t.asr, t.maghrib, t.isha).joinToString { it.toLocalDateTime(wib).time.toString() })
        for ((got, want) in listOf(t.fajr to 4 * 60, t.sunrise to 5 * 60 + 20, t.dhuhr to 11 * 60 + 45, t.asr to 15 * 60 + 10,
            t.maghrib to 17 * 60 + 55, t.isha to 19 * 60 + 10))
            assertTrue(kotlin.math.abs(hm(got) - want) <= 10, "${got.toLocalDateTime(wib)} vs ${want / 60}:${want % 60}")
    }

    @Test fun periodsFollowTheDay() {
        val j = kota("Jakarta")
        assertEquals(Waktu.SUBUH to false, waktuSekarang(at(4, 30), j))
        assertEquals(Waktu.ZHUHUR to true, waktuSekarang(at(8, 0), j))   // Dhuha
        assertEquals(Waktu.ZHUHUR to false, waktuSekarang(at(13, 0), j))
        assertEquals(Waktu.ASHAR to false, waktuSekarang(at(16, 0), j))
        assertEquals(Waktu.MAGHRIB to false, waktuSekarang(at(18, 30), j))
        assertEquals(Waktu.ISYA to false, waktuSekarang(at(21, 0), j))
        // last third: Maghrib ~17:57 + 2/3 x (Subuh ~04:00 - Maghrib) ~ 00:40
        assertEquals(Waktu.ISYA to false, waktuSekarang(at(0, 20, 9), j))
        assertEquals(Waktu.SEPERTIGA_MALAM to false, waktuSekarang(at(1, 30, 9), j))
    }
}
