package app.lisan.session

/**
 * Room noise floor in dBFS from 80 ms mic pieces: the quietest piece of the last ~6 s (minimum statistics), smoothed.
 * Calibrates on the first pieces of a session and follows a quieter or noisier room within seconds; during
 * recitation the gaps between words keep the minimum near the room noise. Replaces a fixed −45 dBFS gate.
 */
class NoiseFloor(private val marginDb: Float = 10f, private val windowPieces: Int = 80) { // 6.4 s: long ayat read without a gap
    private val recent = ArrayDeque<Float>()
    var floorDb = Float.NaN; private set

    /** Feeds one piece level; true = speech (above the floor by [marginDb]). */
    fun update(levelDb: Float): Boolean {
        val db = levelDb.coerceAtLeast(-90f) // digital silence would pin the floor where any hiss counts as speech
        recent.addLast(db); if (recent.size > windowPieces) recent.removeFirst()
        val m = recent.min()
        floorDb = if (floorDb.isNaN() || m < floorDb) m else floorDb + 0.2f * (m - floorDb)
        return db > floorDb + marginDb
    }
}
