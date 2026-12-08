package app.lisan.ui

import androidx.compose.foundation.layout.heightIn
import app.lisan.data.KOTA
import app.lisan.data.PackList
import app.lisan.tajwid.text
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToInt
import app.lisan.res.Res
import app.lisan.res.ikon_centang
import app.lisan.res.ikon_kembali
import app.lisan.res.ikon_mic
import app.lisan.res.ikon_putar
import app.lisan.res.ikon_speaker
import app.lisan.res.ikon_tutup
import app.lisan.session.CorrectionMode
import app.lisan.session.Summary
import kotlinx.coroutines.CoroutineScope
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

const val PRACTICE_NOTE = "Lisan adalah alat bantu latihan. Penilaian bacaan tetap pada guru Anda."

@Composable
fun PrimaryButton(text: String, enabled: Boolean = true, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(52.dp).background(if (enabled) C.accent else C.surface3, RoundedCornerShape(14.dp))
        .clickable(enabled = enabled, role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        BasicText(text, style = ui(16.sp, 600, if (enabled) C.onAccent else C.muted))
    }
}

@Composable
fun TextButton(text: String, onClick: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(48.dp).clickable(role = Role.Button, onClick = onClick), contentAlignment = Alignment.Center) {
        BasicText(text, style = ui(16.sp, 600, C.text))
    }
}

@Composable
private fun TopBar(title: String, icon: DrawableResource, iconLabel: String, onIcon: () -> Unit, onTitle: (() -> Unit)? = null) {
    Box(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 8.dp)) {
        Box(Modifier.size(44.dp).align(Alignment.CenterStart).clickable(role = Role.Button, onClick = onIcon).semantics { contentDescription = iconLabel },
            contentAlignment = Alignment.Center) { Icon(painterResource(icon), null, tint = C.text) }
        BasicText(title, Modifier.align(Alignment.Center).semantics { heading() }.let { m -> onTitle?.let { m.clickable(onClick = it) } ?: m },
            style = ui(17.sp, 600, C.text))
    }
}

// ---------------- Pilih rentang ----------------

