package app.lisan.platform

import android.content.Context
import app.lisan.asr.ModelSpec
import java.io.File

/** ORT needs a file path: the bundled model is copied out of the APK once (shown as "persiapan" in onboarding). */
object ModelFiles {
    const val MODEL = "fastconformer_quran_streaming_int8mm.onnx" // re-quantized, docs/ADR/0005

    fun ensure(context: Context, onProgress: (Float) -> Unit = {}): File {
        val dir = File(context.filesDir, "model").apply { mkdirs() }
        val dst = File(dir, MODEL)
        dir.listFiles { f -> f.name != MODEL && !f.name.startsWith("$MODEL.") }?.forEach { it.delete() } // older model versions
        val total = context.assets.openFd("model/$MODEL").use { it.length }
        if (dst.length() == total) { onProgress(1f); return dst }
        val tmp = File(dir, "$MODEL.part")
        context.assets.open("model/$MODEL").use { input ->
            tmp.outputStream().use { out ->
                val buf = ByteArray(1 shl 20)
                var done = 0L
                while (true) {
                    val n = input.read(buf); if (n < 0) break
                    out.write(buf, 0, n); done += n
                    onProgress(done.toFloat() / total)
                }
            }
        }
        check(tmp.length() == total) { "model copy truncated" }
        tmp.renameTo(dst)
        return dst
    }

    fun spec(context: Context) = ModelSpec(
        context.assets.open("model/streaming_config.json").use { it.readBytes().decodeToString() },
        context.assets.open("model/mel_basis_80x257.bin").use { it.readBytes() },
        context.assets.open("model/quran_ctc_tokens.json").use { it.readBytes().decodeToString() },
    )
}
