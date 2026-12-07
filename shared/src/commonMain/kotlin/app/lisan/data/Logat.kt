package app.lisan.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.float
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * files/logat.json (status: perlu ditinjau ustadz): letter pairs close in makhraj that Lancar treats as one and Ketat
 * notes as Ragu, and the score thresholds of each mode (docs/ADR/0014).
 */
class Logat(json: String) {
    class Thresholds(val ok: Float, val salah: Float, val ragu: Float)

    val pairs: Map<Char, Char>
    val lancar: Thresholds
    val ketat: Thresholds

    init {
        val o = Json.parseToJsonElement(json).jsonObject
        pairs = o["pairs"]!!.jsonArray.associate { p -> p.jsonArray.let { it[0].jsonPrimitive.content.single() to it[1].jsonPrimitive.content.single() } }
        fun th(k: String) = o[k]!!.jsonObject.let { Thresholds(it["ok"]!!.jsonPrimitive.float, it["salah"]!!.jsonPrimitive.float, it["ragu"]!!.jsonPrimitive.float) }
        lancar = th("lancar"); ketat = th("ketat")
    }
}

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
suspend fun loadLogat() = Logat(app.lisan.res.Res.readBytes("files/logat.json").decodeToString())
