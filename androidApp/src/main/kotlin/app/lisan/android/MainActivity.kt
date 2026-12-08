package app.lisan.android

import android.util.Log
import android.Manifest
import android.content.pm.ApplicationInfo
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.lisan.asr.Recognizer
import app.lisan.align.Skeleton
import app.lisan.data.loadMushaf
import app.lisan.data.loadPackList
import app.lisan.platform.JuzPacks
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.res.painterResource
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.core.view.WindowCompat
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.compose.ui.text.font.FontFamily
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import app.lisan.data.loadLogat
import app.lisan.platform.OrtTajwidModel
import app.lisan.tajwid.loadTajwid
import app.lisan.db.LisanDb
import app.lisan.platform.AndroidAudioInput
import app.lisan.platform.AudioInput
import app.lisan.platform.AndroidCorrectionPlayer
import app.lisan.platform.ModelFiles
import app.lisan.platform.OrtAcousticModel
import app.lisan.session.SessionLog
import app.lisan.ui.AppDeps
import app.lisan.ui.migrateWordIds
import app.lisan.ui.LisanApp
import kotlinx.coroutines.launch
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone

class MainActivity : ComponentActivity() {
    private var micCallback: ((Boolean) -> Unit)? = null
    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micCallback?.invoke(ok); micCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen() // Theme.Lisan.Starting: navy + app icon until the first frame
        // drawn behind the bars (home images reach the top); light icons by default, the home switches per image
        enableEdgeToEdge(SystemBarStyle.dark(android.graphics.Color.TRANSPARENT), SystemBarStyle.dark(android.graphics.Color.BLACK))
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val mushaf = loadMushaf(JuzPacks.texts(applicationContext) { File(it, "juz${it.name}.json") })
            val db = LisanDb(AndroidSqliteDriver(LisanDb.Schema, applicationContext, "lisan.db"))
            migrateWordIds(db) { loadMushaf() }
            val packs = runCatching { loadPackList() }.getOrNull()
            val logat = loadLogat().also { Skeleton.close = it.pairs } // before any aligner is built
            val debuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
            // debug builds: `am start ... --es feed <file.f32>` replaces the mic with a recording played in real time
            val feed = intent.getStringExtra("feed")?.takeIf { debuggable }?.let { File(it) }
            val deps = AppDeps(
                mushaf = mushaf,
                logat = logat,
                tajwid = loadTajwid(JuzPacks.texts(applicationContext) { File(it, "tajwid.json") }),
                packs = packs,
                installedJuz = { JuzPacks.juz(applicationContext) + 30 },
                download = { p, onProgress ->
                    withContext(Dispatchers.IO) { runCatching { JuzPacks.download(applicationContext, packs?.base.orEmpty(), p, onProgress) } }
                },
                restart = { recreate() },
                latar = { w -> painterResource(LATAR[w.ordinal]) },
                statusBarDarkIcons = { dark -> WindowCompat.getInsetsController(window, window.decorView).isAppearanceLightStatusBars = dark },
                forceWaktu = intent.getIntExtra("waktu", -1).takeIf { debuggable && it in 0..5 },
                pageFont = { page -> pageFonts.getOrPut(page) { JuzPacks.pageFont(applicationContext, page)?.let { FontFamily(Font(it)) } } },
                tajwidModel = { tajwidModel },
                isHot = { OrtTajwidModel.isHot(applicationContext) },
                input = if (feed != null) FeedAudioInput(feed) else AndroidAudioInput(),
                player = AndroidCorrectionPlayer(applicationContext),
                db = db,
                hasMic = { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
                requestMic = { cb -> micCallback = cb; micRequest.launch(Manifest.permission.RECORD_AUDIO) },
                prepare = { progress -> prepare(progress) },
                vibrate = { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(40, 120)) },
                keepScreenOn = { on ->
                    if (on) window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                    else window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
                },
                wallClockMs = { System.currentTimeMillis() },
                localEpochDay = { ms -> (ms + TimeZone.getDefault().getOffset(ms)) / 86_400_000L },
                reducedMotion = { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f },
                openLog = { if (debuggable) FileSessionLog(File(getExternalFilesDir(null), "sessions")) else null },
            )
            setContent { LisanApp(deps) }
        }
    }

    private fun prepare(progress: (Float) -> Unit): Recognizer {
        val file = ModelFiles.ensure(applicationContext) { progress(it * 0.9f) }
        val rec = Recognizer(ModelFiles.spec(applicationContext), OrtAcousticModel(file.path, THREADS))
        // warm-up and calibration: cost of each graph step size right now; the Pacer starts from these (a warm or
        // throttled Note 9 runs ~2x slower, so the starting step differs between a cold and a warm phone)
        fun cost(stepMs: Int, runs: Int) = List(runs) { val t = System.nanoTime(); rec.push(FloatArray(stepMs * 16)); (System.nanoTime() - t) / 1e6 }
            .drop(1).sorted().let { it[it.size / 2] }
        rec.stepCostMs = mapOf(560 to cost(560, 4), 1120 to cost(1120, 3)) // no 160 ms step (Recognizer.stepCostMs)
        // debug builds: `--ei step 560` pins the graph step (same phone, same feed, step size A/B)
        val pin = intent.getIntExtra("step", 0).takeIf { applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0 }
        if (pin in rec.stepCostMs) rec.stepCostMs = rec.stepCostMs.filterKeys { it == pin }
        Log.i("Lisan", "warm-up step cost ms ${rec.stepCostMs}")
        rec.reset()
        progress(1f)
        return rec
    }

    private val pageFonts = HashMap<Int, FontFamily?>() // QCF fonts of downloaded pages

    // home backgrounds per Waktu (design/assets/latar, re-encoded JPEG q90: design/HANDOFF.md)
    private val LATAR = intArrayOf(R.drawable.beranda_subuh, R.drawable.beranda_zhuhur, R.drawable.beranda_ashar,
        R.drawable.beranda_maghrib, R.drawable.beranda_isya, R.drawable.beranda_sepertiga_malam)

    // tajweed-v2 for the per-ayah notes: loaded on first use (on the notes thread), kept for the app's life
    private val tajwidModel by lazy { runCatching { OrtTajwidModel(OrtTajwidModel.file(applicationContext).path) }.getOrNull() }

    companion object {
        /** Note 9 benchmark (docs/STATUS.md): 4 threads. */
        const val THREADS = 4
    }
}

