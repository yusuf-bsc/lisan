package app.lisan.ui

import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.interaction.collectIsDraggedAsState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import kotlinx.coroutines.CoroutineScope
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lisan.res.Res
import app.lisan.res.ikon_centang
import app.lisan.res.ikon_mic
import app.lisan.res.ikon_mic_mati
import app.lisan.res.ikon_mode
import app.lisan.res.ikon_petunjuk
import app.lisan.session.MicState
import app.lisan.session.Murojaah
import app.lisan.session.WordState
import kotlinx.coroutines.delay
import org.jetbrains.compose.resources.DrawableResource
import org.jetbrains.compose.resources.painterResource

@Composable
fun MurojaahScreen(app: AppState, m: Murojaah, scope: CoroutineScope, autoStart: Boolean = false) {
    val ui by m.ui.collectAsState()
    val mic by m.mic.collectAsState()
    val level by m.level.collectAsState()
    val mushaf = app.deps.mushaf
    var chrome by remember { mutableStateOf(true) }
    var started by remember { mutableStateOf(false) }
    val bt = remember { app.deps.player.isHighLatencyRoute() }

    // the reader does not touch the phone while reciting: a screen timeout (30 s, about 3 ayat) used to cut the mic off
    DisposableEffect(m) {
        app.deps.keepScreenOn(true)
        onDispose { app.deps.keepScreenOn(false); if (m.mic.value != MicState.IDLE) m.stop() }
    }
    LaunchedEffect(m) { if (autoStart && app.deps.hasMic()) started = m.start() } // swiped here while reading

    // page follows the reading position
    val pos = if (ui.marker >= 0) ui.marker else m.range.first
    val page = mushaf.words[pos].page
    val word = mushaf.words[pos]

    // pages swipe like a mushaf (right = next). A page the reader swipes to starts murojaah there (AppState.startFromPage)
    val pages = mushaf.pages
    val pager = rememberPagerState(pages.indexOf(page).coerceAtLeast(0)) { pages.size }
    val readingPage by rememberUpdatedState(page)
    LaunchedEffect(page) { pages.indexOf(page).takeIf { it >= 0 && it != pager.currentPage }?.let { pager.animateScrollToPage(it) } }
    val dragged by pager.interactionSource.collectIsDraggedAsState()
    var swiped by remember { mutableStateOf(false) }
    LaunchedEffect(dragged, pager.isScrollInProgress) {
        if (dragged) swiped = true
        else if (!pager.isScrollInProgress && swiped) {
            swiped = false
            pages[pager.settledPage].let { p -> if (p != readingPage) app.startFromPage(p, m, scope) }
        }
    }

    fun finish() {
        val s = m.stop()
        app.saveSession(s, m.range)
        app.screen = Screen.Result(s, m.range)
    }

    fun toggleMic() {
        when (m.mic.value) {
            MicState.IDLE, MicState.DENIED -> if (app.deps.hasMic()) started = m.start() else app.deps.requestMic { ok -> if (ok) started = m.start() else m.mic.value = MicState.DENIED }
            else -> finish()
        }
    }

    LaunchedEffect(ui.finished) { if (ui.finished && m.mic.value != MicState.IDLE) finish() } // last ayah read: summary

    LaunchedEffect(ui.states.count { it == WordState.ERROR || it == WordState.SKIPPED }) {
        if (app.settings.vibrate && started && ui.states.any { it == WordState.ERROR }) app.deps.vibrate()
    }

    Column(Modifier.fillMaxSize().background(C.bg).systemBarsPadding()) {
        if (chrome) Row(Modifier.fillMaxWidth().height(40.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            BasicText("Juz ${word.juz} · Hizb ${word.hizb}", Modifier.weight(1f), style = ui(13.sp, 500, C.muted))
            Segmented(listOf("Hafalan", "Baca"), if (app.settings.readMode) 1 else 0, Modifier.width(148.dp), height = 32.dp) {
                val s = app.settings.copy(readMode = it == 1)
                app.update(s); m.session.cfg = s.session(app.deps.logat)
            }
            BasicText(mushaf.surah(word.surah).name, Modifier.weight(1f), style = ui(13.sp, 500, C.muted).copy(textAlign = TextAlign.End))
        }
        m.prompt?.let { (title, ar) -> // Kuis: what to continue from
            Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp).background(C.surface1, RoundedCornerShape(12.dp)).padding(12.dp)) {
                BasicText(title, style = ui(13.sp, 600, C.text2))
                Rtl { BasicText(ar, Modifier.fillMaxWidth(), style = arabic(20.sp, C.text, 32.sp)) }
            }
        }
        val view = PageView(ui, showMarker = mic == MicState.ACTIVE || mic == MicState.PAUSED,
            hideAyahNumbers = app.settings.strict && app.settings.hideAyahNumbers && !app.settings.readMode, textScale = app.settings.textScale,
            showAll = app.settings.readMode)
        // RTL pager (the next page comes from the left); the page itself lays out as before
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            HorizontalPager(pager, Modifier.weight(1f).fillMaxWidth(), userScrollEnabled = m.prompt == null, key = { pages[it] }) { i ->
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Box(Modifier.fillMaxSize().padding(horizontal = 16.dp)
                        .clickable(remember { MutableInteractionSource() }, null) { chrome = !chrome }) {
                        MushafPage(mushaf, pages[i], view, Modifier.padding(top = 8.dp))
                        if (pages[i] == page) {
                            ui.banner?.let { b ->
                                Banner(if (b.mutasyabihat) "Ayat ini mirip ${mushaf.surah(mushaf.words[b.toWord].surah).name} ${mushaf.words[b.toWord].ayah}. Seharusnya ${mushaf.surah(mushaf.words[b.fromWord].surah).name} ${mushaf.words[b.fromWord].ayah}."
                                       else "Pindah ke ${mushaf.surah(mushaf.words[b.toWord].surah).name} ${mushaf.words[b.toWord].ayah}. Seharusnya ${mushaf.surah(mushaf.words[b.fromWord].surah).name} ${mushaf.words[b.fromWord].ayah}.",
                                    onBack = { m.session.backToExpected() })
                            }
                            if (app.debugOverlay) DebugOverlay(m, app)
                        }
                    }
                }
            }
        }
        BasicText(arabicDigits(pages.getOrElse(pager.currentPage) { page }), Modifier.fillMaxWidth().padding(vertical = 4.dp), style = arabic(14.sp, C.muted, 20.sp).copy(textAlign = TextAlign.Center))
        BasicText(helperText(m, ui, mic, bt), Modifier.fillMaxWidth().padding(horizontal = 24.dp).semantics { liveRegion = LiveRegionMode.Polite },
            style = ui(14.sp, 400, C.text2).copy(textAlign = TextAlign.Center))
        ui.toast?.let { Toast(it) }
        if (chrome) Row(Modifier.fillMaxWidth().height(124.dp).padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween) {
            val hint = ui.hintLevel.values.maxOrNull() ?: 0
            if (app.settings.readMode) Spacer(Modifier.width(84.dp)) // Mode Baca: the text is on screen, no hints
            else ControlButton(Res.drawable.ikon_petunjuk, if (hint > 0) "Petunjuk $hint/3" else "Petunjuk", active = hint > 0) { if (started) m.hint() }
            MicButton(mic, level, app.deps.reducedMotion()) { toggleMic() }
            ControlButton(Res.drawable.ikon_mode, if (app.settings.strict) "Mode Ketat" else "Mode Lancar") {
                val s = app.settings.copy(strict = !app.settings.strict)
                app.update(s); m.session.cfg = s.session(app.deps.logat)
            }
        }
    }
}

