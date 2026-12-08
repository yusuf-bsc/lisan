package app.lisan.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.lisan.data.Mushaf
import app.lisan.data.Word
import app.lisan.res.Res
import app.lisan.res.allFontResources
import app.lisan.res.ikon_speaker
import org.jetbrains.compose.resources.ExperimentalResourceApi
import app.lisan.session.ErrorKind
import app.lisan.session.SessionUi
import app.lisan.session.WordState
import app.lisan.session.clusters
import app.lisan.session.harakatDiff
import org.jetbrains.compose.resources.Font
import kotlin.math.PI
import kotlin.math.roundToInt
import kotlin.math.sin

const val BASMALAH = "بِسۡمِ ٱللَّهِ ٱلرَّحۡمَٰنِ ٱلرَّحِيمِ"

/** Madinah waqf marks (combining characters in the Uthmani text) as the small text a mushaf prints above the word. */
private val WAQF = mapOf('ۖ' to "صلى", 'ۗ' to "قلى", 'ۚ' to "ج", 'ۛ' to "∴", 'ۙ' to "لا", 'ۘ' to "م")

/** Display state of the whole page; [ui] null = plain reading (all words shown). */
class PageView(
    val ui: SessionUi?,
    val showMarker: Boolean,
    val hideAyahNumbers: Boolean,
    val textScale: Float = 1f,
    val showAll: Boolean = false, // Mode Baca: words not read yet are visible too
)

/**
 * One Madinah page: 15 lines, RTL, justified, one composable per word (QCF V2 glyph of the page font).
 * Word data is in reading order and never reversed: LayoutDirection.Rtl puts the first word on the right.
 */
@OptIn(ExperimentalResourceApi::class)
@Composable
fun MushafPage(mushaf: Mushaf, page: Int, view: PageView, modifier: Modifier = Modifier) {
    val qcf = Res.allFontResources["p$page"]?.let { FontFamily(Font(it)) } ?: LocalPageFont.current(page) ?: return
    val slots = remember(page) { mushaf.slots.filter { it.page == page }.groupBy { it.line } }
    val headers = remember(page) { mushaf.headers.filter { it.page == page }.associateBy { it.line } }
    val bounds = remember(page) { mutableStateMapOf<Int, Rect>() }
    val origin = remember { mutableStateOf(Offset.Zero) }
    val density = LocalDensity.current

    BoxWithConstraints(modifier.fillMaxWidth().onGloballyPositioned { origin.value = it.positionInRoot() }) {
        val pitch = minOf(37.dp * view.textScale, maxHeight / 15)
        // QCF V2 lines are designed for ~ width/17 at full justification
        val glyphSize = with(density) { (maxWidth.toPx() / 17.2f * view.textScale).toSp() }
        val ui = view.ui
        CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
            Column(Modifier.fillMaxWidth()) {
                for (line in 1..15) {
                    val h = headers[line]
                    Box(Modifier.fillMaxWidth().height(pitch), contentAlignment = Alignment.Center) {
                        when {
                            h != null && h.isSurahName -> SurahHeader(mushaf.surah(h.surah).nameArabic, pitch)
                            h != null -> BasicText(BASMALAH, style = arabic(18.sp, C.text, 28.sp).copy(textAlign = TextAlign.Center))
                            else -> Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically) {
                                val ws = slots[line].orEmpty()
                                for (w in ws) {
                                    val idx = mushaf.indexOf[w.id]
                                    val mark = if (w.isWord) "" else (if (w.verseKey in mushaf.sajdah) "۩" else "") + (if (w.verseKey in mushaf.rukuEnds) "ع" else "")
                                    WordBox(w, idx, ui, view, qcf, glyphSize, pitch, mark,
                                        Modifier.onGloballyPositioned { c -> if (idx != null) bounds[idx] = c.boundsInRoot().translate(-origin.value) })
                                }
                                if (ws.size == 1) Spacer(Modifier.width(1.dp)) // keep a lone word on the right
                            }
                        }
                    }
                }
            }
        }
        // chip above the newest error (or Ketat makhraj note) on this page (UI is LTR)
        val chipWord = ui?.let { u -> (u.errorKind.keys.filter { u.states[it] == WordState.ERROR } + u.notes.keys.filter { u.states[it] == WordState.SUSPECT })
            .filter { mushaf.words[it].page == page }.maxOrNull() }
        val b = chipWord?.let { bounds[it] }
        if (ui != null && chipWord != null && b != null) {
            val note = ui.notes[chipWord]?.takeIf { ui.states[chipWord] == WordState.SUSPECT }
            ErrorChip(mushaf.words[chipWord], ui.errorKind[chipWord] ?: ErrorKind.LETTER, ui.heard[chipWord].orEmpty(), b, with(density) { maxWidth.toPx() }, note)
        }
    }
}

