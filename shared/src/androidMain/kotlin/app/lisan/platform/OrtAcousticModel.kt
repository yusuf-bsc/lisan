package app.lisan.platform

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import app.lisan.asr.AcousticModel
import java.nio.FloatBuffer
import java.nio.LongBuffer

/** ONNX Runtime CPU (optionally XNNPACK). Cache tensors from the previous result are fed back without copying. */
class OrtAcousticModel(modelPath: String, threads: Int, xnnpack: Boolean = false, affinity: String? = null) : AcousticModel {
    private val env = OrtEnvironment.getEnvironment()
    private val session: OrtSession = env.createSession(modelPath, OrtSession.SessionOptions().apply {
        setIntraOpNumThreads(threads)
        setInterOpNumThreads(1)
        setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        if (xnnpack) addXnnpack(mapOf("intra_op_num_threads" to threads.toString()))
        // pin worker threads (threads - 1 entries) to the big cores; little cores stall the whole step
        if (affinity != null) addConfigEntry("session.intra_op_thread_affinities", affinity)
    })
    private val zeroChannel = OnnxTensor.createTensor(env, FloatBuffer.allocate(17 * 70 * 512), longArrayOf(1, 17, 70, 512))
    private val zeroTime = OnnxTensor.createTensor(env, FloatBuffer.allocate(17 * 512 * 8), longArrayOf(1, 17, 512, 8))
    private val zeroLen = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(0)), longArrayOf(1))
    private var last: OrtSession.Result? = null

    override fun step(x: FloatArray, frames: Int): FloatArray {
        val prev = last
        val signal = OnnxTensor.createTensor(env, FloatBuffer.wrap(x), longArrayOf(1, 80, frames.toLong()))
        val length = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(frames.toLong())), longArrayOf(1))
        try {
            val res = session.run(mapOf(
                "audio_signal" to signal,
                "length" to length,
                "cache_last_channel" to (prev?.get("cache_last_channel_next")?.get() as OnnxTensor? ?: zeroChannel),
                "cache_last_time" to (prev?.get("cache_last_time_next")?.get() as OnnxTensor? ?: zeroTime),
                "cache_last_channel_len" to (prev?.get("cache_last_channel_next_len")?.get() as OnnxTensor? ?: zeroLen),
            ))
            last = res
            prev?.close()
            val lp = (res.get("logprobs").get() as OnnxTensor).floatBuffer
            return FloatArray(lp.remaining()).also { lp.get(it) }
        } finally {
            signal.close(); length.close()
        }
    }

    override fun reset() { last?.close(); last = null }

    override fun close() { reset(); zeroChannel.close(); zeroTime.close(); zeroLen.close(); session.close() }
}