private fun helperText(m: Murojaah, ui: app.lisan.session.SessionUi, mic: MicState, bt: Boolean): String = when {
    mic == MicState.DENIED -> "Izin mikrofon ditolak. Aktifkan di Pengaturan HP untuk murojaah."
    mic == MicState.PAUSED || ui.correctingWord >= 0 -> "Dengarkan, lalu ulangi dari kata ini."
    mic == MicState.IDLE -> if (bt) "Earphone Bluetooth menambah jeda suara koreksi. Pakai speaker atau earphone kabel." else "Ketuk mic, lalu mulai membaca."
    ui.repeating -> "Mengulang. Lanjutkan saja."
    else -> {
        val e = ui.states.count { it == WordState.ERROR }; val s = ui.states.count { it == WordState.SKIPPED }
        if (e + s == 0) "Menyimak…" else listOfNotNull(if (e > 0) "$e kata salah" else null, if (s > 0) "$s terlewat" else null).joinToString(", ") + "."
    }
}

@Composable
private fun ControlButton(icon: DrawableResource, label: String, active: Boolean = false, onClick: () -> Unit) {
    Column(Modifier.width(84.dp).height(60.dp).background(if (active) C.accentSoft else Color.Transparent, RoundedCornerShape(14.dp))
        .clickable(role = Role.Button, onClick = onClick), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Icon(painterResource(icon), null, Modifier.size(24.dp), tint = C.text)
        Spacer(Modifier.height(4.dp))
        BasicText(label, style = ui(12.sp, 500, C.text2))
    }
}

