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
    val juz get() = (hizb + 1) / 2
    val ayah = verseKey.substringAfter(':').toInt()
    /** File key of the reciter's word audio. */
    val audioKey get() = "${surah.pad()}_${ayah.pad()}_${position.pad()}"
    /** Waqf mark after the word (Uthmani text): ۖ صلى, ۗ قلى, ۚ ج, ۛ معانقة, ۙ لا, ۘ لازم; null if none. */
    val waqf: Char? get() = text.trimEnd().lastOrNull()?.takeIf { it in "ۖۗۘۙۚۛ" }
}

private fun Int.pad() = toString().padStart(3, '0')

class Surah(val id: Int, val nameArabic: String, val name: String, val nameId: String, val verses: Int)

class HeaderLine(val page: Int, val line: Int, val isSurahName: Boolean, val surah: Int)

/**
 * The bundled juz 30 plus downloaded juz packages ([jsons] in reading order: juz 1 first, docs/ADR/0016); [marks] =
 * files/marks.json (tools/make_marks.py).
 */
class Mushaf(jsons: List<String>, marks: String? = null) {
    constructor(json: String) : this(listOf(json))
    private val roots = jsons.map { Json.parseToJsonElement(it).jsonObject }
    val pages: List<Int> = roots.flatMap { r -> r["pages"]!!.jsonArray.map { it.jsonPrimitive.int } }.distinct().sorted()
    val surahs: List<Surah> = roots.flatMap { r -> r["surahs"]!!.jsonArray.map {
        val o = it.jsonObject
        Surah(o.int("id"), o.str("name_arabic"), o.str("name"), o.str("name_id"), o.int("verses"))
    } }.distinctBy { it.id } // a surah across two juz is listed by both packages
    val headers: List<HeaderLine> = roots.flatMap { r -> r["header_lines"]!!.jsonArray.map {
        val o = it.jsonObject
        HeaderLine(o.int("page"), o.int("line"), o.str("type") == "surah_name", o.int("surah"))
    } }.distinctBy { it.page to it.line }
    /** All slots of the installed juz in reading order. */
    val slots: List<Word> = roots.flatMap { r -> r["words"]!!.jsonArray }.map {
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
    /** Mutasyabihat pairs of the packages (tools/make_mutasyabihat.py, automatic): "2:35|7:19" both ways. */
    private val mutasyabihat: Set<String> = roots.flatMap { r -> r["mutasyabihat"]?.jsonArray.orEmpty().flatMap { p ->
        val (a, b) = p.jsonArray.map { it.jsonPrimitive.content }; listOf("$a|$b", "$b|$a") } }.toSet()
    fun isMutasyabihat(a: String, b: String) = "$a|$b" in mutasyabihat
    private val marksRoot = marks?.let { Json.parseToJsonElement(it).jsonObject }
    private fun keys(k: String) = marksRoot?.get(k)?.jsonArray?.map { it.jsonPrimitive.content }?.toSet().orEmpty()
    /** Ayat that end a ruku' (the ع of Mushaf Standar Indonesia) and the 15 sajdah ayat. */
    val rukuEnds: Set<String> = keys("ruku")
    val sajdah: Set<String> = keys("sajdah")

    fun surah(id: Int) = surahs.first { it.id == id }
    fun wordsOfPage(page: Int) = words.indices.filter { words[it].page == page }
    fun firstWordOfSurah(s: Int) = words.indexOfFirst { it.surah == s }
    fun lastWordOfSurah(s: Int) = words.indexOfLast { it.surah == s }

    private fun JsonObject.int(k: String) = this[k]!!.jsonPrimitive.int
    private fun JsonObject.str(k: String) = this[k]!!.jsonPrimitive.content
}

/** Juz 30 from the APK after the downloaded packages ([packs]: juzNN.json texts, ascending juz). */
@OptIn(org.jetbrains.compose.resources.ExperimentalResourceApi::class)
suspend fun loadMushaf(packs: List<String> = emptyList()) = Mushaf(packs + app.lisan.res.Res.readBytes("files/juz30.json").decodeToString(),
    app.lisan.res.Res.readBytes("files/marks.json").decodeToString())