@Composable
fun RangeSheet(app: AppState, scope: CoroutineScope) {
    val m = app.deps.mushaf
    var tab by remember { mutableStateOf(0) }
    var query by remember { mutableStateOf("") }
    var chosen by remember { mutableStateOf<Triple<String, IntRange, String>?>(null) }
    var quiz by remember { mutableStateOf(false) }
    class Row3(val no: String, val title: String, val info: String, val range: IntRange, val pack: PackList.Pack? = null)
    val installed = remember { app.deps.installedJuz() }
    val rows = when (tab) {
        0 -> m.surahs.map { Row3(it.id.toString(), it.name, "${it.nameId} · ${it.verses} ayat · Hal. ${m.words[m.firstWordOfSurah(it.id)].page}",
            m.firstWordOfSurah(it.id)..m.lastWordOfSurah(it.id)) }
        // installed juz are read like juz 30; the others can be downloaded (size shown, nothing fetched until tapped)
        1 -> (1..30).mapNotNull { j ->
            val a = m.words.indexOfFirst { it.juz == j }
            val pk = app.deps.packs?.packs?.firstOrNull { it.juz == j }
            when {
                a >= 0 -> Row3("$j", "Juz $j", "Hal. ${m.words[a].page}–${m.words[m.words.indexOfLast { it.juz == j }].page} · terpasang",
                    a..m.words.indexOfLast { it.juz == j })
                pk != null && j !in installed -> Row3("$j", "Juz $j", "Hal. ${pk.firstPage}–${pk.lastPage} · unduh ${(pk.size + 500_000) / 1_000_000} MB", IntRange.EMPTY, pk)
                else -> null
            }
        }
        else -> m.pages.map { p -> val ws = m.wordsOfPage(p); Row3(p.toString(), "Halaman $p", m.surah(m.words[ws.first()].surah).name, ws.first()..ws.last()) }
    }.filter { query.isBlank() || it.title.contains(query, true) || it.no == query.trim() || it.info.contains(query, true) }

    Box(Modifier.fillMaxSize().background(Color(0x99000000)).clickable { app.rangeSheet = false }) {
        Column(Modifier.fillMaxWidth().fillMaxSize().padding(top = 64.dp).background(C.surface1, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
            .clickable(enabled = false) {}.padding(horizontal = 16.dp)) {
            Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) { Box(Modifier.size(36.dp, 4.dp).background(Color(0x4DFFFFFF), RoundedCornerShape(2.dp))) }
            Spacer(Modifier.height(12.dp))
            BasicText("Pilih bacaan", style = ui(20.sp, 700, C.text))
            Spacer(Modifier.height(12.dp))
            Row(Modifier.fillMaxWidth().height(52.dp).background(C.surface2, RoundedCornerShape(12.dp)).padding(4.dp)) {
                listOf("Surat", "Juz", "Halaman").forEachIndexed { i, t ->
                    Box(Modifier.weight(1f).height(44.dp).background(if (tab == i) C.surface3 else Color.Transparent, RoundedCornerShape(9.dp))
                        .clickable(role = Role.Tab) { tab = i; chosen = null }, contentAlignment = Alignment.Center) { BasicText(t, style = ui(14.sp, 600, C.text)) }
                }
            }
            Spacer(Modifier.height(12.dp))
            BasicText("Cari", style = ui(13.sp, 500, C.text2))
            Spacer(Modifier.height(6.dp))
            BasicTextField(query, { query = it }, Modifier.fillMaxWidth().height(48.dp).background(C.surface2, RoundedCornerShape(12.dp)).padding(horizontal = 14.dp, vertical = 13.dp),
                textStyle = ui(16.sp, 400, C.text), cursorBrush = SolidColor(C.accent), singleLine = true)
            Spacer(Modifier.height(8.dp))
            if (rows.isEmpty()) {
                Spacer(Modifier.height(32.dp))
                BasicText("Tidak ditemukan. Juz lain bisa diunduh di tab Juz.", Modifier.fillMaxWidth(),
                    style = ui(14.sp, 400, C.text2).copy(textAlign = TextAlign.Center))
            }
            LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                items(rows) { r ->
                    if (r.pack != null) { PackRow(app, r.no, r.title, r.info, r.pack); return@items }
                    val sel = chosen?.second == r.range
                    Row(Modifier.fillMaxWidth().height(56.dp).background(if (sel) C.accentSoft else Color.Transparent, RoundedCornerShape(12.dp))
                        .let { if (sel) it.border(1.dp, C.accentSoftBorder, RoundedCornerShape(12.dp)) else it }
                        .clickable { chosen = Triple(r.title, r.range, r.info) }.padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                        BasicText(r.no, Modifier.width(36.dp), style = ui(13.sp, 500, C.muted))
                        Column(Modifier.weight(1f)) {
                            BasicText(r.title, style = ui(16.sp, 500, C.text))
                            BasicText(r.info, style = ui(13.sp, 400, C.text2))
                        }
                        if (sel) Icon(painterResource(Res.drawable.ikon_centang), null, tint = C.accentText)
                    }
                }
            }
            Column(Modifier.fillMaxWidth().padding(vertical = 16.dp)) {
                Segmented(listOf("Hafalan", "Baca", "Kuis"), if (quiz) 2 else if (app.settings.readMode) 1 else 0) {
                    quiz = it == 2; if (it < 2) app.update(app.settings.copy(readMode = it == 1))
                }
                Spacer(Modifier.height(12.dp))
                val c = chosen
                PrimaryButton(if (c == null) "Pilih dulu" else if (quiz) "Mulai kuis · ${c.first}" else "Mulai murojaah · ${c.first}",
                    enabled = c != null && app.recognizer != null) {
                    if (c != null) { if (quiz) app.startQuiz(c.second, scope) else app.startReading(c.second, c.first, scope) }
                }
            }
        }
    }
}

// ---------------- Ringkasan ----------------

