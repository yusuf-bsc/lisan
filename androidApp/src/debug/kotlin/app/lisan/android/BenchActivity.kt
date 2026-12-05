package app.lisan.android

import android.app.Activity
import android.os.Bundle
import android.os.Debug
import android.os.PowerManager
import android.util.Log
import android.widget.TextView
import app.lisan.asr.Recognizer
import app.lisan.platform.AndroidAudioInput
import app.lisan.platform.AndroidCorrectionPlayer
import app.lisan.platform.ModelFiles
import app.lisan.platform.OrtAcousticModel
import app.lisan.platform.nowNs
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * Native benchmark (BRIEF v2 §3). Debug builds only.
 *   adb push clips: files/bench/NNN.f32 (16 kHz float32), then
 *   adb shell am start -n app.lisan.debug/app.lisan.android.BenchActivity [--es parts file,mic,player] [--es threads 1,2,4]
 *     [--es chunks 160,320,560] [--es model /sdcard/.../other.onnx] [--ez xnnpack true] [--es affinity "6;7;8"]
 * Result: files/bench-result.json, progress in logcat tag LisanBench.
 */
class BenchActivity : Activity() {
    private lateinit var view: TextView
    private val out = JSONObject()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        view = TextView(this).apply { setTextColor(-1); textSize = 12f }
        setContentView(view)
        window.addFlags(android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        val parts = (intent.getStringExtra("parts") ?: "file,mic,player").split(",")
        val threads = (intent.getStringExtra("threads") ?: "1,2,4").split(",").map { it.toInt() }
        val mic = intent.getIntExtra("micSeconds", 20)
        Thread {
            try { run(parts, threads, mic) } catch (t: Throwable) { log("ERROR $t"); Log.e(TAG, "bench", t) }
            out.put("done", true)
            File(getExternalFilesDir(null), "bench-result.json").writeText(out.toString(1))
            log("DONE")
        }.start()
    }

    private fun log(s: String) { Log.i(TAG, s); runOnUiThread { view.append(s + "\n") } }

    private fun thermal() = (getSystemService(POWER_SERVICE) as PowerManager).currentThermalStatus

    private fun pssMb(): Double = Debug.MemoryInfo().also { Debug.getMemoryInfo(it) }.totalPss / 1024.0

    private fun stats(xs: List<Double>): JSONObject {
        val s = xs.sorted()
        fun p(q: Double) = s[((s.size - 1) * q).toInt()]
        return JSONObject().put("n", s.size).put("p50", p(0.5)).put("p95", p(0.95)).put("max", s.last())
    }

    private fun greedy(lp: FloatArray, v: Int, blank: Int, last: IntArray, outIds: MutableList<Int>) {
        for (t in 0 until lp.size / v) {
            var best = 0; var bv = Float.NEGATIVE_INFINITY
            for (k in 0 until v) if (lp[t * v + k] > bv) { bv = lp[t * v + k]; best = k }
            if (best != blank && best != last[0]) outIds += best
            last[0] = best
        }
    }

