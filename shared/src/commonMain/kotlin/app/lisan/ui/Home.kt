package app.lisan.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lisan.res.Res
import app.lisan.res.ikon_centang
import app.lisan.res.ikon_mic
import app.lisan.res.ikon_pengaturan
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.tween
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.layout.ContentScale
import app.lisan.data.Waktu
import app.lisan.data.kota
import app.lisan.data.waktuSekarang
import app.lisan.res.ikon_api
import kotlinx.coroutines.delay
import kotlinx.datetime.Instant
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jetbrains.compose.resources.painterResource

/** tokens.json beranda.*: colors over each period's background image (the image itself comes from deps.latar). */
class Tema(val fallback: Color, val ink: Color, val pillBg: Color, val pillText: Color, val streakBg: Color,
           val datePillBg: Color, val datePillText: Color, val darkStatusIcons: Boolean, val titleShadow: Shadow? = null)

fun tema(w: Waktu) = when (w) {
    Waktu.SUBUH -> Tema(Color(0xFF111925), Color.White, Color.White, Color(0xFF1E2433), Color(0x1FFFFFFF), Color(0x8C000000), Color.White, false)
    Waktu.ZHUHUR -> Tema(Color(0xFF9CBBA3), Color(0xFF0E2A2A), Color(0xFF0E2A2A), Color.White, Color(0x140E2A2A), Color(0x73FFFFFF), Color(0xFF0E2A2A), true)
    Waktu.ASHAR -> Tema(Color(0xFF6B9684), Color(0xFF0F2A2C), Color(0xFF0F2A2C), Color.White, Color(0x140F2A2C), Color(0x73FFFFFF), Color(0xFF0F2A2C), true)
    Waktu.MAGHRIB -> Tema(Color(0xFFDF8A74), Color(0xFF3A1410), Color(0xFF3A1410), Color(0xFFFFE6D2), Color(0x143A1410), Color(0x73FFFFFF), Color(0xFF3A1410), true)
    // the crescent sits behind "murojaah": dark glow, no offset (design/HANDOFF.md); Compose takes one shadow per text
    Waktu.ISYA -> Tema(Color(0xFF03152C), Color.White, Color.White, Color(0xFF0E1F3D), Color(0x1FFFFFFF), Color(0x8C000000), Color.White, false,
        Shadow(Color(0xB3020C1C), Offset.Zero, blurRadius = 12f))
    Waktu.SEPERTIGA_MALAM -> Tema(Color(0xFF997BAE), Color(0xFF140A2E), Color(0xFF140A2E), Color(0xFFF1E6FF), Color(0x14140A2E), Color(0x73FFFFFF), Color(0xFF140A2E), true)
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
        PlanItem("Ulang kesalahan · ${m.surah(m.words[a].surah).name}", a..b, page, "${ws.size} kata · ayat ${m.words[a].ayah}${if (m.words[b].ayah != m.words[a].ayah) "–${m.words[b].ayah}" else ""}", null)
    }
    return review + surahs.take(4 - review.size).map { id ->
        val r = m.firstWordOfSurah(id)..m.lastWordOfSurah(id)
        val done = recent.firstOrNull { deps.localEpochDay(it.started_at) == today && it.first_word.toString() == m.words[r.first].id }
        PlanItem(m.surah(id).name, r, m.words[r.first].page, "ayat ${m.words[r.first].ayah}–${m.words[r.last].ayah}", done?.score?.toInt())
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
    // the period follows the prayer times of the chosen city (checked every minute), or one fixed variant (Pengaturan)
    var now by remember { mutableStateOf(app.deps.wallClockMs()) }
    LaunchedEffect(Unit) { while (true) { delay(60_000 - now % 60_000); now = app.deps.wallClockMs() } }
    val (waktu, dhuha) = remember(now, app.settings.kota, app.settings.fixedSky) { app.waktu(now) }
    val t = tema(waktu)
    DisposableEffect(t.darkStatusIcons) { app.deps.statusBarDarkIcons(t.darkStatusIcons); onDispose { app.deps.statusBarDarkIcons(false) } }
    val plan = remember(app.screen) { app.plan() }
    val streak = remember(app.screen) { app.streak() }
    val active = plan.firstOrNull { it.doneScore == null }
    Box(Modifier.fillMaxSize()) {
        Crossfade(waktu, animationSpec = tween(if (app.deps.reducedMotion()) 0 else 300)) { w ->
            Box(Modifier.fillMaxSize().background(tema(w).fallback)) { // the fallback color shows while the image loads
                app.deps.latar(w)?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = ContentScale.Crop, alignment = Alignment.Center) }
            }
        }

        Column(Modifier.fillMaxSize().statusBarsPadding()) {
          Box(Modifier.weight(1f).fillMaxWidth()) {
            Column(Modifier.fillMaxSize().padding(horizontal = 24.dp)) {
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), horizontalArrangement = Arrangement.End) {
                Box(Modifier.size(44.dp).clickable(role = Role.Button) { app.screen = Screen.SettingsScreen }, contentAlignment = Alignment.Center) {
                    Icon(painterResource(Res.drawable.ikon_pengaturan), "Pengaturan", tint = t.ink)
                }
            }
            Spacer(Modifier.height(40.dp))
            BasicText(app.settings.nama.trim().let { if (it.isEmpty()) "Assalamu'alaikum" else "Assalamu'alaikum, $it" }, style = ui(15.sp, 500, t.ink))
            BasicText("Lanjut\nmurojaah", style = ui(44.sp, 800, t.ink, 48.sp).copy(letterSpacing = (-0.8).sp, shadow = t.titleShadow))
            Spacer(Modifier.height(8.dp))
            BasicText(active?.let { "${it.label} · Hal. ${it.page}" } ?: "Pilih bacaan hari ini", style = ui(17.sp, 600, t.ink))
            if (streak > 0) {
                Spacer(Modifier.height(16.dp))
                Row(Modifier.background(t.streakBg, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Icon(painterResource(Res.drawable.ikon_api), null, Modifier.size(18.dp), tint = t.ink)
                    Spacer(Modifier.width(8.dp))
                    BasicText("$streak hari beruntun", style = ui(13.sp, 600, t.ink))
                }
            }
            Spacer(Modifier.weight(1f))
            Row(Modifier.fillMaxWidth().padding(bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                // date pill: semi-opaque so it reads over the bright parts of the image (no backdrop blur here)
                Box(Modifier.background(t.datePillBg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    BasicText("Hari ini · ${hijri(app.deps.localEpochDay(now))}", style = ui(13.sp, 500, t.datePillText))
                }
                Spacer(Modifier.weight(1f))
                Box(Modifier.background(t.pillBg, RoundedCornerShape(8.dp)).padding(horizontal = 8.dp, vertical = 2.dp)) {
                    BasicText(if (dhuha) "Waktu Dhuha" else "Waktu ${waktu.label}", style = ui(13.sp, 600, t.pillText))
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

/** The home background period now: the city's prayer times, unless one variant is fixed in Pengaturan. */
fun AppState.waktu(nowMs: Long): Pair<Waktu, Boolean> = (deps.forceWaktu ?: settings.fixedSky).let { f ->
    if (f in Waktu.entries.indices) Waktu.entries[f] to false
    else waktuSekarang(Instant.fromEpochMilliseconds(nowMs), kota(settings.kota))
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
