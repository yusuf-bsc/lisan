package app.lisan.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import app.lisan.asr.Recognizer
import app.lisan.data.Logat
import app.lisan.data.PackList
import app.lisan.data.Waktu
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.text.font.FontFamily
import app.lisan.tajwid.TajwidCheck
import app.lisan.tajwid.TajwidModel
import app.lisan.data.Mushaf
import app.lisan.db.LisanDb
import app.lisan.platform.AudioInput
import app.lisan.platform.CorrectionPlayer
import app.lisan.session.CorrectionMode
import app.lisan.session.MicState
import app.lisan.session.Murojaah
import app.lisan.session.SessionConfig
import app.lisan.session.SessionLog
import app.lisan.session.Summary

/** Platform pieces the shared app needs (androidApp builds this). */
class AppDeps(
    val mushaf: Mushaf,
    val logat: Logat, // letter pairs + thresholds (files/logat.json); its pairs are already in Skeleton.close
    val tajwid: TajwidCheck? = null,          // per-ayah tajwid references (files/tajwid30.json)
    val tajwidModel: () -> TajwidModel? = { null },
    val isHot: () -> Boolean = { false },
    val input: AudioInput,
    val player: CorrectionPlayer,
    val db: LisanDb,
    val hasMic: () -> Boolean,
    val requestMic: (onResult: (Boolean) -> Unit) -> Unit,
    /** Copies the model out of the APK, loads it and warms it up. Runs off the main thread. */
    val prepare: suspend (onProgress: (Float) -> Unit) -> Recognizer,
    val vibrate: () -> Unit,
    /** Screen stays on during a reading: with the screen off the app is in the background and the mic hears silence. */
    val keepScreenOn: (Boolean) -> Unit = {},
    val wallClockMs: () -> Long,
    /** Local calendar day (days since 1970-01-01) of a wall-clock time. */
    val localEpochDay: (wallMs: Long) -> Long,
    val reducedMotion: () -> Boolean,
    /** Local session log for diagnosis (debug builds), or null. */
    val openLog: (label: String) -> SessionLog? = { null },
    // juz packages (docs/ADR/0016): the bundled list, what is installed, a download the user started, a restart to load it
    val packs: PackList? = null,
    val installedJuz: () -> Set<Int> = { setOf(30) },
    val download: suspend (PackList.Pack, onProgress: (Float) -> Unit) -> Result<Unit> = { _, _ -> Result.failure(UnsupportedOperationException()) },
    val restart: () -> Unit = {},
    val pageFont: (page: Int) -> FontFamily? = { null }, // QCF page fonts of downloaded juz
    // home background (design/HANDOFF.md): the period's image from the platform (res/drawable-nodpi), status bar icons
    val latar: @Composable (Waktu) -> Painter? = { null },
    val statusBarDarkIcons: (Boolean) -> Unit = {},
    val forceWaktu: Int? = null, // debug builds: `--ei waktu 0..5` shows one variant (screenshots)
)

