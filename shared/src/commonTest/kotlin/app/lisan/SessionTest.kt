package app.lisan

import app.lisan.align.PositionFinder
import app.lisan.data.Mushaf
import app.lisan.platform.CorrectionPlayer
import app.lisan.platform.nowNs
import app.lisan.session.CorrectionMode
import app.lisan.session.RecitationEvent
import app.lisan.session.Session
import app.lisan.session.SessionConfig
import app.lisan.session.WordState
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

/** Synthetic CTC frames: one peaky frame per token, blanks between tokens and words. */
class SessionTest {
    // vocab: 0..9 letters "▁a".."j", 10 = fatha, 11 = kasra; blank = 12
    private val vocab = listOf("▁ب", "ت", "▁ث", "ج", "▁ح", "خ", "▁د", "ذ", "▁ر", "ز", "َ", "ِ")
    private val blank = vocab.size
    private val V = blank + 1

    /** 3 ayahs: 1:1 = w0 w1 w2, 1:2 = w3 w4 w5 w6, 1:3 = w7 w8 w9 w10 (w9,w10 = w3,w4 repeated phrase). */
    private val wordTokens = listOf(
        intArrayOf(0, 1, 10), intArrayOf(2, 3), intArrayOf(4, 5, 11),
        intArrayOf(6, 7, 10), intArrayOf(8, 9), intArrayOf(0, 3, 11), intArrayOf(2, 5),
        intArrayOf(4, 1), intArrayOf(8, 7, 10), intArrayOf(6, 7, 10), intArrayOf(8, 9),
    )
    private val verse = listOf("1:1", "1:1", "1:1", "1:2", "1:2", "1:2", "1:2", "1:3", "1:3", "1:3", "1:3")

    private fun mushaf(marks: Map<Int, Char> = emptyMap()): Mushaf {
        val pos = HashMap<String, Int>()
        val ws = wordTokens.indices.joinToString(",") { i ->
            val p = pos.merge(verse[i], 1, Int::plus)!!
            """{"id":${100 + i},"verse_key":"${verse[i]}","position":$p,"page_number":1,"line_number":${1 + i / 4},
               "char_type_name":"word","code_v2":"x","text_uthmani":"w$i${marks[i]?.let { " $it" } ?: ""}","tokens":[${wordTokens[i].joinToString(",")}],
               "norm":"${wordTokens[i].joinToString("") { vocab[it].replace("▁", "") }}"}"""
        }
        return Mushaf("""{"pages":[1],"surahs":[{"id":1,"name_arabic":"x","name":"x","name_id":"x","verses":3}],
            "header_lines":[],"words":[$ws]}""")
    }

    private fun frame(tok: Int): FloatArray = FloatArray(V) { -12f }.also { it[tok] = 0f; if (tok != blank) it[blank] = -6f }

    private fun say(vararg ws: IntArray, pauseFrames: Int = 2): List<FloatArray> = buildList {
        for (w in ws) {
            for (t in w) { add(frame(t)); add(frame(blank)) }
            repeat(pauseFrames) { add(frame(blank)) }
        }
    }

    private fun w(i: Int) = wordTokens[i]

    private class Run(val session: Session, val events: List<RecitationEvent>)

    private fun run(frames: List<FloatArray>, cfg: SessionConfig = SessionConfig(correction = CorrectionMode.MATI), marks: Map<Int, Char> = emptyMap()): Run {
        val ev = ArrayList<RecitationEvent>()
        val s = Session(mushaf(marks), 0..10, vocab, blank, null, cfg) { ev += it }
        val all = frames + List(10) { frame(blank) }
        all.forEachIndexed { i, f -> s.onFrame(f, 0, i * 80L, i.toLong()) }
        return Run(s, ev)
    }

    @Test fun correctReadingConfirmsEveryWordAndNoErrors() {
        val r = run(say(*Array(11) { w(it) }))
        assertTrue(r.session.states.all { it == WordState.REVEALED }, r.session.states.toList().toString())
        assertTrue(r.events.none { it is RecitationEvent.WordError || it is RecitationEvent.WordSuspect || it is RecitationEvent.WordSkipped })
    }

