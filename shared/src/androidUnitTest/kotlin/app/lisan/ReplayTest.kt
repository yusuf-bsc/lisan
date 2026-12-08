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
import kotlin.test.Test

/**
 * A recorded session replayed offline (tools/make_replay.py): its events with word positions, and the model's letters
 * in a time window. Diagnosis only, runs when REPLAY is set:
 *   REPLAY=<name> FROM=2:1 [WINDOW=9-25] gradlew :shared:testDebugUnitTest --tests app.lisan.ReplayTest
 * Mushaf: juz 30 + the juz packages in .cache/packs. Report: .cache/replay/<name>.txt
 */
class ReplayTest {
    private class Player : CorrectionPlayer {
        override fun preload(keys: Collection<String>) {}
        override fun play(keys: List<String>, volume: Float, onEnd: (Long) -> Unit): Boolean { onEnd(0); return true }
        override fun playRecording(pcm16k: ShortArray, from: Int, to: Int) {}
        override fun stop(fadeMs: Int) {}
        override val playing = false
        override fun isHighLatencyRoute() = false
    }

    @Test fun replay() {
        val name = System.getenv("REPLAY") ?: return
        val dir = File("../.cache/replay")
        val packs = File("../.cache/packs").listFiles { f -> f.isDirectory }.orEmpty().sortedBy { it.name }
            .map { File(it, it.name + ".json") }.filter { it.exists() }.map { it.readText() }
        val mushaf = Mushaf(packs + File("src/commonMain/composeResources/files/juz30.json").readText())
        val logat = Logat(File("src/commonMain/composeResources/files/logat.json").readText()).also { Skeleton.close = it.pairs }
        val vocab = Json.parseToJsonElement(File("../.cache/models/streaming/quran_ctc_tokens.json").readText()).jsonObject["tokens"]!!
            .jsonArray.map { it.jsonPrimitive.content }.take(1024)
        val blank = vocab.size
        val from = mushaf.words.indexOfFirst { it.verseKey == (System.getenv("FROM") ?: "1:1") }
        val juz = mushaf.words[from].juz
        val range = from..mushaf.words.indexOfLast { it.juz == juz }
        val strict = System.getenv("STRICT") == "1"
        val t = if (strict) logat.ketat else logat.lancar
        val cfg = SessionConfig(strict = strict, correction = CorrectionMode.LANGSUNG, okScore = t.ok, suspectScore = t.ragu, errorScore = t.salah)
        val meta = Json.parseToJsonElement(File(dir, "$name.json").readText()).jsonObject
        val frames = meta["frames"]!!.jsonPrimitive.int
        val db = meta["db"]!!.jsonArray.map { it.jsonPrimitive.float }
        val times = meta["t"]?.jsonArray?.map { it.jsonPrimitive.int.toLong() } ?: List(frames) { (it + 1) * 80L } // audio time per frame
        val fb = ByteBuffer.wrap(File(dir, "$name.bin").readBytes()).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
        val lp = FloatArray(fb.remaining()).also { fb.get(it) }
        val out = StringBuilder()
        fun pos(id: String) = mushaf.indexOf[id]?.let { "${mushaf.words[it].verseKey}#${mushaf.words[it].position} ${mushaf.words[it].text}" } ?: id
        val s = Session(mushaf, range, vocab, blank, Player(), cfg) { e ->
            out.append("%6.2f  ".format(e.t / 1000.0) + "$e".replace(Regex("wordId=([0-9]+)")) { m -> pos(m.groupValues[1]) } + "\n")
        }
        val noise = NoiseFloor()
        val voiced = db.map { noise.update(maxOf(it, -60f)) }
        for (f in 0 until frames) s.onFrame(lp, f * (blank + 1), times[f], 0L, voiced.getOrElse((times[f] / 80 - 1).toInt()) { false })
        System.getenv("WINDOW")?.split("-")?.map { (it.toDouble() * 1000).toLong() }?.let { (a, b) ->
            out.append("\nmodel letters ${a / 1000.0}-${b / 1000.0} s (audio time: best token; a stretch heard again shows twice):\n")
            for (f in 0 until frames) {
                if (times[f] !in a..b) continue
                var am = 0; for (k in 0..blank) if (lp[f * (blank + 1) + k] > lp[f * (blank + 1) + am]) am = k
                if (am != blank) out.append("  %6.2f %s\n".format(times[f] / 1000.0, vocab[am]))
            }
        }
        File(dir, "$name.txt").writeText(out.toString())
        println(out)
    }
}