data class Settings(
    val correction: CorrectionMode = CorrectionMode.LANGSUNG,
    val volume: Float = 0.8f,
    val strict: Boolean = false, // Lancar by default (owner, 2026-12-06): harakat are not supported yet
    val hideAyahNumbers: Boolean = true,
    val vibrate: Boolean = true,
    val textScale: Float = 1f,
    val fixedSky: Int = -1,     // -1 follows the prayer times, otherwise index into Waktu.entries (one fixed home variant)
    val nama: String = "",      // optional, for the greeting
    val kota: String = "Jakarta", // prayer times for the home background (KOTA; no location permission)
    val readMode: Boolean = false, // Mode Baca (text visible) instead of Hafalan; last choice is kept
    val stallMidMs: Int = 3000,    // silence before a hint, mid-ayah
    val stallAyahMs: Int = 4000,   // silence before a hint, at an ayah end (waqf)
    val onboarded: Boolean = false,
) {
    fun session(logat: Logat) = (if (strict) logat.ketat else logat.lancar).let { t ->
        SessionConfig(strict = strict, correction = correction, volume = volume, stallMs = stallMidMs, ayahStallMs = stallAyahMs,
            hints = !readMode, okScore = t.ok, suspectScore = t.ragu, errorScore = t.salah)
    }

    companion object {
        fun load(db: LisanDb): Settings {
            val q = db.lisanQueries
            fun g(k: String) = q.getSetting(k).executeAsOneOrNull()
            val d = Settings()
            return Settings(
                correction = g("correction")?.let { CorrectionMode.valueOf(it) } ?: d.correction,
                volume = g("volume")?.toFloat() ?: d.volume,
                strict = g("strict")?.toBoolean() ?: d.strict,
                hideAyahNumbers = g("hideAyahNumbers")?.toBoolean() ?: d.hideAyahNumbers,
                vibrate = g("vibrate")?.toBoolean() ?: d.vibrate,
                textScale = g("textScale")?.toFloat() ?: d.textScale,
                fixedSky = g("fixedSky")?.toInt() ?: d.fixedSky,
                nama = g("nama") ?: d.nama,
                kota = g("kota") ?: d.kota,
                readMode = g("readMode")?.toBoolean() ?: d.readMode,
                stallMidMs = g("stallMidMs")?.toInt() ?: d.stallMidMs,
                stallAyahMs = g("stallAyahMs")?.toInt() ?: d.stallAyahMs,
                onboarded = g("onboarded")?.toBoolean() ?: d.onboarded,
            )
        }
    }

    fun save(db: LisanDb) {
        val q = db.lisanQueries
        q.transaction {
            q.putSetting("correction", correction.name); q.putSetting("volume", volume.toString())
            q.putSetting("strict", strict.toString()); q.putSetting("hideAyahNumbers", hideAyahNumbers.toString())
            q.putSetting("vibrate", vibrate.toString()); q.putSetting("textScale", textScale.toString())
            q.putSetting("fixedSky", fixedSky.toString()); q.putSetting("readMode", readMode.toString())
            q.putSetting("nama", nama); q.putSetting("kota", kota)
            q.putSetting("stallMidMs", stallMidMs.toString()); q.putSetting("stallAyahMs", stallAyahMs.toString())
            q.putSetting("onboarded", onboarded.toString())
        }
    }
}

sealed interface Screen {
    data object Onboarding : Screen
    data object Home : Screen
    data class Reading(val m: Murojaah, val autoStart: Boolean = false) : Screen
    data class Result(val s: Summary, val range: IntRange) : Screen
    data object SettingsScreen : Screen
    data object About : Screen
}

class AppState(val deps: AppDeps) {
    var settings by mutableStateOf(Settings.load(deps.db))
    var screen: Screen by mutableStateOf(if (settings.onboarded) Screen.Home else Screen.Onboarding)
    var recognizer: Recognizer? by mutableStateOf(null)
    var prepareProgress by mutableStateOf(0f)
    var prepareError: String? by mutableStateOf(null)
    var rangeSheet by mutableStateOf(false)
    var debugOverlay by mutableStateOf(false)
    var quizRange: IntRange? = null // the range a Kuis draws from: "Soal kuis berikutnya" on its summary

    fun update(s: Settings) { settings = s; s.save(deps.db) }