    @Test fun skippedWordIsMarked() {
        val r = run(say(w(0), w(1), w(2), w(3), w(5), w(6), w(7)))
        assertEquals(WordState.SKIPPED, r.session.states[4])
        assertEquals(WordState.REVEALED, r.session.states[5])
        assertTrue(r.events.any { it is RecitationEvent.WordSkipped && it.wordId == "104" })
    }

    @Test fun substitutedWordIsError() {
        val r = run(say(w(0), w(1), w(2), intArrayOf(3, 9, 1), w(4), w(5)))
        assertEquals(WordState.ERROR, r.session.states[3], r.session.states.toList().toString() + r.events.filter { it !is RecitationEvent.WordConfirmed })
        assertEquals(WordState.REVEALED, r.session.states[4])
    }

    /** The stream start loses letters (عَمَّ heard as أَ): only missing letters on the first word is Ragu, not Salah. */
    @Test fun firstWordWithLettersMissingIsRaguButALetterForeignToItIsSalah() {
        val missing = run(say(intArrayOf(0, 10), w(1), w(2), w(3)))
        assertEquals(WordState.SUSPECT, missing.session.states[0], missing.events.filter { it !is RecitationEvent.WordConfirmed }.toString())
        assertTrue(missing.events.none { it is RecitationEvent.WordError })
        val later = run(say(w(0), w(1), w(2), intArrayOf(6, 10), w(4), w(5)))
        assertEquals(WordState.ERROR, later.session.states[3], "the same loss later in the session is Salah")
        val foreign = run(say(intArrayOf(0, 9), w(1), w(2), w(3)))
        assertEquals(WordState.ERROR, foreign.session.states[0], foreign.events.filter { it !is RecitationEvent.WordConfirmed }.toString())
    }

    // one wrong harakat is one token, and the model often leaves harakat out of correct recitation, so the aligner may
    // pass it: never Salah or a correction sound for it (Ketat cannot promise a mark either, docs/STATUS.md)
    @Test fun harakatSwapIsNeverSalah() {
        val wrong = intArrayOf(6, 7, 11) // w3 with kasra instead of fatha
        val frames = say(w(0), w(1), w(2), wrong, w(4), w(5))
        val ketat = run(frames)
        assertTrue(ketat.session.states[3] in setOf(WordState.SUSPECT, WordState.REVEALED))
        assertTrue(ketat.events.none { it is RecitationEvent.WordError })
        val lancar = run(frames, SessionConfig(strict = false, correction = CorrectionMode.MATI))
        assertEquals(WordState.REVEALED, lancar.session.states[3], lancar.session.states.toList().toString())
    }

    // ز said as ذ (a makhraj pair in logat.json): Ketat notes it as Ragu without a sound, Lancar takes it as read
    @Test fun makhrajPairIsRaguWithNoteInKetatOnly() {
        val frames = say(w(0), w(1), w(2), w(3), intArrayOf(8, 7), w(5), w(6))
        val ketat = run(frames, SessionConfig(correction = CorrectionMode.MATI))
        assertEquals(WordState.SUSPECT, ketat.session.states[4], ketat.events.toString())
        assertEquals("ز", ketat.session.notes[4])
        assertTrue(ketat.events.none { it is RecitationEvent.WordError || it is RecitationEvent.WordSkipped })
        val lancar = run(frames, SessionConfig(strict = false, correction = CorrectionMode.MATI))
        assertEquals(WordState.REVEALED, lancar.session.states[4])
        assertTrue(lancar.session.notes.isEmpty())
    }

    // waqf notes (no sound): 1:2 = w3 w4 w5 w6, a breath stop = 20 silent frames (1.6 s)
    private val stop = List(20) { frame(blank) }

