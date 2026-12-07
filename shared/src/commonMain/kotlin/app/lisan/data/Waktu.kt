package app.lisan.data

import com.batoulapps.adhan2.CalculationMethod
import com.batoulapps.adhan2.CalculationParameters
import com.batoulapps.adhan2.Coordinates
import com.batoulapps.adhan2.Madhab
import com.batoulapps.adhan2.PrayerAdjustments
import com.batoulapps.adhan2.PrayerTimes
import com.batoulapps.adhan2.data.DateComponents
import kotlinx.datetime.DatePeriod
import kotlinx.datetime.FixedOffsetTimeZone
import kotlinx.datetime.Instant
import kotlinx.datetime.UtcOffset
import kotlinx.datetime.plus
import kotlinx.datetime.toLocalDateTime

/** Home background periods (design/HANDOFF.md "Latar layar depan per waktu"). */
enum class Waktu(val label: String) { SUBUH("Subuh"), ZHUHUR("Zhuhur"), ASHAR("Ashar"), MAGHRIB("Maghrib"), ISYA("Isya"), SEPERTIGA_MALAM("Sepertiga malam") }

/** A city the user picks in Settings (no location permission, no network): coordinates and UTC offset (WIB/WITA/WIT). */
class Kota(val nama: String, val lat: Double, val lon: Double, val utc: Int)

val KOTA = listOf(
    Kota("Banda Aceh", 5.548, 95.324, 7), Kota("Medan", 3.595, 98.672, 7), Kota("Padang", -0.947, 100.417, 7),
    Kota("Pekanbaru", 0.507, 101.448, 7), Kota("Batam", 1.045, 104.031, 7), Kota("Jambi", -1.610, 103.613, 7),
    Kota("Palembang", -2.976, 104.776, 7), Kota("Pangkal Pinang", -2.129, 106.110, 7), Kota("Bengkulu", -3.800, 102.266, 7),
    Kota("Bandar Lampung", -5.429, 105.262, 7), Kota("Serang", -6.120, 106.150, 7), Kota("Jakarta", -6.175, 106.827, 7),
    Kota("Bogor", -6.595, 106.817, 7), Kota("Depok", -6.402, 106.794, 7), Kota("Tangerang", -6.178, 106.630, 7),
    Kota("Bekasi", -6.238, 106.976, 7), Kota("Bandung", -6.917, 107.619, 7), Kota("Cirebon", -6.732, 108.552, 7),
    Kota("Tasikmalaya", -7.327, 108.220, 7), Kota("Semarang", -6.967, 110.417, 7), Kota("Surakarta", -7.576, 110.824, 7),
    Kota("Yogyakarta", -7.797, 110.370, 7), Kota("Surabaya", -7.257, 112.752, 7), Kota("Malang", -7.983, 112.621, 7),
    Kota("Jember", -8.172, 113.700, 7), Kota("Pontianak", -0.027, 109.333, 7), Kota("Palangka Raya", -2.208, 113.917, 7),
    Kota("Denpasar", -8.650, 115.216, 8), Kota("Mataram", -8.583, 116.117, 8), Kota("Kupang", -10.178, 123.607, 8),
    Kota("Banjarmasin", -3.317, 114.590, 8), Kota("Samarinda", -0.502, 117.154, 8), Kota("Balikpapan", -1.239, 116.853, 8),
    Kota("Tanjung Selor", 2.837, 117.367, 8), Kota("Makassar", -5.148, 119.432, 8), Kota("Kendari", -3.972, 122.515, 8),
    Kota("Palu", -0.898, 119.870, 8), Kota("Mamuju", -2.675, 118.889, 8), Kota("Gorontalo", 0.544, 123.059, 8),
    Kota("Manado", 1.475, 124.842, 8), Kota("Ternate", 0.790, 127.384, 9), Kota("Ambon", -3.695, 128.181, 9),
    Kota("Sorong", -0.876, 131.256, 9), Kota("Manokwari", -0.862, 134.064, 9), Kota("Jayapura", -2.533, 140.717, 9),
    Kota("Merauke", -8.493, 140.402, 9),
)

fun kota(nama: String) = KOTA.firstOrNull { it.nama == nama } ?: KOTA.first { it.nama == "Jakarta" }

/**
 * Kemenag RI (docs/ADR/0020): Subuh at the sun 20° below the horizon, Isya at 18°, Ashar Syafi'i (shadow 1x),
 * ihtiyath +2 minutes (sunrise -2), via adhan2 (Batoul Apps, MIT).
 */
private val KEMENAG = CalculationParameters(
    fajrAngle = 20.0, ishaAngle = 18.0, method = CalculationMethod.OTHER, madhab = Madhab.SHAFI,
    prayerAdjustments = PrayerAdjustments(fajr = 2, sunrise = -2, dhuhr = 2, asr = 2, maghrib = 2, isha = 2),
)

fun jadwal(kota: Kota, date: kotlinx.datetime.LocalDate) =
    PrayerTimes(Coordinates(kota.lat, kota.lon), DateComponents(date.year, date.monthNumber, date.dayOfMonth), KEMENAG)

/**
 * The period at [now] in [kota], and whether it is still before Zhuhur (the pill then says "Waktu Dhuha"). The last
 * third of the night starts at Maghrib + 2/3 x (next Subuh - Maghrib).
 */
fun waktuSekarang(now: Instant, kota: Kota): Pair<Waktu, Boolean> {
    val today = now.toLocalDateTime(FixedOffsetTimeZone(UtcOffset(hours = kota.utc))).date
    val t = jadwal(kota, today)
    fun third(maghrib: Instant, fajr: Instant) = maghrib + (fajr - maghrib) * 2 / 3
    return when {
        now < t.fajr -> (if (now >= third(jadwal(kota, today.plus(DatePeriod(days = -1))).maghrib, t.fajr)) Waktu.SEPERTIGA_MALAM else Waktu.ISYA) to false
        now < t.sunrise -> Waktu.SUBUH to false
        now < t.asr -> Waktu.ZHUHUR to (now < t.dhuhr)
        now < t.maghrib -> Waktu.ASHAR to false
        now < t.isha -> Waktu.MAGHRIB to false
        else -> (if (now >= third(t.maghrib, jadwal(kota, today.plus(DatePeriod(days = 1))).fajr)) Waktu.SEPERTIGA_MALAM else Waktu.ISYA) to false
    }
}
