package app.lisan

import app.lisan.align.AlignConfig
import app.lisan.align.Skeleton
import app.lisan.data.Logat
import app.lisan.data.Mushaf
import app.lisan.platform.CorrectionPlayer
import app.lisan.session.CorrectionMode
import app.lisan.session.RecitationEvent
import app.lisan.session.Session
import app.lisan.session.SessionConfig
import app.lisan.session.NoiseFloor
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.intOrNull
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.ceil
import kotlin.test.Test

/**
 * §8 harness over .cache/harness (tools/make_harness.py). Prints recall per mistake type, false alarms on words read
 * correctly, corrections triggered by repeats, and detection latency as it would be on the phone
 * (event frame -> its tick is complete -> + inference per tick, Note 9 cold file bench p50). Runs every set that exists:
 * .cache/harness (560 ms steps, the hot-phone mode) and .cache/harness-160 (160 ms steps, LISAN_CHUNK_MS=160).
 */
class HarnessTest {
    private var dir = File("../.cache/harness")
    private val modelDir = File("../.cache/models/streaming")
    private var CHUNK_MS = 560
    private var INFER_MS = 129
    private val ROOM_DB = -60f // quiet room level under studio clips (dBFS)

    private class FakePlayer : CorrectionPlayer {
        var plays = 0
        override fun preload(keys: Collection<String>) {}
        override fun play(keys: List<String>, volume: Float, onEnd: (Long) -> Unit): Boolean { plays++; onEnd(0); return true }
        override fun playRecording(pcm16k: ShortArray, from: Int, to: Int) {}
        override fun stop(fadeMs: Int) {}
        override val playing = false
        override fun isHighLatencyRoute() = false
    }