    @Test fun stopAtLaMarkIsNoted() {
        val r = run(say(w(0), w(1), w(2), w(3), w(4)) + stop + say(w(5), w(6), w(7)), marks = mapOf(4 to 'ۙ'))
        assertEquals(mapOf(4 to "berhenti_la"), r.session.waqfNotes.toMap())
    }

    @Test fun readingThroughLazimIsNotedStoppingIsNot() {
        val through = run(say(w(0), w(1), w(2), w(3), w(4), w(5), w(6)), marks = mapOf(4 to 'ۘ'))
        assertEquals(mapOf(4 to "lewat_lazim"), through.session.waqfNotes.toMap())
        val stopped = run(say(w(0), w(1), w(2), w(3), w(4)) + stop + say(w(5), w(6)), marks = mapOf(4 to 'ۘ'))
        assertTrue(stopped.session.waqfNotes.isEmpty(), stopped.session.waqfNotes.toString())
    }

    @Test fun ibtidaFromMidSentenceOnlyWhenNotGoingBack() {
        val on = run(say(w(0), w(1), w(2), w(3), w(4)) + stop + say(w(5), w(6)))
        assertEquals(mapOf(5 to "ibtida"), on.session.waqfNotes.toMap())
        val back = run(say(w(0), w(1), w(2), w(3), w(4)) + stop + say(w(3), w(4), w(5), w(6)))
        assertTrue(back.session.waqfNotes.isEmpty(), back.session.waqfNotes.toString())
        val atAyahEnd = run(say(w(0), w(1), w(2)) + stop + say(w(3), w(4)))
        assertTrue(atAyahEnd.session.waqfNotes.isEmpty())
    }

    @Test fun stopInsideAWordIsNoted() {
        val r = run(say(w(0), w(1), w(2)) + listOf(frame(6), frame(blank)) + stop + say(intArrayOf(7, 10), w(4), w(5)))
        assertEquals("tengah_kata", r.session.waqfNotes[3], r.session.waqfNotes.toString())
    }

    @Test fun repeatingBackIsNotAnError() {
        // read to w5, breathe, restart from w3 (start of ayah), continue
        val r = run(say(w(0), w(1), w(2), w(3), w(4), w(5)) + List(6) { frame(blank) } + say(w(3), w(4), w(5), w(6), w(7)))
        assertTrue(r.events.none { it is RecitationEvent.WordError || it is RecitationEvent.WordSkipped }, r.events.toString())
        assertTrue(r.events.any { it is RecitationEvent.RepeatStarted }, r.events.toString())
        assertTrue((0..7).all { r.session.states[it] == WordState.REVEALED })
    }

    @Test fun repeatedPhrasePrefersForward() {
        // w9 w10 equal w3 w4: reading straight through must not be taken as a repeat
        val r = run(say(*Array(11) { w(it) }))
        assertTrue(r.events.none { it is RecitationEvent.RepeatStarted })
    }

    @Test fun selfCorrectionByRepeat() {
        val r = run(say(w(0), w(1), w(2), intArrayOf(3, 9, 1), w(4)) + say(w(3), w(4), w(5), w(6)))
        assertEquals(WordState.SELF_CORRECTED, r.session.states[3], r.events.toString())
        assertTrue(r.events.any { it is RecitationEvent.SelfCorrected })
    }

    @Test fun stallGivesHintAfterThreeSeconds() {
        val r = run(say(w(0), w(1)) + List(40) { frame(blank) })
        assertEquals(WordState.HINTED, r.session.states[2])
        assertTrue(r.events.any { it is RecitationEvent.Stall && it.level == 1 })
    }

