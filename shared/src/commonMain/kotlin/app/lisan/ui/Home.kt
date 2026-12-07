package app.lisan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lisan.res.Res
import app.lisan.res.bulan_sabit
import app.lisan.res.ikon_centang
import app.lisan.res.ikon_mic
import app.lisan.res.ikon_pengaturan
import app.lisan.res.masjid_ashar
import app.lisan.res.masjid_isya
import app.lisan.res.masjid_maghrib
import app.lisan.res.masjid_subuh
import app.lisan.res.masjid_zhuhur
import app.lisan.res.matahari_ashar
import app.lisan.res.matahari_terbenam_maghrib
import app.lisan.res.matahari_zhuhur
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

/** tokens.json sky.* */
enum class Sky(val label: String, val stops: List<Color>, val text: Color, val pillBg: Color, val pillText: Color, val halo: Color,
               val celestial: DrawableResource, val masjid: DrawableResource, val stars: Boolean) {
    SUBUH("Subuh", listOf(Color(0xFF16224D), Color(0xFF3B3470), Color(0xFF7D5E9E)), Color.White, Color.White, Color(0xFF221C4A),
        Color(0x66F3EBD3), Res.drawable.bulan_sabit, Res.drawable.masjid_subuh, true),
    ZHUHUR("Zhuhur", listOf(Color(0xFF5FA8E8), Color(0xFF9ACDF2), Color(0xFFD6ECF8)), Color(0xFF0D1B2E), Color(0xFF0D1B2E), Color.White,
        Color(0x8CFFFFFF), Res.drawable.matahari_zhuhur, Res.drawable.masjid_zhuhur, false),
    ASHAR("Ashar", listOf(Color(0xFFF7A65A), Color(0xFFEE7A55), Color(0xFFE26A5A)), Color(0xFF2A0F08), Color(0xFF2A0F08), Color(0xFFFFE6B8),
        Color(0x80FFE6B8), Res.drawable.matahari_ashar, Res.drawable.masjid_ashar, false),
    MAGHRIB("Maghrib", listOf(Color(0xFF2E1A57), Color(0xFF6E2D7E), Color(0xFFC04A86)), Color.White, Color.White, Color(0xFF4A1F5E),
        Color(0x80FFB38A), Res.drawable.matahari_terbenam_maghrib, Res.drawable.masjid_maghrib, false),
    ISYA("Isya", listOf(Color(0xFF040917), Color(0xFF0B1533), Color(0xFF16264F)), Color.White, Color.White, Color(0xFF0B1533),
        Color(0x59F3EBD3), Res.drawable.bulan_sabit, Res.drawable.masjid_isya, true);

    companion object {
        /** By the device clock: no location, so not real prayer times (docs/ADR/0006-ui-keputusan.md). */
        fun at(hour: Double) = when {
            hour >= 3.5 && hour < 6 -> SUBUH
            hour >= 6 && hour < 15 -> ZHUHUR
            hour >= 15 && hour < 17.75 -> ASHAR
            hour >= 17.75 && hour < 19 -> MAGHRIB
            else -> ISYA
        }
    }
}

private val HIJRI_MONTHS = listOf("Muharram", "Safar", "Rabiul Awal", "Rabiul Akhir", "Jumadil Awal", "Jumadil Akhir", "Rajab",
    "Sya'ban", "Ramadhan", "Syawal", "Dzulqa'dah", "Dzulhijjah")

/** Tabular (arithmetical) Islamic calendar; can differ 1–2 days from the announced date. */
fun hijri(epochDay: Long): String {
    var l = epochDay + 2440588 - 1948440 + 10632
    val n = (l - 1) / 10631
    l = l - 10631 * n + 354
    val j = ((10985 - l) / 5316) * ((50 * l) / 17719) + (l / 5670) * ((43 * l) / 15238)
    l = l - ((30 - j) / 15) * ((17719 * j) / 50) - (j / 16) * ((15238 * j) / 43) + 29
    val m = (24 * l) / 709
    val d = l - (709 * m) / 24
    val y = 30 * n + j - 30
    return "$d ${HIJRI_MONTHS[(m - 1).toInt()]} $y"
}

class PlanItem(val label: String, val range: IntRange, val page: Int, val ayahs: String, val doneScore: Int?)