@Composable
fun SummaryScreen(app: AppState, s: Summary, range: IntRange, scope: CoroutineScope) {
    val m = app.deps.mushaf
    val wrong = s.errors.count { it.kind != "skipped" && it.corrected == null }
    val skipped = s.errors.count { it.kind == "skipped" && it.corrected == null }
    fun done() { app.deps.player.stop(0); app.screen = Screen.Home }
    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        TopBar("Ringkasan sesi", Res.drawable.ikon_tutup, "Tutup", ::done)
        LazyColumn(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            item {
                Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                    BasicText(s.label, style = ui(14.sp, 500, C.text2))
                    BasicText("${s.score}%", style = ui(56.sp, 800, C.text).copy(letterSpacing = (-2).sp))
                    BasicText("Kelancaran · ${s.durationMs / 60000} menit ${(s.durationMs / 1000) % 60} detik", style = ui(14.sp, 500, C.text2))
                }
                Spacer(Modifier.height(16.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(Modifier.weight(1f), wrong, "Salah", C.danger); Stat(Modifier.weight(1f), skipped, "Terlewat", C.skippedBorder)
                }
                Spacer(Modifier.height(8.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Stat(Modifier.weight(1f), s.selfCorrected, "Dikoreksi sendiri", C.teal); Stat(Modifier.weight(1f), s.hints, "Petunjuk dipakai", C.accent)
                }
                Spacer(Modifier.height(20.dp))
                BasicText("Daftar kesalahan", Modifier.semantics { heading() }, style = ui(17.sp, 600, C.text))
                Spacer(Modifier.height(8.dp))
                if (s.errors.isEmpty()) BasicText("Tidak ada kesalahan yang tercatat.", style = ui(14.sp, 400, C.text2))
            }
            if (s.waqf.isNotEmpty()) item {
                Spacer(Modifier.height(16.dp))
                BasicText("Catatan waqaf & ibtida' (otomatis, bisa keliru)", Modifier.semantics { heading() }, style = ui(17.sp, 600, C.text))
                Spacer(Modifier.height(8.dp))
                for ((w, kind) in s.waqf) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Rtl { BasicText(m.words[w].text, style = arabic(20.sp, C.text, 30.sp)) }
                    BasicText("  Ayat ${m.words[w].ayah} · " + when (kind) {
                        "berhenti_la" -> "berhenti di tanda لا (sebaiknya disambung)"
                        "lewat_lazim" -> "tidak berhenti di waqaf lazim (مـ)"
                        "tengah_kata" -> "berhenti di tengah kata"
                        else -> "memulai dari tengah kalimat sesudah berhenti (sebaiknya mengulang dari tempat yang pantas)"
                    }, style = ui(13.sp, 400, C.text2))
                }
            }
            if (s.tajwid.isNotEmpty()) item {
                Spacer(Modifier.height(16.dp))
                BasicText("Catatan tajwid (otomatis, bisa keliru)", Modifier.semantics { heading() }, style = ui(17.sp, 600, C.text))
                Spacer(Modifier.height(8.dp))
                for (n in s.tajwid) {
                    val w = m.words.firstOrNull { it.verseKey == n.verseKey && it.position == n.word }
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        if (w != null) Rtl { BasicText(w.text, style = arabic(20.sp, C.text, 30.sp)) }
                        BasicText("  Ayat ${n.verseKey.substringAfter(':')} · ${n.nameAr}: ${n.text()}", style = ui(13.sp, 400, C.text2))
                    }
                }
            }
            if (s.notes.isNotEmpty()) item {
                Spacer(Modifier.height(16.dp))
                BasicText("Catatan makhraj (Ketat, tidak dihitung salah)", Modifier.semantics { heading() }, style = ui(17.sp, 600, C.text))
                Spacer(Modifier.height(8.dp))
                for ((w, letters) in s.notes) Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                    Rtl { BasicText(m.words[w].text, style = arabic(20.sp, C.text, 30.sp)) }
                    BasicText("  Ayat ${m.words[w].ayah} · perhatikan makhraj ${letters.toList().joinToString(", ")}", style = ui(13.sp, 400, C.text2))
                }
            }
            items(s.errors) { e ->
                val w = m.words[e.word]
                Column(Modifier.fillMaxWidth().background(C.surface1).padding(16.dp)) {
                    Rtl { BasicText(w.text, style = arabic(22.sp, C.danger, 34.sp)) }
                    val kind = when (e.kind) { "skipped" -> "Terlewat"; "harakat" -> "Harakat"; else -> "Tertukar" }
                    BasicText("$kind · Ayat ${w.ayah}" + when (e.corrected) { "self" -> " · dikoreksi sendiri"; "listen" -> " · diulang setelah disimak"; else -> "" },
                        style = ui(13.sp, 600, C.text))
                    BasicText(if (e.kind == "skipped") "Kata ini tidak terbaca" else "Terdengar: ${e.heard.orEmpty().ifBlank { "tidak jelas" }}",
                        style = ui(13.sp, 400, C.text2, 18.sp))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PlayPill("Bacaanmu", Res.drawable.ikon_putar, false) {
                            app.deps.player.stop(0)
                            app.deps.player.playRecording(s.recording, ((e.startMs - 150) * 16).toInt(), ((e.endMs + 250) * 16).toInt())
                        }
                        PlayPill("Yang benar", Res.drawable.ikon_speaker, true) { app.deps.player.stop(0); app.deps.player.play(listOf(w.audioKey), app.settings.volume) {} }
                    }
                }
                Box(Modifier.fillMaxWidth().height(1.dp).background(C.surface3))
            }
            item {
                Spacer(Modifier.height(16.dp))
                BasicText(PRACTICE_NOTE, Modifier.fillMaxWidth(), style = ui(13.sp, 400, C.text2, 18.sp).copy(textAlign = TextAlign.Center))
                Spacer(Modifier.height(16.dp))
            }
        }
        Column(Modifier.fillMaxWidth().background(C.bg).padding(16.dp)) {
            val errs = s.errors.filter { it.corrected == null }
            val quiz = app.quizRange?.takeIf { s.label.startsWith("Kuis") }
            if (quiz != null) {
                PrimaryButton("Soal kuis berikutnya", enabled = app.recognizer != null) { app.startQuiz(quiz, scope) }
                Spacer(Modifier.height(8.dp))
            }
            if (quiz == null || errs.isNotEmpty()) PrimaryButton("Ulangi bagian yang salah", enabled = errs.isNotEmpty() && app.recognizer != null) {
                // whole ayahs that hold the mistakes
                val a = m.words.indexOfFirst { it.verseKey == m.words[errs.minOf { it.word }].verseKey }
                val b = m.words.indexOfLast { it.verseKey == m.words[errs.maxOf { it.word }].verseKey }
                app.startReading(a..b, "Ulangi · ${m.surah(m.words[a].surah).name}", scope)
            }
            TextButton("Selesai", ::done)
        }
    }
}

