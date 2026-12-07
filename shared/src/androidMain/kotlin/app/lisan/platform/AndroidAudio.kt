package app.lisan.platform

import android.annotation.SuppressLint
import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTimestamp
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaRecorder
import android.media.audiofx.AcousticEchoCanceler
import android.os.Process
import java.util.concurrent.ConcurrentHashMap

// CLOCK_MONOTONIC, the same clock as AudioTimestamp (record and track)
actual fun nowNs(): Long = System.nanoTime()

/** AudioRecord, VOICE_RECOGNITION source, echo canceller when available. See docs/ADR/0005-audio-android.md. */
class AndroidAudioInput : AudioInput {
    @Volatile private var running = false
    private var thread: Thread? = null
    var aecEnabled = false; private set

    @SuppressLint("MissingPermission") // caller checks RECORD_AUDIO
    override fun start(chunkSamples: Int, onChunk: (FloatArray, Long) -> Unit): Boolean {
        val min = AudioRecord.getMinBufferSize(SR, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_FLOAT)
        val rec = runCatching {
            AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, SR, AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_FLOAT, maxOf(min, chunkSamples * 4 * 2))
        }.getOrNull() ?: return false
        if (rec.state != AudioRecord.STATE_INITIALIZED) { rec.release(); return false }
        val aec = if (AcousticEchoCanceler.isAvailable()) AcousticEchoCanceler.create(rec.audioSessionId) else null
        aecEnabled = aec?.setEnabled(true) == android.media.audiofx.AudioEffect.SUCCESS
        running = true
        thread = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val ts = AudioTimestamp()
            var total = 0L
            rec.startRecording()
            while (running) {
                val buf = FloatArray(chunkSamples)
                var got = 0
                while (got < chunkSamples && running) {
                    val r = rec.read(buf, got, chunkSamples - got, AudioRecord.READ_BLOCKING)
                    if (r <= 0) break
                    got += r
                }
                if (got < chunkSamples) break
                total += got
                // capture time of the last sample = timestamp anchor + frame offset
                val captured = if (rec.getTimestamp(ts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS)
                    ts.nanoTime + (total - ts.framePosition) * 1_000_000_000L / SR
                else nowNs()
                onChunk(buf, captured)
            }
            rec.stop(); aec?.release(); rec.release()
        }, "lisan-mic").apply { start() }
        return true
    }

    override fun stop() { running = false; thread?.join(500); thread = null }

    companion object { const val SR = 16000 }
}