    private fun run(parts: List<String>, threadsList: List<Int>, micSeconds: Int) {
        out.put("device", android.os.Build.MODEL).put("sdk", android.os.Build.VERSION.SDK_INT)
        out.put("thermalStart", thermal()).put("pssStartMb", pssMb())
        var t = nowNs()
        val modelFile = intent.getStringExtra("model")?.let { File(it) } ?: ModelFiles.ensure(this)
        val xnnpack = intent.getBooleanExtra("xnnpack", false)
        val affinity = intent.getStringExtra("affinity")
        val chunks = (intent.getStringExtra("chunks") ?: "160,320,560").split(",")
        out.put("model", modelFile.name).put("xnnpack", xnnpack)
        out.put("modelCopyMs", (nowNs() - t) / 1e6)
        val spec = ModelFiles.spec(this)
        val clips = File(getExternalFilesDir(null), "bench").listFiles { f -> f.name.endsWith(".f32") }!!.sortedBy { it.name }
        val audio = clips.flatMap { f ->
            val bb = ByteBuffer.wrap(f.readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            FloatArray(bb.remaining()).also { bb.get(it) }.toList() + List(8000) { 0f }
        }.toFloatArray()
        log("audio ${audio.size / 16000.0} s from ${clips.size} clips")

        if ("file" in parts) {
            val res = JSONArray()
            for (threads in threadsList) {
                t = nowNs()
                val model = OrtAcousticModel(modelFile.path, threads, xnnpack, affinity)
                val loadMs = (nowNs() - t) / 1e6
                val rec = Recognizer(spec, model)
                for ((label, chunk, steps) in listOf(Triple("160", 2560, 1), Triple("320", 2560, 2), Triple("560", 8960, 1)).filter { it.first in chunks }) {
                    rec.reset()
                    repeat(5) { rec.push(FloatArray(chunk)) } // warm-up
                    rec.reset()
                    val times = ArrayList<Double>()
                    val ids = ArrayList<Int>(); val last = intArrayOf(-1)
                    val tick = chunk * steps
                    var i = 0; var total = 0.0
                    while (i + tick <= audio.size) {
                        val t0 = nowNs()
                        repeat(steps) { s ->
                            val lp = rec.push(audio.copyOfRange(i + s * chunk, i + (s + 1) * chunk))
                            greedy(lp, spec.vocabSize, spec.blank, last, ids)
                        }
                        val ms = (nowNs() - t0) / 1e6
                        times += ms; total += ms; i += tick
                    }
                    val tickMs = tick / 16.0
                    val st = stats(times.drop(3))
                    val text = ids.joinToString("") { spec.vocab[it] }.replace('▁', ' ').trim()
                    res.put(JSONObject().put("threads", threads).put("chunkMs", label).put("loadMs", loadMs)
                        .put("tick", st).put("budgetRatioP50", st.getDouble("p50") / tickMs)
                        .put("budgetRatioP95", st.getDouble("p95") / tickMs).put("rtf", total / (i / 16.0))
                        .put("pssMb", pssMb()).put("thermal", thermal()).put("text", text.take(300)))
                    log("model=${modelFile.name} xnnpack=$xnnpack aff=$affinity threads=$threads chunk=$label p50=${"%.1f".format(st.getDouble("p50"))} p95=${"%.1f".format(st.getDouble("p95"))} ms (tick $tickMs) thermal=${thermal()}")
                    log("  ${text.take(80)}")
                }
                model.close()
            }
            out.put("file", res)
        }

        if ("mic" in parts) {
            val threads = intent.getIntExtra("micThreads", threadsList.last())
            val chunk = intent.getIntExtra("micChunk", 2560)
            val model = OrtAcousticModel(modelFile.path, threads, xnnpack, affinity)
            val rec = Recognizer(spec, model)
            repeat(5) { rec.push(FloatArray(chunk)) }; rec.reset()
            val q = LinkedBlockingQueue<Pair<FloatArray, Long>>()
            val input = AndroidAudioInput()
            val readLag = ArrayList<Double>()
            val ok = input.start(chunk) { pcm, cap -> readLag += (nowNs() - cap) / 1e6; q.put(pcm to cap) }
            log("mic started=$ok aec=${input.aecEnabled}; recite for $micSeconds s")
            val toLogits = ArrayList<Double>(); val infer = ArrayList<Double>()
            val ids = ArrayList<Int>(); val last = intArrayOf(-1)
            var dropped = 0
            val end = nowNs() + micSeconds * 1_000_000_000L
            while (nowNs() < end) {
                val (pcm, cap) = q.poll(500, TimeUnit.MILLISECONDS) ?: continue
                if (q.size > 2) dropped++
                val t0 = nowNs()
                greedy(rec.push(pcm), spec.vocabSize, spec.blank, last, ids)
                infer += (nowNs() - t0) / 1e6
                toLogits += (nowNs() - cap) / 1e6
            }
            input.stop(); model.close()
            out.put("mic", JSONObject().put("threads", threads).put("chunkSamples", chunk).put("aec", input.aecEnabled)
                .put("captureToRead", stats(readLag.drop(3))).put("captureToLogits", stats(toLogits.drop(3)))
                .put("infer", stats(infer.drop(3))).put("backlogTicks", dropped)
                .put("text", ids.joinToString("") { spec.vocab[it] }.replace('▁', ' ').trim()))
            log("mic capture->logits p50=${stats(toLogits.drop(3)).getDouble("p50")} ms")
        }

        if ("player" in parts) {
            val player = AndroidCorrectionPlayer(this)
            t = nowNs()
            val pcm = player.clip("078_001_001")
            val decodeMs = (nowNs() - t) / 1e6
            t = nowNs()
            player.preload(listOf("078_001_002", "078_002_001", "078_002_002", "078_002_003"))
            val preload4Ms = (nowNs() - t) / 1e6
            val lat = ArrayList<Double>()
            repeat(20) {
                val done = java.util.concurrent.CountDownLatch(1)
                player.play(listOf("078_001_001"), 0.3f) { done.countDown() }
                done.await(3, TimeUnit.SECONDS)
                lat += player.lastStartLatencyNs / 1e6
                Thread.sleep(150)
            }
            out.put("player", JSONObject().put("decodeFirstMs", decodeMs).put("decode4Ms", preload4Ms)
                .put("samples", pcm?.size ?: -1).put("playToOut", stats(lat))
                .put("highLatencyRoute", player.isHighLatencyRoute()))
            log("player play->out p50=${stats(lat).getDouble("p50")} ms, decode ${decodeMs} ms, samples=${pcm?.size}")
        }
        out.put("thermalEnd", thermal()).put("pssEndMb", pssMb())
    }

    companion object { const val TAG = "LisanBench" }
}