/** Optional name for the greeting. */
@Composable
internal fun NamaField(value: String, onChange: (String) -> Unit) {
    BasicTextField(value, { onChange(it.take(30)) }, Modifier.fillMaxWidth().height(48.dp).background(C.surface2, RoundedCornerShape(12.dp))
        .padding(horizontal = 14.dp, vertical = 13.dp), textStyle = ui(16.sp, 400, C.text), cursorBrush = SolidColor(C.accent), singleLine = true)
}

/** City for the prayer times: a row that opens a searchable list (KOTA). */
@Composable
internal fun KotaPicker(selected: String, onPick: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    var q by remember { mutableStateOf("") }
    Row(Modifier.fillMaxWidth().height(48.dp).background(C.surface2, RoundedCornerShape(12.dp)).clickable(role = Role.Button) { open = !open }
        .padding(horizontal = 14.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(selected, Modifier.weight(1f), style = ui(16.sp, 500, C.text))
        BasicText(if (open) "Tutup" else "Ganti", style = ui(14.sp, 600, C.accentText))
    }
    if (open) Column(Modifier.fillMaxWidth().background(C.surface1, RoundedCornerShape(12.dp)).padding(8.dp)) {
        BasicTextField(q, { q = it }, Modifier.fillMaxWidth().height(44.dp).background(C.surface2, RoundedCornerShape(10.dp)).padding(horizontal = 12.dp, vertical = 11.dp),
            textStyle = ui(15.sp, 400, C.text), cursorBrush = SolidColor(C.accent), singleLine = true,
            decorationBox = { field -> Box { if (q.isEmpty()) BasicText("Cari kota", style = ui(15.sp, 400, C.muted)); field() } })
        LazyColumn(Modifier.fillMaxWidth().heightIn(max = 260.dp)) {
            items(KOTA.filter { q.isBlank() || it.nama.contains(q.trim(), true) }) { k ->
                Box(Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { onPick(k.nama); open = false; q = "" }.padding(horizontal = 8.dp),
                    contentAlignment = Alignment.CenterStart) {
                    BasicText(k.nama + when (k.utc) { 7 -> " · WIB"; 8 -> " · WITA"; else -> " · WIT" }, style = ui(15.sp, if (k.nama == selected) 700 else 400, C.text))
                }
            }
        }
    }
}

/** A juz not installed yet: download on tap (only then is there any network), then the app reloads with it. */
@Composable
private fun PackRow(app: AppState, no: String, title: String, info: String, pack: PackList.Pack) {
    val st = Downloads.status.collectAsState().value[pack.juz]
    val ready = app.deps.packs?.base?.isNotEmpty() == true
    Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(no, Modifier.width(36.dp), style = ui(13.sp, 500, C.muted))
        Column(Modifier.weight(1f)) {
            BasicText(title, style = ui(16.sp, 500, C.text2))
            BasicText(when (st) {
                is Downloads.Status.Running -> "Mengunduh ${st.percent}%"
                is Downloads.Status.Failed -> "Gagal: ${st.why}. Ketuk Unduh untuk melanjutkan."
                Downloads.Status.Done -> "Terpasang. Memuat ulang…"
                null -> info
            }, style = ui(13.sp, 400, C.text2))
        }
        if (st == null || st is Downloads.Status.Failed) Box(Modifier.height(48.dp).clickable(enabled = ready, role = Role.Button) {
            Downloads.start(pack, app.deps.download)
        }.padding(horizontal = 12.dp), contentAlignment = Alignment.Center) {
            BasicText(if (ready) "Unduh" else "Belum tersedia", style = ui(15.sp, 600, if (ready) C.accentText else C.muted))
        }
    }
}