/** Pre-decoded Ogg Opus word clips played through a low-latency AudioTrack that stays primed. */
class AndroidCorrectionPlayer(private val context: Context, private val assetDir: String = "quran/wbw") : CorrectionPlayer {
    private val clips = ConcurrentHashMap<String, ShortArray>()
    private val am = context.getSystemService(AudioManager::class.java)
    private val track: AudioTrack = AudioTrack.Builder()
        .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH).build())
        .setAudioFormat(AudioFormat.Builder().setSampleRate(OUT_SR).setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO).build())
        .setTransferMode(AudioTrack.MODE_STREAM)
        .setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        .setBufferSizeInBytes(AudioTrack.getMinBufferSize(OUT_SR, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT))
        .build()
    @Volatile private var job: Thread? = null
    @Volatile private var cancel = false
    @Volatile var lastStartLatencyNs = 0L; private set

    override val playing get() = job?.isAlive == true

    // ~100 ms per clip on Note 9: decode in reading order on a background thread; a miss decodes in clip()
    private val loader = java.util.concurrent.Executors.newSingleThreadExecutor { r ->
        Thread({ Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND); r.run() }, "lisan-preload")
    }

    override fun preload(keys: Collection<String>) {
        val list = keys.toList()
        loader.execute { for (k in list) if (!clips.containsKey(k)) decode(k)?.let { clips[k] = it } }
    }

    fun clip(key: String): ShortArray? = clips[key] ?: decode(key)?.also { clips[key] = it }

    override fun playRecording(pcm16k: ShortArray, from: Int, to: Int) {
        val a = from.coerceIn(0, pcm16k.size); val b = to.coerceIn(a, pcm16k.size)
        val up = ShortArray((b - a) * 3) { pcm16k[a + it / 3] } // 16 -> 48 kHz sample repeat is enough for a preview
        playPcm(listOf(up), 1f) {}
    }

    override fun play(keys: List<String>, volume: Float, onEnd: (Long) -> Unit): Boolean {
        val pcm = keys.mapNotNull { clip(it) }
        if (pcm.isEmpty()) return false
        playPcm(pcm, volume, onEnd)
        return true
    }

    private fun playPcm(pcm: List<ShortArray>, volume: Float, onEnd: (Long) -> Unit) {
        stop(0)
        cancel = false
        job = Thread({
            Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
            val t0 = nowNs()
            track.setVolume(volume)
            track.play()
            var written = 0
            val ts = AudioTimestamp()
            var started = false
            for (c in pcm) {
                var off = 0
                while (off < c.size && !cancel) {
                    val n = track.write(c, off, minOf(BLOCK, c.size - off))
                    if (n <= 0) break
                    off += n; written += n
                    if (!started && track.getTimestamp(ts) && ts.framePosition > 0) {
                        started = true
                        lastStartLatencyNs = ts.nanoTime - ts.framePosition * 1_000_000_000L / OUT_SR - t0
                    }
                }
            }
            if (!cancel) { // let the queued tail drain before reporting the end
                while (track.playbackHeadPosition < written && !cancel) Thread.sleep(2)
            }
            track.pause(); track.flush()
            onEnd(nowNs())
        }, "lisan-correction").apply { start() }
    }

    override fun stop(fadeMs: Int) {
        val j = job ?: return
        if (fadeMs > 0) {
            val steps = 6
            for (i in steps - 1 downTo 0) { track.setVolume(i / steps.toFloat()); Thread.sleep(fadeMs / steps.toLong()) }
        }
        cancel = true
        j.join(200)
        job = null
    }

    override fun isHighLatencyRoute(): Boolean = am.getDevices(AudioManager.GET_DEVICES_OUTPUTS).any {
        it.type == AudioDeviceInfo.TYPE_BLUETOOTH_A2DP || it.type == AudioDeviceInfo.TYPE_BLUETOOTH_SCO ||
            (android.os.Build.VERSION.SDK_INT >= 31 && it.type == AudioDeviceInfo.TYPE_BLE_HEADSET)
    } && !am.isSpeakerphoneOn

    private fun decode(key: String): ShortArray? = runCatching {
        val ex = MediaExtractor()
        val pack = JuzPacks.wordAudio(context, key) // a downloaded juz package, else juz 30 in the APK
        if (pack != null) ex.setDataSource(pack.path)
        else context.assets.openFd("$assetDir/$key.ogg").use { afd -> ex.setDataSource(afd.fileDescriptor, afd.startOffset, afd.length) }
        val fmt = ex.getTrackFormat(0)
        ex.selectTrack(0)
        val codec = MediaCodec.createDecoderByType(fmt.getString(android.media.MediaFormat.KEY_MIME)!!)
        codec.configure(fmt, null, null, 0); codec.start()
        val out = java.io.ByteArrayOutputStream()
        val info = MediaCodec.BufferInfo()
        var inDone = false
        while (true) {
            if (!inDone) {
                val i = codec.dequeueInputBuffer(5000)
                if (i >= 0) {
                    val n = ex.readSampleData(codec.getInputBuffer(i)!!, 0)
                    if (n < 0) { codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM); inDone = true }
                    else { codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0); ex.advance() }
                }
            }
            val o = codec.dequeueOutputBuffer(info, 5000)
            if (o >= 0) {
                val b = codec.getOutputBuffer(o)!!
                val bytes = ByteArray(info.size); b.get(bytes); out.write(bytes)
                codec.releaseOutputBuffer(o, false)
                if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
            }
        }
        codec.stop(); codec.release(); ex.release()
        val raw = out.toByteArray()
        ShortArray(raw.size / 2) { ((raw[2 * it].toInt() and 0xff) or (raw[2 * it + 1].toInt() shl 8)).toShort() }
    }.getOrNull()

    companion object {
        const val OUT_SR = 48000
        private const val BLOCK = 240 // 5 ms writes so stop() reacts fast
    }
}