/** Simple schedule: surahs with the most recent mistakes first, then the next surah after the last session. */
fun AppState.plan(): List<PlanItem> {
    val m = deps.mushaf
    val q = deps.db.lisanQueries
    val now = deps.wallClockMs()
    val today = deps.localEpochDay(now)
    val recent = q.recentSessions(50).executeAsList()
    val weak = q.weakPages(now - 30L * 86_400_000).executeAsList().map { it.page.toInt() }
    val surahs = ArrayList<Int>()
    for (p in weak) m.words.firstOrNull { it.page == p }?.surah?.let { if (it !in surahs) surahs += it }
    val last = recent.firstOrNull()
    val next = last?.let { s -> m.indexOf[s.last_word.toString()]?.let { m.words.getOrNull(it + 1)?.surah } } ?: m.surahs.first().id
    if (next !in surahs) surahs.add(minOf(surahs.size, 1), next)
    var s = next
    while (surahs.size < 4) { s = m.surahs.getOrNull(m.surahs.indexOfFirst { it.id == s } + 1)?.id ?: break; if (s !in surahs) surahs += s }
    // mistakes due today first: the ayat around them, page by page (docs/ADR/0018)
    val due = q.reviewDue(today).executeAsList().mapNotNull { m.indexOf[it.word.toString()] }
    val review = due.groupBy { m.words[it].page }.entries.take(2).map { (page, ws) ->
        val a = m.words.indexOfFirst { it.verseKey == m.words[ws.min()].verseKey }
        val b = m.words.indexOfLast { it.verseKey == m.words[ws.max()].verseKey }
        PlanItem("Ulang kesalahan · ${m.surah(m.words[a].surah).name}", a..b, page, "${ws.size} kata · ayat ${m.words[a].ayah}–${m.words[b].ayah}", null)
    }
    return review + surahs.take(4 - review.size).map { id ->
        val r = m.firstWordOfSurah(id)..m.lastWordOfSurah(id)
        val done = recent.firstOrNull { deps.localEpochDay(it.started_at) == today && it.first_word.toString() == m.words[r.first].id }
        PlanItem(m.surah(id).name, r, m.words[r.first].page, "ayat 1–${m.surah(id).verses}", done?.score?.toInt())
    }
}

fun AppState.streak(): Int {
    val days = deps.db.lisanQueries.recentSessions(400).executeAsList().map { deps.localEpochDay(it.started_at) }.toSet()
    var d = deps.localEpochDay(deps.wallClockMs())
    if (d !in days) d -= 1
    var n = 0
    while (d in days) { n++; d-- }
    return n
}