@Composable
fun MicButton(state: MicState, level: Float, reducedMotion: Boolean, onClick: () -> Unit) {
    val anim by rememberInfiniteTransition().animateFloat(1f, 1.06f, infiniteRepeatable(tween(900), RepeatMode.Reverse))
    val pulse = if (reducedMotion) 1f else anim
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(104.dp).clickable(role = Role.Button, onClick = onClick).semantics {
            contentDescription = when (state) { MicState.IDLE -> "Mulai menyimak"; MicState.ACTIVE -> "Selesai"; MicState.PAUSED -> "Dijeda"; MicState.DENIED -> "Mikrofon nonaktif" }
        }, contentAlignment = Alignment.Center) {
            Canvas(Modifier.size(104.dp)) {
                val c = Offset(size.width / 2, size.height / 2)
                when (state) {
                    MicState.ACTIVE -> {
                        drawCircle(C.accent.copy(alpha = 0.3f), 52.dp.toPx() * pulse - 1.dp.toPx(), c, style = Stroke(1.5.dp.toPx()))
                        drawCircle(C.accent.copy(alpha = 0.1f), 44.dp.toPx(), c)
                        drawCircle(C.accent.copy(alpha = 0.6f), 44.dp.toPx() - 1.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                    }
                    MicState.PAUSED -> drawCircle(C.muted, 44.dp.toPx() - 1.dp.toPx(), c, style = Stroke(2.dp.toPx()))
                    else -> {}
                }
            }
            val (bg, fg) = when (state) {
                MicState.IDLE, MicState.ACTIVE -> C.accent to C.onAccent
                MicState.PAUSED -> C.surface3 to C.text
                MicState.DENIED -> C.surface2 to C.muted
            }
            Box(Modifier.size(72.dp).background(bg, CircleShape).let { if (state == MicState.DENIED) it.border(1.dp, C.borderStrong, CircleShape) else it },
                contentAlignment = Alignment.Center) {
                Icon(painterResource(if (state == MicState.DENIED) Res.drawable.ikon_mic_mati else Res.drawable.ikon_mic), null, Modifier.size(24.dp), tint = fg)
            }
        }
        when (state) {
            MicState.ACTIVE -> Canvas(Modifier.size(33.dp, 16.dp)) { // level bars
                val hs = floatArrayOf(5f, 10f, 15f, 8f, 12f, 6f); val g = (level * 12f).coerceIn(0.3f, 1f)
                hs.forEachIndexed { i, h -> val hh = h.dp.toPx() * g; drawRoundRect(C.accent, Offset(i * 6.dp.toPx(), (size.height - hh) / 2),
                    androidx.compose.ui.geometry.Size(3.dp.toPx(), hh), androidx.compose.ui.geometry.CornerRadius(1.5.dp.toPx())) }
            }
            MicState.PAUSED -> BasicText("Dijeda sebentar", style = ui(13.sp, 500, C.text2, 16.sp))
            else -> Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun Banner(text: String, onBack: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp).background(C.warningSurface, RoundedCornerShape(16.dp))
        .border(1.dp, C.warningBorder, RoundedCornerShape(16.dp)).padding(start = 16.dp, top = 12.dp, bottom = 12.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically) {
        BasicText(text, Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }, style = ui(14.sp, 500, C.warningText, 20.sp))
        Spacer(Modifier.width(12.dp))
        Box(Modifier.size(87.dp, 44.dp).background(C.warning, RoundedCornerShape(12.dp)).clickable(role = Role.Button, onClick = onBack),
            contentAlignment = Alignment.Center) { BasicText("Kembali", style = ui(14.sp, 600, C.warningOn)) }
    }
}

@Composable
private fun Toast(text: String) {
    Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        Row(Modifier.padding(top = 8.dp).background(C.toastSurface, RoundedCornerShape(14.dp)).border(1.dp, C.toastBorder, RoundedCornerShape(14.dp))
            .padding(start = 10.dp, end = 14.dp, top = 8.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(painterResource(Res.drawable.ikon_centang), null, Modifier.size(24.dp), tint = C.teal)
            Spacer(Modifier.width(8.dp))
            BasicText(text, style = ui(14.sp, 500, C.text))
        }
    }
}

/** Debug overlay (§8): latency per stage p50/p95, chunk size, output route, last event. Tap the Settings title 5×. */
@Composable
private fun DebugOverlay(m: Murojaah, app: AppState) {
    var tick by remember { mutableStateOf(0) }
    LaunchedEffect(Unit) { while (true) { delay(500); tick++ } }
    val lines = buildList {
        add("langkah ${m.pacer.stepMs} ms · lambat ×${(m.pacer.slow * 100).toInt() / 100.0} · route ${if (app.deps.player.isHighLatencyRoute()) "Bluetooth" else "lokal"} · t$tick")
        add("mic ${(20 * kotlin.math.log10(m.level.value + 1e-9f)).toInt()} dBFS · derau ${m.noiseDb.value.toInt()} dBFS · kata ${m.session.wordsRead}")
        for ((k, v) in m.metrics.snapshot()) add("$k p50 ${v.first.fmt()} / p95 ${v.second.fmt()} ms")
        add("event: ${m.metrics.lastEvent}")
    }
    BasicText(lines.joinToString("\n"), Modifier.padding(8.dp).background(Color(0xCC000000)).padding(8.dp),
        style = ui(11.sp, 500, C.accentText, 15.sp))
}

private fun Double.fmt() = ((this * 10).toInt() / 10.0).toString()
