package app.lisan.platform

/** Mic at 16 kHz mono float. [onChunk] runs on the audio thread with the capture time (monotonic ns) of the chunk's last sample. */
interface AudioInput {
    fun start(chunkSamples: Int, onChunk: (pcm: FloatArray, capturedNs: Long) -> Unit): Boolean
    fun stop()
}

/** Reciter word audio, pre-decoded in memory, played on a low-latency path. Word key = "078_001_001". */
interface CorrectionPlayer {
    fun preload(keys: Collection<String>)
    /** Plays [keys] back-to-back. Returns false if nothing could be played. [onEnd] gets the monotonic ns playback ended. */
    fun play(keys: List<String>, volume: Float, onEnd: (endNs: Long) -> Unit): Boolean
    /** The user's own recitation (16 kHz) for "Bacaanmu" in the summary. */
    fun playRecording(pcm16k: ShortArray, from: Int, to: Int)
    fun stop(fadeMs: Int = 30)
    val playing: Boolean
    /** Output route adds a lot of latency (Bluetooth). */
    fun isHighLatencyRoute(): Boolean
}

expect fun nowNs(): Long