/** Debug: a 16 kHz float32 recording delivered in real time as if from the mic (end-to-end test without acoustics). */
private class FeedAudioInput(private val file: File) : AudioInput {
    @Volatile private var running = false
    private var thread: Thread? = null

    override fun start(chunkSamples: Int, onChunk: (FloatArray, Long) -> Unit): Boolean {
        val bb = java.nio.ByteBuffer.wrap(file.readBytes()).order(java.nio.ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val pcm = FloatArray(bb.remaining()).also { bb.get(it) }
        running = true
        thread = Thread({
            val t0 = System.nanoTime()
            var i = 0
            while (running) {
                val due = t0 + (i + 1L) * chunkSamples * 1_000_000_000L / 16000
                while (System.nanoTime() < due) Thread.sleep(1)
                val piece = FloatArray(chunkSamples) { k -> pcm.getOrElse(i * chunkSamples + k) { 0f } } // silence after the end
                onChunk(piece, due)
                i++
            }
        }, "lisan-feed").apply { start() }
        return true
    }

    override fun stop() { running = false; thread?.join(500); thread = null }
}

/**
 * Session log (debug builds): files/sessions/<date>.jsonl on external app storage, plus <date>.f32 (16 kHz float32,
 * the `--es feed` format) of the session audio; the newest 10 files are kept. Release builds write nothing.
 */
private class FileSessionLog(private val dir: File) : SessionLog {
    // made on the first line: a screen left without reading (a page swipe) writes nothing and deletes nothing
    private val stamp by lazy {
        dir.mkdirs()
        dir.listFiles()?.groupBy { it.nameWithoutExtension }?.toSortedMap(reverseOrder())?.values?.drop(KEEP - 1)?.flatten()?.forEach { it.delete() }
        File(dir, SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(Date()))
    }
    private val out by lazy { File(stamp.path + ".jsonl").bufferedWriter() }
    private var closed = false
    private var lines = 0

    // flushed every second or so: the log must survive the app being killed mid-session
    @Synchronized override fun line(json: String) { if (!closed) { out.write(json); out.newLine(); if (++lines % 16 == 0) out.flush() } }
    override fun audio(pcm16k: ShortArray) {
        if (lines == 0 || pcm16k.isEmpty()) return
        Thread({
            val bb = java.nio.ByteBuffer.allocate(pcm16k.size * 4).order(java.nio.ByteOrder.LITTLE_ENDIAN)
            for (s in pcm16k) bb.putFloat(s / 32768f)
            File(stamp.path + ".f32").writeBytes(bb.array())
        }, "lisan-log-audio").start()
    }
    @Synchronized override fun close() { if (!closed) { closed = true; if (lines > 0) out.close() } }

    private companion object { const val KEEP = 20 } // sessions (.jsonl + .f32), ~4 MB audio per minute
}