    fun saveSession(sum: Summary, range: IntRange) {
        val q = deps.db.lisanQueries
        q.transaction {
            val ws = deps.mushaf.words
            q.insertSession(deps.wallClockMs(), sum.label, ws[range.first].id.toLong(), ws[range.last].id.toLong(), sum.wordsRead.toLong(),
                sum.errors.size.toLong(), sum.hints.toLong(), sum.score.toLong())
            val id = q.lastId().executeAsOne()
            for (e in sum.errors) q.insertError(id, ws[e.word].id.toLong(), ws[e.word].page.toLong(), e.kind)
            // mistakes come back on the following days and leave after 3 correct days in a row (docs/ADR/0018)
            val today = deps.localEpochDay(deps.wallClockMs())
            val wrong = sum.errors.map { it.word }.toSet()
            for (w in range.first until minOf(range.first + sum.wordsRead, range.last + 1)) {
                val wid = ws[w].id.toLong()
                if (w in wrong) q.reviewMistake(wid, ws[w].page.toLong(), today + 1)
                else if ((q.reviewOf(wid).executeAsOneOrNull()?.due ?: Long.MAX_VALUE) <= today) { q.reviewCorrect(today + 1, wid); q.reviewDone(wid) }
            }
        }
    }
}

/**
 * Juz downloads, kept for the whole process rather than in a list row: a row scrolled away, the sheet closed or the
 * reload after another juz used to hide a running download, and tapping Unduh again wrote the same .part twice.
 */
object Downloads {
    sealed interface Status {
        data class Running(val percent: Int) : Status
        data class Failed(val why: String) : Status
        data object Done : Status // installed, loaded at the next reload
    }

    val status = MutableStateFlow<Map<Int, Status>>(emptyMap())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    /** Starts [pack] unless it is already running (taps come on the main thread). */
    fun start(pack: PackList.Pack, download: suspend (PackList.Pack, onProgress: (Float) -> Unit) -> Result<Unit>): Job? {
        if (status.value[pack.juz] is Status.Running) return null
        set(pack.juz, Status.Running(0))
        return scope.launch {
            var last = 0
            download(pack) { p -> val pc = (p * 100).toInt(); if (pc != last) { last = pc; set(pack.juz, Status.Running(pc)) } }
                .onSuccess { set(pack.juz, Status.Done) }
                .onFailure { e ->
                    // JuzPacks' own reasons (require/check/error) are short Indonesian; system I/O messages are not
                    val why = if (e is IllegalStateException || e is IllegalArgumentException) e.message else null
                    set(pack.juz, Status.Failed(why ?: "koneksi terputus atau penyimpanan penuh"))
                }
        }
    }

    /** Installed juz are loaded by a reload once nothing is downloading; true = reload now (and forget them). */
    fun takeReload(): Boolean {
        val s = status.value
        if (Status.Done !in s.values || s.values.any { it is Status.Running }) return false
        status.update { m -> m.filterValues { it != Status.Done } }
        return true
    }

    private fun set(juz: Int, s: Status) = status.update { it + (juz to s) }
}

/** Page font of a downloaded juz (juz 30's fonts are compose resources). */
val LocalPageFont = staticCompositionLocalOf<(Int) -> FontFamily?> { { null } }

@Composable
fun LisanApp(deps: AppDeps) {
    val app = remember { AppState(deps) }
    val scope = rememberCoroutineScope()
    val downloads by Downloads.status.collectAsState()
    // a downloaded juz is loaded by restarting the activity: never during a reading, and only once all downloads ended
    LaunchedEffect(downloads, app.screen) { if (app.screen == Screen.Home && Downloads.takeReload()) deps.restart() }
    CompositionLocalProvider(LocalPageFont provides deps.pageFont) { Box(Modifier.fillMaxSize().background(C.bg)) {
        when (val s = app.screen) {
            Screen.Onboarding -> OnboardingScreen(app)
            Screen.Home -> HomeScreen(app, scope)
            is Screen.Reading -> key(s.m) { MurojaahScreen(app, s.m, scope, s.autoStart) } // fresh screen state per run (a swipe starts one)
            is Screen.Result -> SummaryScreen(app, s.s, s.range, scope)
            Screen.SettingsScreen -> SettingsScreen(app)
            Screen.About -> AboutScreen(app)
        }
        if (app.rangeSheet) RangeSheet(app, scope)
    }
    }
}