@Composable
private fun WordBox(w: Word, idx: Int?, ui: SessionUi?, view: PageView, qcf: FontFamily, fontSize: androidx.compose.ui.unit.TextUnit,
                    pitch: androidx.compose.ui.unit.Dp, mark: String, modifier: Modifier) {
    if (!w.isWord) { // verse end marker; [mark] (۩ sajdah, ع end of a ruku') sits above it and takes no line width
        Box(modifier.height(pitch), contentAlignment = Alignment.Center) {
            if (view.hideAyahNumbers) BasicText("۝", Modifier.padding(horizontal = 1.dp), style = arabic(fontSize * 1.05f, C.text, fontSize * 1.4f))
            else BasicText(w.code, style = TextStyle(fontFamily = qcf, fontSize = fontSize, color = C.text))
            if (mark.isNotEmpty()) BasicText(mark, Modifier.align(Alignment.TopCenter).offset(y = pitch * -0.14f).wrapContentWidth(unbounded = true),
                style = arabic(fontSize * 0.5f, C.accentText, fontSize * 0.6f), softWrap = false)
        }
        return
    }
    val state = if (ui == null || idx == null) WordState.REVEALED else ui.states[idx]
    val hint = idx?.let { ui?.hintLevel?.get(it) } ?: 0
    val glyphVisible = view.showAll || when (state) {
        WordState.HIDDEN, WordState.SKIPPED -> false
        WordState.HINTED -> hint >= 2
        else -> true
    }
    val color = when (state) {
        WordState.ERROR -> C.danger
        WordState.CORRECTING -> Color.White
        WordState.HIDDEN -> if (view.showAll) C.text2 else C.text // Mode Baca: not read yet, a step dimmer
        else -> C.text
    }
    val marker = view.showMarker && ui != null && idx == ui.marker
    val shape = RoundedCornerShape(6.dp)
    var m = modifier.height(pitch).semantics { contentDescription = "${w.text}, ${stateLabel(state)}" }
    m = when (state) {
        WordState.ERROR -> m.background(C.dangerWordBg, shape)
        WordState.CORRECTING -> m.shadow(6.dp, shape, ambientColor = C.accent, spotColor = C.accent)
            .background(C.accent.copy(alpha = 0.18f), shape).border(1.dp, C.accent.copy(alpha = 0.6f), shape)
        WordState.HINTED -> m.shadow(6.dp, shape, ambientColor = C.accent, spotColor = C.accent)
        else -> m
    }
    m = m.drawBehind {
        val r = CornerRadius(6.dp.toPx())
        when (state) {
            WordState.HIDDEN -> if (!view.showAll) drawRoundRect(C.hiddenBar, Offset(2.dp.toPx(), 8.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 16.dp.toPx()), r)
            WordState.HINTED -> if (hint < 2) {
                drawRoundRect(C.hiddenBar, Offset(2.dp.toPx(), 8.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 16.dp.toPx()), r)
                drawRoundRect(C.accent.copy(alpha = 0.5f), Offset(2.dp.toPx(), 8.dp.toPx()), Size(size.width - 4.dp.toPx(), size.height - 16.dp.toPx()), r, style = Stroke(1.dp.toPx()))
            }
            WordState.SKIPPED -> drawRoundRect(C.skippedBorder, Offset(1.dp.toPx(), 2.dp.toPx()), Size(size.width - 2.dp.toPx(), size.height - 4.dp.toPx()), r,
                style = Stroke(1.5.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(3.dp.toPx(), 3.dp.toPx()))))
            else -> {}
        }
    }.drawWithContent {
        drawContent()
        val y = size.height - 6.dp.toPx()
        when (state) {
            WordState.SUSPECT -> { // wavy underline
                val p = Path(); val amp = 1.5.dp.toPx(); val wl = 6.dp.toPx()
                p.moveTo(0f, y)
                var x = 0f
                while (x <= size.width) { p.lineTo(x, y + amp * sin(2 * PI * x / wl).toFloat()); x += 1f }
                drawPath(p, C.warning, style = Stroke(1.5.dp.toPx()))
            }
            WordState.SELF_CORRECTED -> drawLine(C.teal, Offset(0f, y + 2.dp.toPx()), Offset(size.width, y + 2.dp.toPx()), 2.5.dp.toPx())
            WordState.CORRECTED_AFTER_LISTEN -> drawLine(C.teal, Offset(0f, y), Offset(size.width, y), 2.dp.toPx(), StrokeCap.Round,
                PathEffect.dashPathEffect(floatArrayOf(0.1f, 4.dp.toPx())))
            WordState.CORRECTING -> { // 6-bar waveform under the word
                val hs = floatArrayOf(2f, 3f, 4f, 3f, 4f, 2f); val bw = 2.dp.toPx(); val gap = 2.dp.toPx()
                val total = hs.size * bw + (hs.size - 1) * gap
                var x = (size.width - total) / 2
                for (hh in hs) { drawRect(C.accentText, Offset(x, size.height + 1.dp.toPx()), Size(bw, hh.dp.toPx())); x += bw + gap }
            }
            else -> {}
        }
        if (marker) drawLine(C.marker, Offset(3.dp.toPx(), size.height - 2.5.dp.toPx()), Offset(size.width - 3.dp.toPx(), size.height - 2.5.dp.toPx()),
            1.5.dp.toPx(), StrokeCap.Round)
    }
    Box(m.padding(start = 1.dp, end = 1.dp), contentAlignment = Alignment.Center) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            if (state == WordState.CORRECTING) { // speaker on the right side = start in RTL
                androidx.compose.material3.Icon(org.jetbrains.compose.resources.painterResource(Res.drawable.ikon_speaker), null,
                    Modifier.size(14.dp).padding(end = 0.dp), tint = C.accentText)
                Spacer(Modifier.width(3.dp))
            }
            BasicText(w.code, style = TextStyle(fontFamily = qcf, fontSize = fontSize, color = if (glyphVisible) color else Color.Transparent))
        }
        // a hidden word still shows its waqf mark (the glyph carries it only when visible): where to stop is not the text
        if (!glyphVisible) w.waqf?.let { k -> BasicText(WAQF[k].orEmpty(), Modifier.align(Alignment.TopEnd), style = arabic(fontSize * 0.42f, C.muted, fontSize * 0.5f), softWrap = false) }
        if (state == WordState.HINTED && hint == 1) { // first letter of the word, right edge (start of the word in RTL)
            BasicText(clusters(w.text).firstOrNull().orEmpty(), Modifier.align(Alignment.CenterStart).padding(start = 4.dp),
                style = arabic(19.sp, C.text, 30.sp))
        }
    }
}