    class Result(val name: String) {
        val recall = HashMap<String, IntArray>()   // kind -> [hit, total]
        var okWords = 0; var faError = 0; var faSuspect = 0; var faFirst = 0; var faSound = 0
        val soundRecall = sortedMapOf<String, IntArray>()                  // kind -> [sounded, total]
        val longFalse = ArrayList<Int>(); val longOk = ArrayList<Int>()      // whole-surah sessions: false Salah words, all ok words
        val long = IntArray(4) // whole-surah sessions: [cases, false jumps, hints, finished]
        val faByKind = sortedMapOf<String, IntArray>() // kind -> [words read correctly, Salah on them]
        val repeats = sortedMapOf<String, IntArray>() // kind -> [cases, any sound, sound after the breath pause, mark in repeated stretch]
        val soundsAfterPause = HashMap<String, HashMap<String, Set<String>>>() // kind -> clip -> words sounded after the pause
        /** natural repeat cases with a sound on a word its pause-only control (same audio, no repeat) did not sound */
        val repeatCausedClips get() = soundsAfterPause["repeat_nat"].orEmpty().filter { (clip, ws) ->
            (ws - soundsAfterPause["pause_nat"].orEmpty()[clip].orEmpty()).isNotEmpty() }.keys
        val repeatCaused get() = repeatCausedClips.size
        val waqfLong = ArrayList<String>() // waqf notes in whole-surah sessions of correct recitation (all false)
        val faSoundBy = sortedMapOf<String, Int>() // false sounds per case kind
        var makhrajOk = 0 // Ketat makhraj notes on words read correctly (native reciters: all false)
        var openOk = 0; var retractOk = 0; var openErr = 0; var retractErr = 0 // optimistic reveal: correct / wrong words
        val latSound = ArrayList<Long>()
        // error start -> sound, in parts: model writes a letter of what is said instead, aligner marks, sound threshold,
        // chunk wait + inference
        val bd = Array(4) { ArrayList<Long>() }
        val latSuspect = ArrayList<Long>(); val latError = ArrayList<Long>(); val latReveal = ArrayList<Long>(); val latErrBy = sortedMapOf<String, ArrayList<Long>>(); val latJump = ArrayList<Long>()
        fun hit(kind: String, ok: Boolean) { val r = recall.getOrPut(kind) { IntArray(2) }; if (ok) r[0]++; r[1]++ }
        fun p(xs: List<Long>, q: Double) = if (xs.isEmpty()) -1 else xs.sorted()[((xs.size - 1) * q).toInt()]
        override fun toString() = buildString {
            append("$name | ")
            for ((k, v) in recall.toSortedMap()) append("$k ${v[0]}/${v[1]} (${100 * v[0] / maxOf(1, v[1])}%)  ")
            append("| SUARA palsu ${"%.2f".format(100.0 * faSound / maxOf(1, okWords))}% $faSoundBy recall ${soundRecall.entries.joinToString(" ") { (k, v) -> "$k ${v[0]}/${v[1]}" }} ")
            append("| FA salah ${"%.1f".format(100.0 * faError / maxOf(1, okWords))}% ragu ${"%.1f".format(100.0 * faSuspect / maxOf(1, okWords))}% ($okWords kata)")
            append(" (kata pertama $faFirst; per jenis ${faByKind.entries.joinToString(" ") { (k, v) -> "$k ${"%.1f".format(100.0 * v[1] / maxOf(1, v[0]))}%" }})")
            for ((k, v) in repeats) append(" | $k: bunyi ${v[1]}/${v[0]}, sesudah jeda ${v[2]}, tanda di bagian ulang ${v[3]}")
            if (long[0] > 0) append(" | SESI PANJANG ${long[0]}: lompat palsu ${long[1]}, petunjuk ${long[2]}, selesai ${long[3]}, catatan waqaf ${waqfLong.size} $waqfLong")
            append(" | AKIBAT ULANGAN (vs kontrol) $repeatCaused/${repeats["repeat_nat"]?.get(0) ?: 0} ${repeatCausedClips.sorted()}")
            append(" | latensi ragu p50 ${p(latSuspect, .5)} p95 ${p(latSuspect, .95)} · salah p50 ${p(latError, .5)} p95 ${p(latError, .95)} ms")
            append(" · akhir kata→terbuka p50 ${p(latReveal, .5)} p95 ${p(latReveal, .95)} ms")
            if (makhrajOk > 0) append(" | CATATAN MAKHRAJ di kata benar ${"%.1f".format(100.0 * makhrajOk / maxOf(1, okWords))}%")
            append(" | BUKA OPTIMIS kata benar dibuka $openOk, ditarik ${"%.1f".format(100.0 * retractOk / maxOf(1, openOk))}% · kata salah dibuka $openErr, ditarik $retractErr")
            append(" | SUARA kesalahan→bunyi p50 ${p(latSound, .5)} p95 ${p(latSound, .95)} ms (n=${latSound.size}); uraian p50: model ${p(bd[0], .5)} + penyelaras ${p(bd[1], .5)} + ambang ${p(bd[2], .5)} + potongan/inferensi ${p(bd[3], .5)} ms")
            for ((k, v) in latErrBy) append(" · salah[$k] p50 ${p(v, .5)} p95 ${p(v, .95)}")
            append(" · lompat→posisi ketemu (audio) p50 ${p(latJump, .5)} p95 ${p(latJump, .95)} ms")
        }
        val score get() = recall.filterKeys { it != "jump" }.values.sumOf { it[0].toDouble() / maxOf(1, it[1]) } - 3.0 * faError / maxOf(1, okWords)
    }

