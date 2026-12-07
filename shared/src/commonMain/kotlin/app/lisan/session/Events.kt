package app.lisan.session

enum class ErrorKind { SUBSTITUTION, HARAKAT, LETTER }

/** BRIEF v2 §5.7. [t] = audio time in ms from the mic sample counter. */
sealed interface RecitationEvent {
    val t: Long
    data class WordConfirmed(val wordId: String, override val t: Long) : RecitationEvent
    data class WordOpened(val wordId: String, override val t: Long) : RecitationEvent    // shown before it is confirmed
    data class WordRetracted(val wordId: String, override val t: Long) : RecitationEvent // ... and taken back (Ragu/Salah)
    data class WordSuspect(val wordId: String, val score: Float, override val t: Long) : RecitationEvent
    data class WordError(val wordId: String, val kind: ErrorKind, val heard: String?, override val t: Long) : RecitationEvent
    data class WordSkipped(val wordId: String, override val t: Long) : RecitationEvent
    data class WordInserted(val afterWordId: String, val heard: String?, override val t: Long) : RecitationEvent
    data class SelfCorrected(val wordId: String, override val t: Long) : RecitationEvent
    data class RepeatStarted(val fromWordId: String, val toWordId: String, override val t: Long) : RecitationEvent
    data class RepeatEnded(val wordId: String, override val t: Long) : RecitationEvent
    data class PositionJump(val from: String, val to: String, val mutasyabihat: Boolean, override val t: Long) : RecitationEvent
    data class Stall(val wordId: String, val level: Int, override val t: Long) : RecitationEvent
    data class CorrectionPlayed(val wordId: String, val audioStartT: Long, override val t: Long) : RecitationEvent
    data class RepeatedAfterCorrection(val wordId: String, override val t: Long) : RecitationEvent
}

/** HANDOFF "State kata". */
enum class WordState { HIDDEN, REVEALED, SUSPECT, ERROR, SKIPPED, SELF_CORRECTED, HINTED, CORRECTING, CORRECTED_AFTER_LISTEN }

enum class CorrectionMode { LANGSUNG, AKHIR_AYAT, MATI }
