package app.lisan

import app.lisan.align.Skeleton
import app.lisan.data.Logat
import app.lisan.data.Mushaf
import app.lisan.platform.CorrectionPlayer
import app.lisan.session.CorrectionMode
import app.lisan.session.NoiseFloor
import app.lisan.session.RecitationEvent
import app.lisan.session.Session
import app.lisan.session.SessionConfig
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.test.Test

/**
 * The phone's feed measurement offline (tools/make_feed_case.py): Qahtani An-Naba 1-40 clean and with 18 errors,
 * Lancar, correction Langsung, 560 ms steps + ~250 ms inference (Note 9 warm). Report: .cache/feeds/report.txt.
 */
class FeedTest {
    private val dir = File("../.cache/feeds")
    private val modelDir = File("../.cache/models/streaming")

    private class Player : CorrectionPlayer {
        override fun preload(keys: Collection<String>) {}
        override fun play(keys: List<String>, volume: Float, onEnd: (Long) -> Unit): Boolean { onEnd(0); return true }
        override fun playRecording(pcm16k: ShortArray, from: Int, to: Int) {}
        override fun stop(fadeMs: Int) {}
        override val playing = false
        override fun isHighLatencyRoute() = false
    }

    @Test fun feeds() {
        if (!File(dir, "err.json").exists() || !modelDir.exists()) { println("skip: run tools/make_feed_case.py first"); return }
        val mushaf = Mushaf(File("src/commonMain/composeResources/files/juz30.json").readText())
        val logat = Logat(File("src/commonMain/composeResources/files/logat.json").readText()).also { Skeleton.close = it.pairs }
        val vocab = Json.parseToJsonElement(File(modelDir, "quran_ctc_tokens.json").readText()).jsonObject["tokens"]!!
            .jsonArray.map { it.jsonPrimitive.content }.take(1024)
        val blank = vocab.size
        val r0 = mushaf.words.indexOfFirst { it.verseKey == "78:1" }; val r1 = mushaf.words.indexOfLast { it.surah == 78 }
        val t = logat.lancar
        val hold = System.getenv("HOLD")?.toInt() // sweep of SessionConfig.holdMaxFrames
        val cfg = if (hold == null) SessionConfig(strict = false, correction = CorrectionMode.LANGSUNG, okScore = t.ok, suspectScore = t.ragu, errorScore = t.salah)
            else SessionConfig(strict = false, correction = CorrectionMode.LANGSUNG, okScore = t.ok, suspectScore = t.ragu, errorScore = t.salah, holdSoftFrames = hold)
        val out = StringBuilder()
        for (name in listOf("clean", "err")) {
            val meta = Json.parseToJsonElement(File(dir, "$name.json").readText()).jsonObject
            val frames = meta["frames"]!!.jsonPrimitive.int
            val db = meta["db"]!!.jsonArray.map { it.jsonPrimitive.float }
            val gt = meta["gt"]!!.jsonArray.map { it.jsonArray[0].jsonPrimitive.int to it.jsonArray[1].jsonPrimitive.int }
            val labels = meta["labels"]!!.jsonArray.map { it.jsonObject.let { o -> o["word"]!!.jsonPrimitive.int to o["t"]!!.jsonPrimitive.int.toLong() } }
            val fb = ByteBuffer.wrap(File(dir, "$name.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val lp = FloatArray(fb.remaining()).also { fb.get(it) }
            val events = ArrayList<RecitationEvent>()
            val s = Session(mushaf, r0..r1, vocab, blank, Player(), cfg) { events += it }
            val noise = NoiseFloor(); val voiced = BooleanArray(frames)
            for (f in 0 until frames) {
                voiced[f] = noise.update(maxOf(db.getOrElse(f) { -90f }, -60f))
                s.onFrame(lp, f * (blank + 1), (f + 1) * 80L, 0L, voiced[f])
            }
            fun avail(ms: Long) = (ceil(ms / 560.0) * 560).toLong() + 250 // next 560 ms step + inference
            fun id(w: Int) = mushaf.words[r0 + w].id
            fun first(w: Int, vararg kinds: String) = events.firstOrNull { e -> kinds.any { "$e".startsWith("$it(wordId=${id(w)},") } }?.t
            val ok = gt.map { it.first }
            val fa = ok.count { first(it, "WordError", "WordSkipped") != null }
            val faSound = ok.count { first(it, "CorrectionPlayed") != null }
            out.append("$name: Salah palsu $fa/${ok.size}, suara palsu $faSound/${ok.size}")
            if (labels.isNotEmpty()) {
                // "after a pause": a stop of >= 1.1 s (mic level) ended within 2.5 s before the error starts
                fun afterPause(ms: Long): Boolean {
                    var run = 0
                    for (f in 0 until minOf(frames, (ms / 80).toInt())) { if (!voiced[f]) run++ else { if (run >= 14 && ms - f * 80 <= 2500) return true; run = 0 } }
                    return false
                }
                val lat = labels.mapNotNull { (w, ms) -> first(w, "CorrectionPlayed")?.let { Triple(w, avail(it) - ms, afterPause(ms)) } }
                fun p50(xs: List<Long>) = xs.sorted().let { if (it.isEmpty()) -1 else it[(it.size - 1) / 2] }
                fun p95(xs: List<Long>) = xs.sorted().let { if (it.isEmpty()) -1 else it[((it.size - 1) * 0.95).toInt()] }
                out.append(", tanda ${labels.count { (w, _) -> first(w, "WordError", "WordSkipped") != null }}/${labels.size}, suara ${lat.size}/${labels.size}")
                out.append(", kesalahan→suara p50 ${p50(lat.map { it.second })} p95 ${p95(lat.map { it.second })} ms")
                out.append(" (sesudah jeda n=${lat.count { it.third }} p50 ${p50(lat.filter { it.third }.map { it.second })} maks ${lat.filter { it.third }.maxOfOrNull { it.second } ?: -1};")
                out.append(" lainnya n=${lat.count { !it.third }} p50 ${p50(lat.filter { !it.third }.map { it.second })})\n")
                // marks decided after a breath pause between the error and the mark: time from the voice resuming
                // (end of the last >= 1.1 s silence before the mark) to the mark, + the step wait the phone adds
                val held = labels.mapNotNull { (w, ms) ->
                    val mark = first(w, "WordError", "WordSkipped") ?: return@mapNotNull null
                    var run = 0; var resume = -1L
                    for (f in (ms / 80).toInt() until minOf(frames, (mark / 80).toInt())) { if (!voiced[f]) run++ else { if (run >= 14) resume = f * 80L; run = 0 } }
                    if (resume < 0) null else avail(mark) - resume
                }
                out.append("  tanda sesudah jeda napas: n=${held.size}, dari bacaan berlanjut p50 ${p50(held)} maks ${held.maxOrNull() ?: -1} ms\n")
                for ((w, ms) in labels) out.append("  w$w t=$ms jeda=${afterPause(ms)} tanda=${first(w, "WordError", "WordSkipped")?.minus(ms)} suara=${first(w, "CorrectionPlayed")?.let { avail(it) - ms }}\n")
                if (System.getenv("FEED_DEBUG") != null) for ((w, ms) in labels.filter { (w, ms) -> (first(w, "WordError", "WordSkipped") ?: 0) - ms > 4000 }) {
                    out.append("  DEBUG w$w (${mushaf.words[r0 + w].verseKey}#${mushaf.words[r0 + w].position}):\n")
                    events.filter { it.t in ms - 1500..ms + 9000 }.forEach { e ->
                        out.append("     ${e.t - ms} " + "$e".replace(Regex("wordId=([0-9]+)")) { m -> "w=" + (mushaf.indexOf[m.groupValues[1]]!! - r0) } + "\n") }
                    val sil = (ms / 80 until minOf(frames.toLong(), ms / 80 + 110)).map { if (voiced[it.toInt()]) '#' else '.' }.joinToString("")
                    out.append("     mic dari t (80 ms): $sil\n")
                }
            } else out.append("\n")
        }
        File(dir, "report.txt").writeText(out.toString())
        println(out)
    }
}
