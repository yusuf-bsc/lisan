package app.lisan

import app.lisan.session.NoiseFloor
import app.lisan.session.Pacer
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class PacingTest {
    /** 5-minute session on a phone that heats up (2.2x slower from 60 s) and cools again (from 200 s). */
    @Test fun pacerNeverFallsMoreThanASecondBehindAndStepsBackDown() {
        val base = mapOf(160 to 76.0, 560 to 111.0, 1120 to 160.0) // Note 9 cold warm-up
        val pacer = Pacer(base)
        assertEquals(160, pacer.stepMs)
        fun factor(t: Double) = if (t in 60_000.0..200_000.0) 2.2 else 1.0
        var t = 0.0; var next = 80.0
        val arrivals = ArrayDeque<Double>()
        var maxLag = 0.0
        fun deliver() { while (next <= t) { arrivals.addLast(next); next += 80.0 } }
        while (t < 300_000) {
            deliver()
            val step = pacer.next(arrivals.size * 80)
            if (step == 0) { t = next; continue }
            val cost = base[step]!! * factor(t)
            t += cost
            var last = 0.0
            repeat(step / 80) { last = arrivals.removeFirst() }
            deliver()
            maxLag = maxOf(maxLag, t - last)
            pacer.done(step, cost, arrivals.size * 80)
            if (t in 120_000.0..121_000.0) assertTrue(pacer.stepMs >= 560, "hot phone must use a bigger step")
        }
        assertTrue(maxLag < 1000, "max lag $maxLag ms")
        assertEquals(160, pacer.stepMs, "back to the small step once cool")
    }

    @Test fun openingUsesTheLargestStep() {
        val pacer = Pacer(mapOf(560 to 100.0, 1120 to 131.0))
        pacer.opening = true
        assertEquals(0, pacer.next(560)) // waits for a whole large step
        assertEquals(1120, pacer.next(1120))
        pacer.opening = false
        assertEquals(560, pacer.next(560))
    }

    @Test fun noiseFloorFollowsTheRoom() {
        val nf = NoiseFloor()
        repeat(20) { nf.update(-70f) }
        assertEquals(-70f, nf.floorDb, 0.5f)
        assertTrue(nf.update(-30f))           // recitation
        assertFalse(nf.update(-66f))          // room noise
        repeat(120) { nf.update(-50f) }       // the room gets noisier (fan): learned within seconds
        assertEquals(-50f, nf.floorDb, 1f)
        assertFalse(nf.update(-48f))
        assertTrue(nf.update(-30f))
        repeat(60) { i -> nf.update(if (i % 4 == 0) -48f else -28f) } // recitation with gaps keeps the floor
        assertTrue(nf.floorDb < -45f, "floor ${nf.floorDb}")
    }
}