private fun stateLabel(s: WordState) = when (s) {
    WordState.HIDDEN -> "tersembunyi"; WordState.REVEALED -> "terbuka"; WordState.SUSPECT -> "ragu"
    WordState.ERROR -> "salah"; WordState.SKIPPED -> "terlewat"; WordState.SELF_CORRECTED -> "dikoreksi sendiri"
    WordState.HINTED -> "petunjuk"; WordState.CORRECTING -> "sedang dikoreksi"; WordState.CORRECTED_AFTER_LISTEN -> "dikoreksi setelah disimak"
}

@Composable
fun SurahHeader(name: String, pitch: androidx.compose.ui.unit.Dp) {
    val outer = RoundedCornerShape(6.dp); val inner = RoundedCornerShape(4.dp)
    Box(Modifier.fillMaxWidth().height(minOf(38.dp, pitch)).border(1.dp, C.frame, outer).padding(4.dp)
        .background(C.headerFill, inner).border(1.dp, C.headerFrameInner, inner), contentAlignment = Alignment.Center) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { BasicText("۞", style = arabic(14.sp, C.muted, 22.sp)) }
            Box(Modifier.width(1.dp).height(30.dp).background(C.headerFrameInner))
            Box(Modifier.weight(1f), contentAlignment = Alignment.Center) { BasicText("سُورَةُ $name", style = arabic(18.sp, C.text, 28.sp)) }
            Box(Modifier.width(1.dp).height(30.dp).background(C.headerFrameInner))
            Box(Modifier.width(36.dp), contentAlignment = Alignment.Center) { BasicText("۞", style = arabic(14.sp, C.muted, 22.sp)) }
        }
    }
}

