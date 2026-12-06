package app.lisan.data

import app.lisan.align.Skeleton

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/** One mushaf glyph slot. Recitable words have [tokens]; verse-end markers ("end") do not. Order = reading order, never reversed. */
class Word(
    val id: String,
    val verseKey: String,
    val position: Int,
    val page: Int,
    val line: Int,
    val isWord: Boolean,
    val code: String,         // QCF V2 glyph(s) for the page font
    val text: String,         // text_uthmani (hints, accessibility)
    val tokens: IntArray,
    val norm: String,
    val hizb: Int,
    val tokens2: IntArray? = null, // the model's own spelling of the word, when it differs (tools/observe_tokens.py)
    val imlaei: String = "",       // imla'i spelling (QF text_imlaei): what the recognizer is compared with (ADR 0010)
) {
    /** Letters the reciter must say: skeleton of the imla'i spelling (falls back to the model's text, then Uthmani). */
    val letters: String get() = Skeleton.of(imlaei.ifEmpty { norm.ifEmpty { text } }).ifEmpty { "ا" }
    val surah = verseKey.substringBefore(':').toInt()
    val ayah = verseKey.substringAfter(':').toInt()
    /** File key of the reciter's word audio. */
    val audioKey get() = "${surah.pad()}_${ayah.pad()}_${position.pad()}"
}

private fun Int.pad() = toString().padStart(3, '0')

class Surah(val id: Int, val nameArabic: String, val name: String, val nameId: String, val verses: Int)

class HeaderLine(val page: Int, val line: Int, val isSurahName: Boolean, val surah: Int)

class Mushaf(json: String) {
    private val root = Json.parseToJsonElement(json).jsonObject
    val pages: List<Int> = root["pages"]!!.jsonArray.map { it.jsonPrimitive.int }
    val surahs: List<Surah> = root["surahs"]!!.jsonArray.map {
        val o = it.jsonObject
        Surah(o.int("id"), o.str("name_arabic"), o.str("name"), o.str("name_id"), o.int("verses"))
    }
    val headers: List<HeaderLine> = root["header_lines"]!!.jsonArray.map {
        val o = it.jsonObject
        HeaderLine(o.int("page"), o.int("line"), o.str("type") == "surah_name", o.int("surah"))
    }
    /** All slots of the bundled range in reading order. */
    val slots: List<Word> = root["words"]!!.jsonArray.map {
        val o = it.jsonObject
        Word(
            id = o.int("id").toString(), verseKey = o.str("verse_key"), position = o.int("position"),
            page = o.int("page_number"), line = o.int("line_number"), isWord = o.str("char_type_name") == "word",
            code = o.str("code_v2"), text = o.str("text_uthmani"),
            tokens = o["tokens"]?.jsonArray?.map { t -> t.jsonPrimitive.int }?.toIntArray() ?: IntArray(0),
            norm = o["norm"]?.jsonPrimitive?.content ?: "",
            hizb = o["hizb"]?.jsonPrimitive?.int ?: 0,
            tokens2 = o["tokens2"]?.jsonArray?.map { t -> t.jsonPrimitive.int }?.toIntArray(),
            imlaei = o["imlaei"]?.jsonPrimitive?.content ?: "",
        )
    }
    /** Recitable words only, reading order. Index into this list = word index used by the aligner. */
    val words: List<Word> = slots.filter { it.isWord }
    val indexOf: Map<String, Int> = words.withIndex().associate { (i, w) -> w.id to i }

    fun surah(id: Int) = surahs.first { it.id == id }
    fun wordsOfPage(page: Int) = words.indices.filter { words[it].page == page }
    fun firstWordOfSurah(s: Int) = words.indexOfFirst { it.surah == s }
    fun lastWordOfSurah(s: Int) = words.indexOfLast { it.surah == s }

    private fun JsonObject.int(k: String) = this[k]!!.jsonPrimitive.int
    private fun JsonObject.str(k: String) = this[k]!!.jsonPrimitive.content
}

@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
suspend fun loadJuz30() = Mushaf(app.lisan.res.Res.readBytes("files/juz30.json").decodeToString())
