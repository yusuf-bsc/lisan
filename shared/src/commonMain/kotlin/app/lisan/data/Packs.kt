package app.lisan.data

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long

/**
 * Downloadable juz packages (files/packs.json, made from tools/make_juz_pack.py's manifest, docs/ADR/0016). Bundled
 * in the APK so the sizes show without any network; the download itself starts only when the user taps it, from
 * [base] (a GitHub Release), and is checked against [Pack.size] and [Pack.sha256].
 */
class PackList(json: String) {
    class Pack(val juz: Int, val file: String, val size: Long, val sha256: String, val firstPage: Int, val lastPage: Int)

    val base: String // empty: no release published yet
    val packs: List<Pack>

    init {
        val o = Json.parseToJsonElement(json).jsonObject
        base = o["base"]?.jsonPrimitive?.content.orEmpty()
        packs = o["packs"]!!.jsonArray.map { p -> p.jsonObject.let {
            val pg = it["pages"]!!.jsonArray
            Pack(it["juz"]!!.jsonPrimitive.int, it["file"]!!.jsonPrimitive.content, it["size"]!!.jsonPrimitive.long,
                it["sha256"]!!.jsonPrimitive.content, pg[0].jsonPrimitive.int, pg[1].jsonPrimitive.int) } }
    }
}

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
suspend fun loadPackList() = PackList(app.lisan.res.Res.readBytes("files/packs.json").decodeToString())