    @Test fun correctionAudioPickedUpByMicIsIgnored() {
        var end: ((Long) -> Unit)? = null
        val player = object : CorrectionPlayer {
            override fun preload(keys: Collection<String>) {}
            override fun play(keys: List<String>, volume: Float, onEnd: (Long) -> Unit): Boolean { end = onEnd; return true }
            override fun playRecording(pcm16k: ShortArray, from: Int, to: Int) {}
            override fun stop(fadeMs: Int) {}
            override val playing get() = end != null
            override fun isHighLatencyRoute() = false
        }
        val s = Session(mushaf(), 0..10, vocab, blank, player, SessionConfig(correction = CorrectionMode.LANGSUNG)) {}
        var t = 0L
        fun feed(fs: List<FloatArray>, cap: () -> Long) = fs.forEach { s.onFrame(it, 0, t, cap()); t += 80 }
        feed(say(w(0), w(1), w(3), w(4)) + List(10) { frame(blank) }) { nowNs() }
        assertTrue(end != null, "skipped word should start a correction")
        val during = s.states[2]
        feed(say(w(2)) + List(6) { frame(blank) }) { nowNs() } // the reciter's word, heard by the mic while gated
        assertEquals(during, s.states[2])
        end!!(nowNs())
        feed(say(w(2)) + List(6) { frame(blank) }) { nowNs() + 1_000_000_000L } // the user repeats it after the gate
        assertTrue(s.states[2] != during, s.states.toList().toString())
    }

    private class Recorder : CorrectionPlayer {
        val played = ArrayList<List<String>>()
        override fun preload(keys: Collection<String>) {}
        override fun play(keys: List<String>, volume: Float, onEnd: (Long) -> Unit): Boolean { played += keys; onEnd(0); return true }
        override fun playRecording(pcm16k: ShortArray, from: Int, to: Int) {}
        override fun stop(fadeMs: Int) {}
        override val playing = false
        override fun isHighLatencyRoute() = false
    }

    private fun live(frames: List<FloatArray>, cfg: SessionConfig, player: CorrectionPlayer? = null): Run {
        val ev = ArrayList<RecitationEvent>()
        val s = Session(mushaf(), 0..10, vocab, blank, player, cfg) { ev += it }
        frames.forEachIndexed { i, f -> s.onFrame(f, 0, (i + 1) * 80L, 0L) }
        return Run(s, ev)
    }

    // forgot the next ayah: waqf is left alone, then first letter, the reciter's first words, the whole ayah
    @Test fun ayahEndWaitsThenHintsLikeATeacher() {
        val spoken = say(w(0), w(1), w(2))
        val p = Recorder()
        val r = live(spoken + List(120) { frame(blank) }, SessionConfig(correction = CorrectionMode.MATI), p)
        val stalls = r.events.filterIsInstance<RecitationEvent.Stall>()
        assertEquals(listOf(1, 2, 3), stalls.map { it.level })
        val end = (spoken.size - 3) * 80L // silence counts from the last token; say() ends with 3 blank frames
        assertTrue(stalls[0].t - end in 4000L..4400L, "hint 1 at ${stalls[0].t - end} ms")
        assertTrue(stalls[1].t - stalls[0].t in 1900L..2200L && stalls[2].t - stalls[1].t in 2900L..3200L)
        assertTrue(stalls.all { it.wordId == "103" }, "hints are for the next ayah's first word")
        assertEquals(listOf(3), p.played.map { it.size }, "hint 2 plays the first 3 words of the ayah")
        assertTrue((3..6).all { r.session.states[it] == WordState.HINTED }, "hint 3 shows the ayah")
    }

    /** Frames from 80 ms on; [voiced] = the mic heard speech (mumbling the model writes as blanks). */
    private fun feed(frames: List<FloatArray>, player: CorrectionPlayer, voiced: (Int) -> Boolean = { false }): Pair<Session, List<RecitationEvent>> {
        val ev = ArrayList<RecitationEvent>()
        val s = Session(mushaf(), 0..10, vocab, blank, player, SessionConfig(correction = CorrectionMode.MATI)) { ev += it }
        frames.forEachIndexed { i, f -> s.onFrame(f, 0, (i + 1) * 80L, 0L, voiced(i)) }
        return s to ev
    }

