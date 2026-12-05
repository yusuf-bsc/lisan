package app.lisan

import app.lisan.asr.ModelSpec
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.io.File
import kotlin.math.abs
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

/** Kotlin frontend vs tools/stream_ref.py (fixture: `stream_ref.py fixture`, model files: tools/fetch_model.py). */
class FrontendTest {
    private val dir = File("../.cache/models/streaming")

    @Test fun melMatchesPythonReference() {
        val fx = File("src/androidUnitTest/resources/stream_fixture.json")
        if (!fx.exists() || !dir.exists()) { println("skip: fixture or model files missing"); return }
        val spec = ModelSpec(File(dir, "streaming_config.json").readText(), File(dir, "mel_basis_80x257.bin").readBytes(),
            File(dir, "quran_ctc_tokens.json").readText())
        val root = Json.parseToJsonElement(fx.readText()).jsonObject
        val pcm = root["pcm"]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
        val ref = root["mel_first_1s"]!!.jsonArray.map { r -> r.jsonArray.map { it.jsonPrimitive.float } }
        val fe = spec.frontend()
        val frames = ArrayList<FloatArray>()
        for (o in 0 until 16000 step 2560) {
            val (m, t) = fe.mel(pcm.copyOfRange(o, o + 2560)) // same 2560-sample pushes as stream_ref.py fixture()
            for (j in 0 until t) frames += FloatArray(80) { m[it * t + j] }
        }
        assertEquals(ref.size, frames.size, "frame count")
        var worst = 0f
        for (t in ref.indices) for (m in 0 until 80) worst = maxOf(worst, abs(ref[t][m] - frames[t][m]))
        assertTrue(worst < 2e-3f, "max |mel diff| = $worst")
    }
}