    private fun run(cfg: SessionConfig, name: String, mushaf: Mushaf, vocab: List<String>, cases: List<kotlinx.serialization.json.JsonObject>): Result {
        val res = Result(name)
        val blank = vocab.size
        for (c in cases) {
            val kind = c["kind"]!!.jsonPrimitive.content
            val r = c["range"]!!.jsonArray.map { it.jsonPrimitive.int }
            val frames = c["frames"]!!.jsonPrimitive.int
            val labels = c["labels"]!!.jsonObject
            val seq = c["seq"]!!.jsonArray.map { it.jsonPrimitive.int }
            val ends = c["ends"]!!.jsonArray.map { it.jsonPrimitive.intOrNull }
            val bytes = File(dir, "%03d.bin".format(c["id"]!!.jsonPrimitive.int)).readBytes()
            val fb = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer()
            val lp = FloatArray(fb.remaining()).also { fb.get(it) }
            val events = ArrayList<RecitationEvent>()
            val player = FakePlayer()
            val s = Session(mushaf, r[0]..r[1], vocab, blank, player, cfg) { events += it }
            // speech spans from the case timing (the app gets this from the mic level): word i runs from the previous
            // end (+700 ms after a pause) to its own end; natural whole-ayah clips are speech between the 800/1500 ms pads
            val spans = ArrayList<LongRange>()
            var prev = 800L; var afterPause = false
            for (e in ends) { if (e == null) { afterPause = true; continue }; spans += (prev + if (afterPause) 700 else 0)..e.toLong(); prev = e.toLong(); afterPause = false }
            // whole-surah sessions know only ayah ends, and each reciter clip carries its own silence: their speech comes
            // from the audio level per 80 ms through the app's NoiseFloor, in a quiet room (studio clips are digital silence)
            val db = c["db"]?.jsonArray?.map { it.jsonPrimitive.float }
            val noise = NoiseFloor()
            fun voiced(f: Int, t: Long) = if (db != null) noise.update(maxOf(db.getOrElse(f) { -90f }, ROOM_DB))
                else spans.any { t in it.first..it.last + 560 } // one 560 ms chunk of slack
            for (f in 0 until frames) {
                val t = (f + 1) * 80L
                s.onFrame(lp, f * (blank + 1), t, 0L, voiced = voiced(f, t))
            }
            fun avail(t: Long) = (ceil(t / CHUNK_MS.toDouble()) * CHUNK_MS).toLong() + INFER_MS
            val flaggedErr = events.filter { it is RecitationEvent.WordError || it is RecitationEvent.WordSkipped }.map {
                if (it is RecitationEvent.WordError) it.wordId else (it as RecitationEvent.WordSkipped).wordId }.toSet()
            val flaggedSus = events.filterIsInstance<RecitationEvent.WordSuspect>().map { it.wordId }.toSet()
            val sounded = events.filterIsInstance<RecitationEvent.CorrectionPlayed>().map { it.wordId }.toSet()
            val opened = events.filterIsInstance<RecitationEvent.WordOpened>().map { it.wordId }.toSet()
            val retracted = events.filterIsInstance<RecitationEvent.WordRetracted>().map { it.wordId }.toSet()
            val labeled = labels.keys.filter { it.toIntOrNull() != null }.map { it.toInt() }.toSet()
            // false alarms over words actually recited correctly
            for (w in seq.filter { it >= 0 && it in r[0]..r[1] && it !in labeled }.toSet()) {
                res.okWords++
                val fk = res.faByKind.getOrPut(kind) { IntArray(2) }; fk[0]++
                if (mushaf.words[w].id in flaggedErr) { res.faError++; fk[1]++; if (w == r[0]) res.faFirst++ }
                if (mushaf.words[w].id in sounded) { res.faSound++; res.faSoundBy[kind] = (res.faSoundBy[kind] ?: 0) + 1 }
                if (mushaf.words[w].id in opened) { res.openOk++; if (mushaf.words[w].id in retracted) res.retractOk++ }
                if (kind == "long") { res.longOk += w; if (mushaf.words[w].id in flaggedErr) res.longFalse += w }
                if (mushaf.words[w].id in flaggedSus && mushaf.words[w].id !in flaggedErr) res.faSuspect++
                if (w in s.notes) res.makhrajOk++
            }
            // §6 word end -> word revealed, on synthetic correct readings (natural clips have no word timings)
            if (kind == "correct") for ((i, w) in seq.withIndex()) {
                val end = ends.getOrNull(i) ?: continue
                events.firstOrNull { (it is RecitationEvent.WordConfirmed || it is RecitationEvent.WordOpened) && "$it".contains("wordId=${mushaf.words[w].id},") }
                    ?.let { res.latReveal += avail(it.t) - end }
            }
            when (kind) {
                "long" -> {
                    res.long[0]++
                    res.long[1] += events.count { it is RecitationEvent.PositionJump }
                    res.long[2] += events.count { it is RecitationEvent.Stall }
                    if (s.uiState.value.finished) res.long[3]++
                    s.waqfNotes.forEach { (w, k) -> res.waqfLong += "${mushaf.words[w].verseKey}#${mushaf.words[w].position}:$k" }
                    if (File(dir, "DEBUG").exists()) events.filter { it is RecitationEvent.PositionJump || it is RecitationEvent.WordError || it is RecitationEvent.Stall }
                        .forEach { e -> debug.appendLine("LONG ${c["clip"]} " + "$e".replace(Regex("(wordId|from|to)=([0-9]+)")) { m -> m.groupValues[1] + "=" + (mushaf.indexOf[m.groupValues[2]]!! - r[0]) }) }
                }
                "skip", "subst" -> for (w in labeled) {
                    val id = mushaf.words[w].id
                    res.hit(kind, id in flaggedErr)
                    res.soundRecall.getOrPut(kind) { IntArray(2) }.let { it[0] += if (id in sounded) 1 else 0; it[1]++ }
                    if (id in opened) { res.openErr++; if (id in retracted) res.retractErr++ }
                    // deviation starts when the previous word ends
                    val prevIdx = seq.indexOfFirst { it == w - 1 }
                    val dev = if (prevIdx >= 0) ends[prevIdx]?.toLong() else null
                    if (dev != null) {
                        events.firstOrNull { (it is RecitationEvent.WordSuspect && it.wordId == id) }?.let { res.latSuspect += avail(it.t) - dev }
                        val mark = events.firstOrNull { (it is RecitationEvent.WordError && it.wordId == id) || (it is RecitationEvent.WordSkipped && it.wordId == id) }
                        mark?.let { res.latError += avail(it.t) - dev; res.latErrBy.getOrPut(kind) { ArrayList() } += avail(it.t) - dev }
                        val sound = events.firstOrNull { it is RecitationEvent.CorrectionPlayed && it.wordId == id }
                        // first letter after the deviation that is not the previous word's late letter
                        val prevSkel = mushaf.words[w - 1].letters
                        val evid = ((dev / 80).toInt() until frames).firstOrNull { f -> var am = 0
                            for (k in 0..blank) if (lp[f * (blank + 1) + k] > lp[f * (blank + 1) + am]) am = k
                            am != blank && Skeleton.of(vocab[am]).let { it.isNotEmpty() && it !in prevSkel } }?.let { (it + 1) * 80L }
                        if (sound != null && mark != null && evid != null && mark.t <= sound.t) {
                            res.latSound += avail(sound.t) - dev
                            res.bd[0] += evid - dev; res.bd[1] += maxOf(0, mark.t - evid); res.bd[2] += sound.t - mark.t; res.bd[3] += avail(sound.t) - sound.t
                        }
                    }
                }
                "jump" -> {
                    val to = labels["jump_to"]!!.jsonPrimitive.int
                    val found = events.firstOrNull { it is RecitationEvent.PositionJump && mushaf.indexOf[it.to]!! in to - 2..to + 6 }
                    res.hit("jump", found != null)
                    if (found != null) res.latJump += found.t - ends[1]!!   // from the end of the last word before the jump
                    if (File(dir, "DEBUG").exists() && res.name == "lancar") debug.appendLine("JUMP case ${c["id"]} end1=${ends[1]} to=${to - r[0]} ends=${ends.take(6)} " +
                        events.filter { it !is RecitationEvent.WordConfirmed }.take(8).joinToString { e -> "$e".replace(Regex("(wordId|from|to)=([0-9]+)")) { m -> m.groupValues[1] + "=" + (mushaf.indexOf[m.groupValues[2]]!! - r[0]) } })
                }
                "repeat", "repeat_nat", "pause_nat" -> {
                    val st = res.repeats.getOrPut(kind) { IntArray(4) }
                    st[0]++
                    // sounds: voice corrections and level-2 hints; "after the pause" = caused by the repeat
                    val pauseMs = ends[seq.indexOf(-1) - 1]!!.toLong()
                    val soundEv = events.filter { it is RecitationEvent.CorrectionPlayed || it is RecitationEvent.Stall && it.level == 2 }
                    val sounds = soundEv.map { it.t }
                    c["clip"]?.jsonPrimitive?.content?.let { clip ->
                        res.soundsAfterPause.getOrPut(kind) { HashMap() }[clip] = soundEv.filter { it.t > pauseMs }
                            .map { if (it is RecitationEvent.CorrectionPlayed) it.wordId else (it as RecitationEvent.Stall).wordId }.toSet()
                    }
                    val twice = seq.filter { it >= 0 }.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
                    if (twice.any { mushaf.words[it].id in flaggedErr }) st[3]++
                    if (sounds.any { it > pauseMs }) st[2]++
                    if (sounds.isNotEmpty()) {
                        st[1]++
                        if (File(dir, "DEBUG").exists() && sounds.any { it > pauseMs }) {
                            debug.appendLine("REPEAT FAIL $kind case ${c["id"]}: said ${seq.map { if (it < 0) "|" else (it - r[0]).toString() }}")
                            events.filter { it !is RecitationEvent.WordConfirmed }.forEach { e ->
                                debug.appendLine("   $e".replace(Regex("wordId=([0-9]+)")) { m -> "w=" + (mushaf.indexOf[m.groupValues[1]]!! - r[0]) })
                            }
                        }
                    }
                }
            }
        }
        return res
    }

