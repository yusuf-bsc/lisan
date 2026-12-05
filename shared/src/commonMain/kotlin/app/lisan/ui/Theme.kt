package app.lisan.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import app.lisan.res.Res
import app.lisan.res.inter_400
import app.lisan.res.inter_500
import app.lisan.res.inter_600
import app.lisan.res.inter_700
import app.lisan.res.inter_800
import app.lisan.res.kfgqpc_hafs
import org.jetbrains.compose.resources.Font

/** design/tokens.json */
object C {
    val bg = Color(0xFF000000)
    val surface1 = Color(0xFF111113)
    val surface2 = Color(0xFF1C1C1E)
    val surface3 = Color(0xFF2C2C2E)
    val borderStrong = Color(0xFF3A3A3C)
    val frame = Color(0xFF6A6A6E)
    val text = Color(0xFFECE7DC)
    val text2 = Color(0xFFA1A1A6)
    val muted = Color(0xFF8A8A8E)
    val accent = Color(0xFF1FB57A)
    val accentText = Color(0xFF3DD68C)
    val onAccent = Color(0xFF04120C)
    val accentSoft = Color(0x1F1FB57A)
    val accentSoftBorder = Color(0x661FB57A)
    val danger = Color(0xFFFF5A5F)
    val dangerSoft = Color(0xFFFF8A8E)
    val dangerSurface = Color(0xFF2A1215)
    val dangerBorder = Color(0x66FF5A5F)
    val dangerWordBg = Color(0x1FFF5A5F)
    val warning = Color(0xFFF5C451)
    val warningSurface = Color(0xFF3B2F0C)
    val warningText = Color(0xFFFBE7B0)
    val warningOn = Color(0xFF1A1405)
    val warningBorder = Color(0x59F5C451)
    val teal = Color(0xFF3DD6B5)
    val toastSurface = Color(0xFF0E2A22)
    val toastBorder = Color(0x663DD6B5)
    val scoreDone = Color(0xFF6FF0CF)
    val cardActive = Color(0xFFF4F1EA)
    val cardActiveTitle = Color(0xFF111113)
    val cardActiveMeta = Color(0xFF55555A)
    val hiddenBar = Color(0xFF1C1C1E)
    val skippedBorder = Color(0xFF5A5A5E)
    val marker = Color(0xFFC7C7CC)
    val headerFrameInner = Color(0xFF3A3A3C)
    val headerFill = Color(0x08ECE7DC)
}

@Composable
fun inter(): FontFamily = FontFamily(
    Font(Res.font.inter_400, FontWeight(400)), Font(Res.font.inter_500, FontWeight(500)), Font(Res.font.inter_600, FontWeight(600)),
    Font(Res.font.inter_700, FontWeight(700)), Font(Res.font.inter_800, FontWeight(800)),
)

@Composable
fun hafs(): FontFamily = FontFamily(Font(Res.font.kfgqpc_hafs))

@Composable
fun ui(size: TextUnit, weight: Int = 400, color: Color = C.text, lineHeight: TextUnit = TextUnit.Unspecified) =
    TextStyle(fontFamily = inter(), fontWeight = FontWeight(weight), fontSize = size, color = color, lineHeight = lineHeight)

@Composable
fun arabic(size: TextUnit = 19.sp, color: Color = C.text, lineHeight: TextUnit = 30.sp) =
    TextStyle(fontFamily = hafs(), fontSize = size, color = color, lineHeight = lineHeight)

/** Arabic-Indic digits for page and ayah numbers. */
fun arabicDigits(n: Int) = n.toString().map { '٠' + (it - '0') }.joinToString("")