    // forgot the next ayah: the reader repeats the ayah's last words (the second time cut short) instead of staying
    // silent, then recalls it. Hint without waiting for silence; the marker moves on the next ayah's first letter.
    @Test fun ayahEndRepeatedTwiceThenContinues() {
        val head = say(w(0), w(1), w(2)) + say(w(1), w(2)) + say(w(1))
        val (s, ev) = feed(head + say(w(3), w(4), w(5), w(6)) + List(10) { frame(blank) }, Recorder())
        val stalls = ev.filterIsInstance<RecitationEvent.Stall>()
        assertEquals("103", stalls.firstOrNull()?.wordId, ev.toString())
        assertTrue(stalls.first().t <= head.size * 80L, "hint 1 while repeating, at ${stalls.first().t} ms")
        assertTrue(ev.none { it is RecitationEvent.WordError || it is RecitationEvent.WordSkipped }, ev.toString())
        assertTrue((3..6).all { s.states[it] == WordState.REVEALED }, s.states.toList().toString())
        val moved = ev.first { it is RecitationEvent.WordConfirmed && it.wordId == "103" }.let { (it as RecitationEvent.WordConfirmed).t }
        assertTrue(moved - head.size * 80L <= 8 * 80L, "next ayah's first word confirmed ${moved - head.size * 80L} ms after it began")
    }

    @Test fun ayahEndRepeatedWithoutContinuingGetsAllHints() {
        val head = say(w(0), w(1), w(2)) + say(w(1), w(2)) + say(w(1), w(2)) + say(w(1), w(2))
        val p = Recorder()
        val (s, ev) = feed(head + List(90) { frame(blank) }, p) { it >= head.size } // then mumbles: never silent
        val stalls = ev.filterIsInstance<RecitationEvent.Stall>()
        assertEquals(listOf(1, 2, 3), stalls.map { it.level }, ev.toString())
        assertTrue(stalls.all { it.wordId == "103" })
        assertTrue(stalls[1].t - stalls[0].t in 1900L..2200L && stalls[2].t - stalls[1].t in 2900L..3200L)
        assertEquals(listOf(3), p.played.map { it.size }, "hint 2 plays the first 3 words of the next ayah")
        assertTrue((3..6).all { s.states[it] == WordState.HINTED })
        assertTrue(ev.none { it is RecitationEvent.WordError || it is RecitationEvent.WordSkipped }, ev.toString())
    }

    @Test fun ayahEndMumblingGetsHintAfterThreeSeconds() {
        val spoken = say(w(0), w(1), w(2))
        val (_, ev) = feed(spoken + List(50) { frame(blank) }, Recorder()) { it >= spoken.size }
        val first = ev.filterIsInstance<RecitationEvent.Stall>().firstOrNull()
        assertEquals("103", first?.wordId, ev.toString())
        assertTrue(first!!.t - spoken.size * 80L in 2600L..3300L, "hint 1 at ${first.t - spoken.size * 80L} ms of mumbling")
    }

    @Test fun lastAyahReadEndsTheSessionWithoutHints() {
        val r = live(say(*Array(11) { w(it) }) + List(30) { frame(blank) }, SessionConfig(correction = CorrectionMode.MATI))
        assertTrue(r.session.uiState.value.finished)
        assertTrue(r.events.none { it is RecitationEvent.Stall })
    }

    @Test fun readModeGivesNoHints() {
        val r = live(say(w(0), w(1)) + List(120) { frame(blank) }, SessionConfig(correction = CorrectionMode.MATI, hints = false))
        assertTrue(r.events.none { it is RecitationEvent.Stall })
    }

    @Test fun finderGivesNoPositionWhenTwoPlacesFitEqually() {
        // the same word twice in the range (ٱلْجِبَالُ in An-Naba 78:20 and Al-Qari'ah 101:5): no jump to either
        val f = PositionFinder(listOf(intArrayOf(1, 2, 3, 4, 5), intArrayOf(9, 8, 7, 6, 10), intArrayOf(1, 2, 3, 4, 5)))
        assertNull(f.find(intArrayOf(1, 2, 3, 4, 5)))
        assertEquals(1, f.find(intArrayOf(9, 8, 7, 6, 10))?.word)
    }
}
