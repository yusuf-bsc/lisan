package app.lisan.session

/**
 * Picks the graph step (ms of audio per inference call) so the reader never falls behind the mic:
 * the smallest step that keeps up at the phone's current speed, the biggest the queue allows while more than one
 * step is waiting, a bigger step after a few ticks behind, and back down once the smaller one fits again.
 * [base] = cost per step size from the warm-up; [slow] = how much slower the phone runs now (heat, UI load).
 */
class Pacer(private val base: Map<Int, Double>, private val budget: Double = 0.6) {
    private val steps = base.keys.sorted()
    var level = steps.indexOfFirst { base[it]!! <= budget * it }.let { if (it < 0) steps.lastIndex else it }; private set
    var slow = 1.0; private set
    private var behind = 0
    private var calm = 0

    val stepMs get() = steps[level]

    /**
     * The first words of a session: always the largest step. The model's longest look-ahead hears a first word whole
     * more often (276 ayah openings: 9.4% -> 7.2% not heard whole), for ~0.5 s more delay only there (docs/ADR/0021).
     */
    var opening = false

    /** Step to run now with [queuedMs] of audio waiting, or 0 to wait for more. */
    fun next(queuedMs: Int): Int = when {
        opening -> if (queuedMs >= steps.last()) steps.last() else 0
        queuedMs < stepMs -> 0
        queuedMs >= 2 * stepMs -> steps.last { it <= queuedMs } // catching up: fewest calls for the queued audio
        else -> stepMs
    }

    /** After a step of [step] ms that took [costMs], with [queuedMs] still waiting. */
    fun done(step: Int, costMs: Double, queuedMs: Int) {
        slow = 0.8 * slow + 0.2 * costMs / base[step]!!
        if (queuedMs > stepMs) { // more than one step behind the mic
            calm = 0
            if (++behind >= BEHIND_TICKS && level < steps.lastIndex) { level++; behind = 0 }
        } else {
            behind = 0
            val lower = if (level > 0) steps[level - 1] else 0
            if (queuedMs < MIN_STEP && ++calm >= CALM_TICKS && lower > 0 && base[lower]!! * slow <= DOWN_LOAD * lower) { level--; calm = 0 }
        }
    }

    private companion object {
        const val BEHIND_TICKS = 3
        const val CALM_TICKS = 25
        const val DOWN_LOAD = 0.75 // a smaller step is taken back once it would use at most 75% of real time
        const val MIN_STEP = 160
    }
}