@Composable
private fun ErrorChip(w: Word, kind: ErrorKind, heard: String, b: Rect, pageWidth: Float, note: String? = null) {
    val density = LocalDensity.current
    val diff = if (kind == ErrorKind.HARAKAT) harakatDiff(heard, w.norm) else null
    val chipH = 36.dp
    val estW = with(density) { (if (diff != null) 210.dp else 220.dp).toPx() }
    // word bounds are measured in the RTL row; x from the left edge either way
    val x = (b.center.x - estW / 2).coerceIn(0f, maxOf(0f, pageWidth - estW))
    val y = b.top - with(density) { (chipH + 8.dp).toPx() }
    Column(Modifier.offset { IntOffset(x.roundToInt(), y.roundToInt()) }.widthIn(max = with(density) { pageWidth.toDp() })) {
        Row(Modifier.height(chipH).background(C.dangerSurface, RoundedCornerShape(10.dp)).border(1.dp, C.dangerBorder, RoundedCornerShape(10.dp))
            .padding(horizontal = 10.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            if (note != null) {
                BasicText("Perhatikan makhraj ${note.toList().joinToString(", ")}", style = ui(13.sp, 600, C.text))
            } else if (diff != null) {
                Rtl { BasicText(diff.heard, style = arabic(19.sp, C.dangerSoft, 26.sp)) }
                BasicText("  → seharusnya  ", style = ui(13.sp, 400, C.text2))
                Rtl { BasicText(diff.expected, style = arabic(19.sp, C.text, 26.sp)) }
                BasicText("  (${diff.name})", style = ui(13.sp, 600, C.text))
            } else {
                BasicText(if (kind == ErrorKind.HARAKAT) "Harakat: " else "Tertukar dengan: ", style = ui(13.sp, 600, C.dangerSoft))
                Rtl { BasicText(heard.ifBlank { "…" }, style = arabic(17.sp, C.text, 26.sp)) }
            }
        }
        Canvas(Modifier.offset { IntOffset((b.center.x - x).roundToInt() - with(density) { 6.dp.roundToPx() }, 0) }.size(12.dp, 6.dp)) {
            val p = Path(); p.moveTo(0f, 0f); p.lineTo(size.width, 0f); p.lineTo(size.width / 2, size.height); p.close()
            drawPath(p, C.dangerSurface)
        }
    }
}

@Composable
fun Rtl(content: @Composable () -> Unit) = CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl, content = content)