    private val debug = StringBuilder()

    @Test fun harness() {
        for ((d, chunk, infer) in listOf(Triple("harness", 560, 129), Triple("harness-160", 160, 92))) {
            dir = File("../.cache/$d"); CHUNK_MS = chunk; INFER_MS = infer
            if (File(dir, "cases.json").exists()) harnessSet()
        }
    }

    private fun harnessSet() {
        val cf = File(dir, "cases.json")
        if (!cf.exists() || !modelDir.exists()) { println("skip: run tools/make_harness.py first"); return }
        debug.clear()
        val mushaf = Mushaf(File("src/commonMain/composeResources/files/juz30.json").readText())
        val logat = Logat(File("src/commonMain/composeResources/files/logat.json").readText()).also { Skeleton.close = it.pairs }
        fun cfg(strict: Boolean) = (if (strict) logat.ketat else logat.lancar).let { t ->
            System.getenv("HOLD")?.toInt().let { h -> if (h == null) SessionConfig(strict = strict, correction = CorrectionMode.LANGSUNG, okScore = t.ok, suspectScore = t.ragu, errorScore = t.salah)
                else SessionConfig(strict = strict, correction = CorrectionMode.LANGSUNG, okScore = t.ok, suspectScore = t.ragu, errorScore = t.salah, holdSoftFrames = h) } }
        val vocab = Json.parseToJsonElement(File(modelDir, "quran_ctc_tokens.json").readText()).jsonObject["tokens"]!!
            .jsonArray.map { it.jsonPrimitive.content }.take(1024)
        val cases = Json.parseToJsonElement(cf.readText()).jsonArray.map { it.jsonObject }
        val out = StringBuilder()
        val results = ArrayList<Result>()
        val grid = System.getProperty("harness.grid") != null || File(dir, "GRID").exists()
        val configs = if (!grid) listOf(cfg(true) to "ketat", cfg(false) to "lancar") else buildList {
            for (jw in listOf(0, 1, 2)) for (jl in listOf(3, 5)) {
                add(SessionConfig(strict = false, correction = CorrectionMode.LANGSUNG, jumpWords = jw, jumpLetters = jl) to "kata=$jw huruf=$jl")
            }
        }
        for ((cfg, name) in configs) results += run(cfg, name, mushaf, vocab, cases).also { out.appendLine(it.toString()) }
        // §3 (owner): false corrections felt most on words with ق/ك: share of false Salah words with them vs all words
        if (!grid) for (r0 in results) run {
            fun qk(w: Int) = mushaf.words[w].letters.any { it == 'ق' || it == 'ك' }
            out.appendLine("Salah palsu sesi panjang (${r0.name}): ${r0.longFalse.size} kata, dengan ق/ك ${r0.longFalse.count(::qk)} " +
                "(${100 * r0.longFalse.count(::qk) / maxOf(1, r0.longFalse.size)}%; dasar ${100 * r0.longOk.count(::qk) / maxOf(1, r0.longOk.size)}% dari semua kata)")
            out.appendLine("  " + r0.longFalse.groupingBy { it }.eachCount().entries.sortedByDescending { it.value }
                .joinToString(" · ") { (w, n) -> "${mushaf.words[w].verseKey}#${mushaf.words[w].position} ${mushaf.words[w].text}×$n" })
        }
        val best = results.maxBy { it.score }
        out.appendLine("BEST: $best")
        File(dir, "report.txt").writeText(out.toString())
        if (debug.isNotEmpty()) File(dir, "debug.txt").writeText(debug.toString())
        println(out)
    }
}