@Composable
private fun Stat(mod: Modifier, n: Int, label: String, mark: Color) {
    Column(mod.height(58.dp).background(C.surface1, RoundedCornerShape(16.dp)).padding(horizontal = 14.dp, vertical = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(10.dp).background(mark, RoundedCornerShape(3.dp))); Spacer(Modifier.width(8.dp))
            BasicText("$n", style = ui(17.sp, 700, C.text))
        }
        BasicText(label, style = ui(13.sp, 400, C.text2))
    }
}

@Composable
private fun PlayPill(label: String, icon: DrawableResource, accent: Boolean, onClick: () -> Unit) {
    Row(Modifier.height(44.dp).background(if (accent) C.accentSoft else C.surface2, RoundedCornerShape(22.dp))
        .let { if (accent) it.border(1.dp, C.accentSoftBorder, RoundedCornerShape(22.dp)) else it }
        .clickable(role = Role.Button, onClick = onClick).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(painterResource(icon), null, Modifier.size(20.dp), tint = if (accent) C.accentText else C.text)
        Spacer(Modifier.width(8.dp))
        BasicText(label, style = ui(15.sp, 600, if (accent) C.accentText else C.text))
    }
}

// ---------------- Pengaturan ----------------

@Composable
fun SettingsScreen(app: AppState) {
    val s = app.settings
    var taps by remember { mutableStateOf(0) }
    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        TopBar("Pengaturan", Res.drawable.ikon_kembali, "Kembali", { app.screen = Screen.Home }) {
            if (++taps >= 5) { taps = 0; app.debugOverlay = !app.debugOverlay }
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
            if (app.debugOverlay) BasicText("Overlay debug aktif", style = ui(13.sp, 500, C.accentText))
            Group("Koreksi suara") {
                Segmented(listOf("Langsung", "Di akhir ayat", "Mati"), s.correction.ordinal) { app.update(s.copy(correction = CorrectionMode.entries[it])) }
                Label("Volume suara koreksi")
                Slider(s.volume, { app.update(s.copy(volume = it)) }, colors = sliderColors())
            }
            Group("Murojaah") {
                Label("Mode default")
                Segmented(listOf("Ketat: makhraj & huruf (harakat belum didukung)", "Lancar"), if (s.strict) 0 else 1, height = 64.dp) {
                    app.update(s.copy(strict = it == 0))
                }
                BasicText(if (s.strict) "Ketat: makhraj yang kurang sempurna ditandai Ragu tanpa suara, dengan catatan hurufnya " +
                    "(mis. \"perhatikan makhraj ق\"). Salah dan suara hanya bila hurufnya jelas berubah. Harakat belum dinilai."
                    else "Lancar: toleran logat Indonesia/Asia Tenggara. Huruf yang makhrajnya berdekatan (" +
                    app.deps.logat.pairs.entries.groupBy({ it.value }, { it.key }).entries.joinToString(", ") { (c, ks) -> (ks + c).joinToString("/") } +
                    ") dianggap sama. Salah dan suara hanya bila hurufnya berubah atau kata terlewat. Harakat belum dinilai.",
                    Modifier.padding(vertical = 4.dp), style = ui(13.sp, 400, C.text2, 18.sp))
                BasicText("Daftar pasangan huruf ini belum ditinjau ustadz.", Modifier.padding(bottom = 4.dp), style = ui(13.sp, 400, C.text2, 18.sp))
                Toggle("Sembunyikan nomor ayat saat murojaah", s.hideAyahNumbers) { app.update(s.copy(hideAyahNumbers = it)) }
                Toggle("Getar saat salah", s.vibrate) { app.update(s.copy(vibrate = it)) }
            }
            Group("Petunjuk saat diam (mode Hafalan)") {
                Label("Di tengah ayat: setelah ${s.stallMidMs / 1000} detik")
                Slider(s.stallMidMs / 1000f, { app.update(s.copy(stallMidMs = it.roundToInt() * 1000)) }, valueRange = 2f..8f, steps = 5, colors = sliderColors())
                Label("Di akhir ayat: setelah ${s.stallAyahMs / 1000} detik, lalu +2 dan +3 detik")
                Slider(s.stallAyahMs / 1000f, { app.update(s.copy(stallAyahMs = it.roundToInt() * 1000)) }, valueRange = 3f..10f, steps = 6, colors = sliderColors())
            }
            Group("Tampilan") {
                Label("Ukuran teks mushaf")
                Slider(s.textScale, { app.update(s.copy(textScale = it)) }, valueRange = 0.85f..1.15f, colors = sliderColors())
                Toggle("Tema layar depan ikuti waktu salat", s.fixedSky < 0) {
                    app.update(s.copy(fixedSky = if (it) -1 else app.waktu(app.deps.wallClockMs()).first.ordinal))
                }
            }
            Group("Sapaan & waktu salat") {
                Label("Nama (opsional)")
                NamaField(s.nama) { app.update(app.settings.copy(nama = it)) }
                Label("Kota untuk waktu salat (dihitung di HP, tanpa lokasi dan internet)")
                KotaPicker(s.kota) { app.update(app.settings.copy(kota = it)) }
            }
            Group("Penyimak") {
                Label("Model suara offline · terpasang di HP · 166 MB")
                Label("Langkah penyimak: otomatis, 560–1120 ms")
            }
            Group("Lainnya") {
                Box(Modifier.fillMaxWidth().height(44.dp).clickable(role = Role.Button) { app.screen = Screen.About }, contentAlignment = Alignment.CenterStart) {
                    BasicText("Tentang Lisan", style = ui(15.sp, 500, C.text))
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun sliderColors() = SliderDefaults.colors(thumbColor = Color.White, activeTrackColor = C.accent, inactiveTrackColor = C.surface3,
    activeTickColor = C.onAccent, inactiveTickColor = C.muted)

@Composable
private fun Group(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(16.dp))
    BasicText(title, Modifier.semantics { heading() }, style = ui(13.sp, 600, C.text2))
    Spacer(Modifier.height(8.dp))
    Column(Modifier.fillMaxWidth().background(C.surface1, RoundedCornerShape(16.dp)).padding(horizontal = 16.dp, vertical = 12.dp)) { content() }
}

@Composable
private fun Label(t: String) = BasicText(t, Modifier.padding(vertical = 8.dp), style = ui(15.sp, 500, C.text))

@Composable
private fun Toggle(label: String, on: Boolean, set: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().height(48.dp), verticalAlignment = Alignment.CenterVertically) {
        BasicText(label, Modifier.weight(1f), style = ui(15.sp, 500, C.text))
        Switch(on, set, colors = SwitchDefaults.colors(checkedTrackColor = C.accent, uncheckedTrackColor = C.borderStrong,
            checkedThumbColor = Color.White, uncheckedThumbColor = Color.White, uncheckedBorderColor = C.borderStrong))
    }
}

@Composable
internal fun Segmented(labels: List<String>, selected: Int, modifier: Modifier = Modifier.fillMaxWidth(), height: Dp = 44.dp,
                       onSelect: (Int) -> Unit) {
    Row(modifier.height(height).background(C.surface2, RoundedCornerShape(10.dp)).padding(3.dp)) {
        labels.forEachIndexed { i, l ->
            Box(Modifier.weight(1f).height(height - 6.dp).background(if (i == selected) C.surface3 else Color.Transparent, RoundedCornerShape(8.dp))
                .clickable(role = Role.RadioButton) { onSelect(i) }, contentAlignment = Alignment.Center) {
                BasicText(l, Modifier.padding(horizontal = 8.dp), style = ui(if (height < 40.dp) 12.sp else 14.sp, 600, C.text).copy(textAlign = TextAlign.Center))
            }
        }
    }
}

// ---------------- Tentang ----------------

@Composable
fun AboutScreen(app: AppState) {
    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        TopBar("Tentang", Res.drawable.ikon_kembali, "Kembali", { app.screen = Screen.SettingsScreen })
        Column(Modifier.verticalScroll(rememberScrollState()).padding(16.dp)) {
            Para("Lisan menyimak murojaah hafalan Anda dan memberi tanda saat ada kata yang terlewat atau tertukar. Gratis selamanya, tanpa iklan dan tanpa langganan.")
            Para(PRACTICE_NOTE)
            Para("Privasi: semua pengenalan suara berjalan di HP ini. Suara tidak dikirim ke mana pun. Rekaman sesi hanya disimpan sementara untuk tombol \"Bacaanmu\" di ringkasan, lalu dihapus.")
            Para("Internet hanya dipakai untuk mengunduh paket juz, saat Anda mengetuk Unduh. Suara Anda tidak pernah dikirim. Tidak ada analitik.")
            Head("Atribusi")
            Para("Model pengenal suara: Tilawi Quran ASR FastConformer streaming (yousifgamalo/quran-asr-onnx), lisensi CC BY-NC 4.0. Perubahan: model fp32 resmi dikuantisasi ulang (hanya MatMul ke int8) supaya lebih cepat di HP. Dipakai untuk aplikasi nirlaba.")
            Para("Teks dan tata letak mushaf, nomor halaman, dan audio per kata: Quran.com / Quran Foundation (api.quran.com, audio.qurancdn.com). Teks Utsmani untuk model: Tanzil.")
            Para("Catatan tajwid: model Hisnlabs/tajweed-v2 (Apache-2.0, tanpa perubahan), encoder dasar tarteel-ai/whisper-base-ar-quran (Apache-2.0). Teks fonetik rujukan dibuat dengan quran-transcript (obadx, MIT).")
            Para("Font mushaf QCF V2 dan KFGQPC Uthmanic Script HAFS: King Fahd Glorious Qur'an Printing Complex.")
            Para("Font antarmuka Inter: Rasmus Andersson, SIL Open Font License 1.1.")
            Para("Mesin inferensi: ONNX Runtime (MIT).")
        }
    }
}

@Composable private fun Head(t: String) = BasicText(t, Modifier.padding(top = 16.dp, bottom = 4.dp).semantics { heading() }, style = ui(17.sp, 600, C.text))
@Composable private fun Para(t: String) = BasicText(t, Modifier.padding(vertical = 6.dp), style = ui(15.sp, 400, C.text2, 22.sp))

// ---------------- Onboarding ----------------

@Composable
fun OnboardingScreen(app: AppState) {
    var step by remember { mutableStateOf(if (app.deps.hasMic()) 1 else 0) }
    var retry by remember { mutableStateOf(0) }
    if (step == 1) LaunchedEffect(retry) { app.ensureRecognizer() }
    Column(Modifier.fillMaxSize().background(Color(0xFF0B1533)).systemBarsPadding()) {
        Spacer(Modifier.weight(1f))
        Column(Modifier.fillMaxWidth().background(Color(0xB30B0B0C), RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp)).padding(start = 24.dp, end = 24.dp, top = 28.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)) {
            if (step == 0) {
                Icon(painterResource(Res.drawable.ikon_mic), null, Modifier.size(32.dp), tint = C.accentText)
                BasicText("Izinkan mikrofon", style = ui(24.sp, 700, Color.White))
                BasicText("Lisan menyimak bacaan Anda untuk menandai kata yang terlewat atau tertukar. Semuanya diproses di HP ini. Internet hanya dipakai untuk mengunduh paket juz. Suara Anda tidak pernah dikirim.",
                    style = ui(16.sp, 400, C.text2, 24.sp))
                BasicText(PRACTICE_NOTE, style = ui(13.sp, 400, C.text2, 18.sp))
                PrimaryButton("Izinkan mikrofon") { app.deps.requestMic { step = 1 } }
            } else {
                BasicText("Menyiapkan penyimak", style = ui(24.sp, 700, Color.White))
                BasicText("Penyimak dan suara koreksi Juz 30 sudah ada di aplikasi. Lisan sedang memasangnya di HP, sekali saja.",
                    style = ui(16.sp, 400, C.text2, 24.sp))
                // while it installs: the greeting and the city for the prayer times (both can be changed in Pengaturan)
                BasicText("Nama untuk sapaan (opsional)", style = ui(13.sp, 500, C.text2))
                NamaField(app.settings.nama) { app.update(app.settings.copy(nama = it)) }
                BasicText("Kota untuk waktu salat", style = ui(13.sp, 500, C.text2))
                KotaPicker(app.settings.kota) { app.update(app.settings.copy(kota = it)) }
                val err = app.prepareError
                Box(Modifier.fillMaxWidth().height(8.dp).background(Color(0x26FFFFFF), RoundedCornerShape(4.dp))) {
                    Box(Modifier.fillMaxWidth(app.prepareProgress.coerceIn(0f, 1f)).height(8.dp).background(if (err != null) C.dangerSoft else C.accent, RoundedCornerShape(4.dp)))
                }
                BasicText(err ?: if (app.recognizer != null) "Siap" else "${(app.prepareProgress * 100).toInt()}%", style = ui(14.sp, 500, if (err != null) C.dangerSoft else C.text))
                if (err != null) PrimaryButton("Coba lagi") { retry++ }
                else PrimaryButton("Mulai", enabled = app.recognizer != null) { app.update(app.settings.copy(onboarded = true)); app.screen = Screen.Home }
            }
        }
    }
}