@Composable
fun HomeScreen(app: AppState, scope: CoroutineScope) {
    LaunchedEffect(Unit) { app.ensureRecognizer() }
    val sky = if (app.settings.fixedSky >= 0) Sky.entries[app.settings.fixedSky] else Sky.at(app.deps.localHour())
    val plan = remember(app.screen) { app.plan() }
    val streak = remember(app.screen) { app.streak() }
    val active = plan.firstOrNull { it.doneScore == null }
    BoxWithConstraints(Modifier.fillMaxSize()) {
        Box(Modifier.fillMaxSize().background(Brush.verticalGradient(0f to sky.stops[0], 0.279f to sky.stops[1], 0.62f to sky.stops[2], 1f to sky.stops[2])))
        if (sky.stars) Canvas(Modifier.fillMaxSize()) {
            for (i in 0 until 14) drawCircle(Color.White.copy(alpha = 0.6f), 1.2f, Offset(((i * 97) % 100) / 100f * size.width, ((i * 53) % 55) / 100f * size.height))
        }
        // halo + moon/sun, masjid silhouette (tokens: masjid 150x170 at x=226,y=292 on a 390 frame)
        Box(Modifier.offset(x = maxWidth * 0.55f, y = 90.dp).size(170.dp).background(Brush.radialGradient(listOf(sky.halo, Color.Transparent)), CircleShape),
            contentAlignment = Alignment.Center) { Image(painterResource(sky.celestial), null, Modifier.size(52.dp)) }

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
          Box(Modifier.weight(1f).fillMaxWidth()) {
            // masjid base sits on the sheet's top edge, as in the design
            Image(painterResource(sky.masjid), null, Modifier.align(Alignment.BottomEnd).size(164.dp, 170.dp))
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                Box(Modifier.size(44.dp).clickable(role = Role.Button) { app.screen = Screen.SettingsScreen }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ikon_pengaturan), "Pengaturan", tint = sky.text)
                }
            }
            Spacer(Modifier.height(40.dp))
            BasicText("Assalamu'alaikum", style = ui(15.sp, 500, sky.text.copy(alpha = 0.85f)))
            BasicText("Lanjut\nmurojaah", style = ui(44.sp, 800, sky.text, 48.sp).copy(letterSpacing = (-0.8).sp))
            Spacer(Modifier.height(8.dp))
            BasicText(active?.let { "${it.label} · Hal. ${it.page}" } ?: "Pilih bacaan hari ini", style = ui(17.sp, 600, sky.text))
            if (streak > 0) {
                Spacer(Modifier.height(16.dp))
                Box(Modifier.background(sky.text.copy(alpha = 0.12f), RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp)) {
                    BasicText("$streak hari beruntun", style = ui(13.sp, 600, sky.text))
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                BasicText("Hari ini · ${hijri(app.deps.localEpochDay(app.deps.wallClockMs()))}", Modifier.weight(1f), style = ui(13.sp, 500, sky.text))
                Box(Modifier.background(sky.pillBg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    BasicText("Waktu ${sky.label}", style = ui(13.sp, 600, sky.pillText))
                }
            }
            }
          }
            // schedule sheet
            Column(Modifier.fillMaxWidth().background(Color(0x990B0B0C), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .navigationBarsPadding().padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 16.dp)) {
                Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { Box(Modifier.size(36.dp, 4.dp).background(Color(0x4DFFFFFF), RoundedCornerShape(2.dp))) }
                Spacer(Modifier.height(8.dp))
                BasicText("Jadwal murojaah hari ini", style = ui(17.sp, 600, Color.White))
                Spacer(Modifier.height(8.dp))
                if (plan.isEmpty()) BasicText("Belum ada jadwal. Pilih surat untuk mulai.", style = ui(14.sp, 400, C.text2))
                for (it in plan) PlanRow(it, it === active, ready = app.recognizer != null) { app.startReading(it.range, "${it.label} · Hal. ${it.page}", scope) }
                Spacer(Modifier.height(12.dp))
                Box(Modifier.fillMaxWidth().height(48.dp).border(1.dp, Color(0x40FFFFFF), RoundedCornerShape(14.dp))
                    .clickable(role = Role.Button) { app.rangeSheet = true }, contentAlignment = Alignment.Center) {
                    BasicText("Pilih surat / juz lain", style = ui(15.sp, 600, Color.White))
                }
                if (app.recognizer == null) {
                    Spacer(Modifier.height(8.dp))
                    BasicText(app.prepareError ?: "Menyiapkan penyimak… ${(app.prepareProgress * 100).toInt()}%", style = ui(13.sp, 400, C.text2))
                }
            }
        }
    }
}

@Composable
private fun PlanRow(p: PlanItem, active: Boolean, ready: Boolean, onStart: () -> Unit) {
    if (active) {
        Row(Modifier.fillMaxWidth().height(76.dp).background(C.cardActive, RoundedCornerShape(16.dp)).padding(start = 20.dp, end = 14.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                BasicText(p.label, style = ui(17.sp, 600, C.cardActiveTitle))
                BasicText("Hal. ${p.page} · ${p.ayahs}", style = ui(13.sp, 400, C.cardActiveMeta))
            }
            Box(Modifier.size(48.dp).background(if (ready) C.accent else C.muted, CircleShape).clickable(enabled = ready, role = Role.Button, onClick = onStart),
                contentAlignment = Alignment.Center) { Icon(painterResource(Res.drawable.ikon_mic), "Mulai ${p.label}", tint = C.onAccent) }
        }
    } else {
        Row(Modifier.fillMaxWidth().height(56.dp).alpha(if (p.doneScore != null) 0.72f else 0.62f).clickable(enabled = ready, onClick = onStart)
            .padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.doneScore != null) { Icon(painterResource(Res.drawable.ikon_centang), null, Modifier.size(24.dp), tint = C.scoreDone); Spacer(Modifier.width(12.dp)) }
            BasicText(p.label, Modifier.weight(1f), style = ui(16.sp, 500, Color.White))
            BasicText("Hal. ${p.page}", style = ui(14.sp, 400, Color.White))
            if (p.doneScore != null) { Spacer(Modifier.width(10.dp)); BasicText("${p.doneScore}%", style = ui(15.sp, 600, C.scoreDone)) }
        }
    }
}

/** Load the model once (copy from the APK, warm-up). */
suspend fun AppState.ensureRecognizer() {
    if (recognizer != null) return
    prepareError = null
    try {
        recognizer = withContext(Dispatchers.Default) { deps.prepare { prepareProgress = it } }
    } catch (t: Throwable) {
        prepareError = "Penyimak gagal disiapkan: ${t.message}"
    }
}
