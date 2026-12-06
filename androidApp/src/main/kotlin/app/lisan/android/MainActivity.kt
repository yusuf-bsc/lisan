package app.lisan.android

import android.util.Log
import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.VibrationEffect
import android.os.Vibrator
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.lifecycle.lifecycleScope
import app.cash.sqldelight.driver.android.AndroidSqliteDriver
import app.lisan.asr.Recognizer
import app.lisan.data.loadJuz30
import app.lisan.db.LisanDb
import app.lisan.platform.AndroidAudioInput
import app.lisan.platform.AndroidCorrectionPlayer
import app.lisan.platform.ModelFiles
import app.lisan.platform.OrtAcousticModel
import app.lisan.ui.AppDeps
import app.lisan.ui.LisanApp
import kotlinx.coroutines.launch
import java.util.Calendar
import java.util.TimeZone

class MainActivity : ComponentActivity() {
    private var micCallback: ((Boolean) -> Unit)? = null
    private val micRequest = registerForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        micCallback?.invoke(ok); micCallback = null
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        lifecycleScope.launch {
            val mushaf = loadJuz30()
            val deps = AppDeps(
                mushaf = mushaf,
                input = AndroidAudioInput(),
                player = AndroidCorrectionPlayer(applicationContext),
                db = LisanDb(AndroidSqliteDriver(LisanDb.Schema, applicationContext, "lisan.db")),
                hasMic = { checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED },
                requestMic = { cb -> micCallback = cb; micRequest.launch(Manifest.permission.RECORD_AUDIO) },
                prepare = { progress -> prepare(progress) },
                vibrate = { getSystemService(Vibrator::class.java)?.vibrate(VibrationEffect.createOneShot(40, 120)) },
                wallClockMs = { System.currentTimeMillis() },
                localHour = { Calendar.getInstance().let { it.get(Calendar.HOUR_OF_DAY) + it.get(Calendar.MINUTE) / 60.0 } },
                localEpochDay = { ms -> (ms + TimeZone.getDefault().getOffset(ms)) / 86_400_000L },
                reducedMotion = { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f },
            )
            setContent { LisanApp(deps) }
        }
    }

    private fun prepare(progress: (Float) -> Unit): Recognizer {
        val file = ModelFiles.ensure(applicationContext) { progress(it * 0.9f) }
        val rec = Recognizer(ModelFiles.spec(applicationContext), OrtAcousticModel(file.path, THREADS))
        // warm-up, and calibration: 320 ms ticks only if a 160 ms step leaves 40% headroom right now (a warm or
        // throttled Note 9 runs ~2x slower, and 320 ms would then fall behind the mic); otherwise 560 ms
        val ms = List(6) { val t = System.nanoTime(); rec.push(FloatArray(STEP)); (System.nanoTime() - t) / 1e6 }.drop(2).sorted()
        rec.tickMs = if (ms[ms.size / 2] <= 0.6 * 160) 320 else 560
        if (rec.tickMs == 560) repeat(3) { rec.push(FloatArray(8960)) }
        Log.i("Lisan", "warm-up 160 ms step p50 ${ms[ms.size / 2]} ms -> tick ${rec.tickMs} ms")
        rec.reset()
        progress(1f)
        return rec
    }

    companion object {
        /** Note 9 (docs/STATUS.md): 4 threads; a 320 ms tick runs as two 160 ms graph steps. */
        const val THREADS = 4
        const val STEP = 2560
    }
}