/**
 * Sessions stored word indices of the juz-30-only mushaf until juz packages came (indices shift when one is added);
 * they now store QF word ids. One-time conversion of the old rows, before anything else reads or writes them.
 */
suspend fun migrateWordIds(db: LisanDb, juz30Only: suspend () -> Mushaf) {
    val q = db.lisanQueries
    if (q.getSetting("wordIds").executeAsOneOrNull() == "1") return
    val ws = juz30Only().words
    fun id(i: Long) = ws.getOrNull(i.toInt())?.id?.toLong() ?: i
    q.transaction {
        q.sessionWords().executeAsList().forEach { q.setSessionWords(id(it.first_word), id(it.last_word), it.id) }
        val errs = q.allErrors().executeAsList() // no row key: rewrite them all
        q.deleteErrors()
        errs.forEach { q.insertError(it.session_id, id(it.word), it.page, it.kind) }
        q.putSetting("wordIds", "1")
    }
}

/**
 * Kuis (docs/ADR/0018) from an ayah of [range]: "ayat berikutnya" shows an ayah and the next one is read from memory;
 * "lanjutkan ayat" shows the first 3 words of an ayah (of at least 6) and the rest is read. The reading may go on past
 * the asked ayah to the end of [range]; the summary offers the next question.
 */
fun AppState.startQuiz(range: IntRange, scope: kotlinx.coroutines.CoroutineScope, random: kotlin.random.Random = kotlin.random.Random.Default) {
    val ws = deps.mushaf.words
    fun end(a: Int) = ws.indexOfLast { it.verseKey == ws[a].verseKey }
    fun text(r: IntRange) = r.joinToString(" ") { ws[it].text }
    val starts = range.filter { ws[it].position == 1 && end(it) <= range.last }
    // an ayah can be asked after the previous one, or by its first words when it has at least 6
    val options = starts.indices.filter { it > 0 || end(starts[it]) - starts[it] >= 5 }
    if (options.isEmpty()) return
    val i = options[random.nextInt(options.size)]; val a = starts[i]
    quizRange = range
    if (i > 0 && (random.nextBoolean() || end(a) - a < 5)) {
        val prev = starts[i - 1]
        startReading(a..range.last, "Kuis · ayat berikutnya", scope, "Ayat sebelumnya (${ws[prev].verseKey}). Baca ayat sesudahnya:" to text(prev..end(prev)))
    } else startReading(a + 3..range.last, "Kuis · lanjutkan ayat", scope, "Lanjutkan ayat ${ws[a].verseKey}:" to text(a..a + 2))
}

/** Starts a run over [range] (word indices) once the recognizer is ready; [autoStart] opens the mic at once. */
fun AppState.startReading(range: IntRange, label: String, scope: kotlinx.coroutines.CoroutineScope, prompt: Pair<String, String>? = null,
                          autoStart: Boolean = false) {
    val rec = recognizer ?: return
    val m = Murojaah(deps.mushaf, rec, deps.input, deps.player, range, label, settings.session(deps.logat), scope, deps.openLog(label),
        tajwid = deps.tajwid, tajwidModel = deps.tajwidModel, isHot = deps.isHot, prompt = prompt)
    screen = Screen.Reading(m, autoStart)
    rangeSheet = false
}

/**
 * A page swiped to in the reading screen: murojaah from its first word to the end of its juz. A run in progress is
 * saved (as if finished there) and the mic stays on.
 */
fun AppState.startFromPage(page: Int, current: Murojaah, scope: kotlinx.coroutines.CoroutineScope) {
    val ws = deps.mushaf.words
    val a = ws.indexOfFirst { it.page == page }
    if (a < 0) return
    val listening = current.mic.value != MicState.IDLE && current.mic.value != MicState.DENIED
    if (listening) { val s = current.stop(); if (s.wordsRead > 0) saveSession(s, current.range) }
    startReading(a..ws.indexOfLast { it.juz == ws[a].juz }, "Hal. $page", scope, autoStart = listening)
}

