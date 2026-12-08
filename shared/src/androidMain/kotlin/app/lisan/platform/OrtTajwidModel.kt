package app.lisan.platform

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.os.Build
import android.os.PowerManager
import android.os.Process
import app.lisan.tajwid.TajwidModel
import java.io.File
import java.nio.FloatBuffer
import java.nio.LongBuffer

/**
 * Hisnlabs/tajweed-v2 (Apache-2.0), int8, for the per-ayah tajwid notes, run during the reading: one thread (no ORT
 * pool threads) at background priority, so it never takes a big core from the listener (murojaah comes first).
 */
class OrtTajwidModel(path: String) : TajwidModel {
    private val env = OrtEnvironment.getEnvironment()
    private val session = background {
        env.createSession(path, OrtSession.SessionOptions().apply {
            setIntraOpNumThreads(1); setInterOpNumThreads(1)
            setOptimizationLevel(OrtSession.SessionOptions.OptLevel.ALL_OPT)
        })
    }
    private val riwaya = OnnxTensor.createTensor(env, LongBuffer.wrap(longArrayOf(0)), longArrayOf(1)) // 0 = Hafs

    override fun run(mel: FloatArray, t: Int): Pair<FloatArray, Int> = background {
        OnnxTensor.createTensor(env, FloatBuffer.wrap(mel), longArrayOf(1, 80, t.toLong())).use { x ->
            session.run(mapOf("mel" to x, "riwaya" to riwaya)).use { r ->
                val out = r[0] as OnnxTensor // [1, frames, vocab]
                val b = out.floatBuffer
                FloatArray(b.remaining()).also { b.get(it) } to out.info.shape[1].toInt()
            }
        }
    }

    companion object {
        /** [block] at THREAD_PRIORITY_BACKGROUND (Android puts the thread in the background cpuset), then back. */
        private fun <T> background(block: () -> T): T {
            val tid = Process.myTid(); val prev = Process.getThreadPriority(tid)
            Process.setThreadPriority(Process.THREAD_PRIORITY_BACKGROUND)
            try { return block() } finally { Process.setThreadPriority(prev) }
        }

        private const val ASSET = "tajwid/tajweed-v2-int8.onnx"

        /** The model copied out of the APK once (ORT needs a file path). */
        fun file(context: Context): File {
            val dst = File(context.filesDir, ASSET).apply { parentFile?.mkdirs() }
            val total = context.assets.openFd(ASSET).use { it.length }
            if (dst.length() != total) {
                val tmp = File(dst.path + ".part")
                context.assets.open(ASSET).use { i -> tmp.outputStream().use { i.copyTo(it, 1 shl 20) } }
                check(tmp.length() == total) { "tajwid model copy truncated" }
                tmp.renameTo(dst)
            }
            return dst
        }

        /** Thermal status moderate or worse: background work waits for another time. */
        fun isHot(context: Context) = Build.VERSION.SDK_INT >= 29 &&
            context.getSystemService(PowerManager::class.java).currentThermalStatus >= PowerManager.THERMAL_STATUS_MODERATE
    }
}
