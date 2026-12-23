package app.shortstop.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineBreak
import androidx.compose.ui.unit.sp
import app.shortstop.R

/**
 * Hallmark · route: custom (bespoke) · structure: 화면 전체가 상태 색, 가로지르는 선 하나와 공 하나
 * idea: "빠르게 오는 공을 선에서 멈춘다" · display: Black Han Sans · body: IBM Plex Sans KR
 */
private val Field = Color(0xFF153D2E)
private val FieldNight = Color(0xFF0F2C21)
private val Clay = Color(0xFFD8683C)
private val ClayNight = Color(0xFF8A391E)
private val Chalk = Color(0xFFEEF1E6)
private val Night = Color(0xFF0E1613)
private val Ink = Color(0xFF14201A)

/** 바탕과 그 위에 놓이는 것들의 색. 화면마다 하나만 쓴다. */
data class Ground(
    val base: Color,
    val ink: Color,
    val line: Color,
    val ball: Color,
    val quiet: Color = ink.copy(alpha = 0.78f),
) {
    val rule get() = ink.copy(alpha = 0.22f)
    val isDark get() = ink == Chalk
}

enum class Mood { GUARDING, OPEN, BLANK }

@Composable
fun groundFor(mood: Mood): Ground {
    val dark = isSystemInDarkTheme()
    return when (mood) {
        Mood.GUARDING -> Ground(if (dark) FieldNight else Field, Chalk, Chalk, Clay)
        // 흙색 위의 먹은 4.8:1이라 더 흐리게 하면 4.5:1 아래로 내려간다.
        Mood.OPEN -> if (dark) Ground(ClayNight, Chalk, Chalk, Chalk) else Ground(Clay, Ink, Chalk, Ink, quiet = Ink)
        Mood.BLANK -> if (dark) Ground(Night, Chalk, Chalk, Clay) else Ground(Chalk, Ink, Ink, Clay)
    }
}

val LocalGround = compositionLocalOf<Ground> { error("Ground가 없다") }

@Composable
fun OnGround(mood: Mood, content: @Composable () -> Unit) {
    val ground = groundFor(mood)
    val base by animateColorAsState(ground.base, tween(260), label = "바탕")
    CompositionLocalProvider(LocalGround provides ground.copy(base = base), content = content)
}

private val Display = FontFamily(Font(R.font.black_han_sans))
private val Body = FontFamily(
    Font(R.font.plex_kr_regular, FontWeight.Normal),
    Font(R.font.plex_kr_semibold, FontWeight.SemiBold),
)

// 한국어를 낱말 가운데서 끊지 않는다.
private val KeepWords = LineBreak(LineBreak.Strategy.HighQuality, LineBreak.Strictness.Strict, LineBreak.WordBreak.Phrase)

object Type {
    val number = TextStyle(fontFamily = Display, fontSize = 104.sp, lineHeight = 104.sp)
    val statement = TextStyle(fontFamily = Display, fontSize = 50.sp, lineHeight = 58.sp, lineBreak = KeepWords)
    val title = TextStyle(fontFamily = Display, fontSize = 34.sp, lineHeight = 42.sp, lineBreak = KeepWords)
    val mark = TextStyle(fontFamily = Display, fontSize = 22.sp, lineHeight = 28.sp)
    val body = TextStyle(fontFamily = Body, fontSize = 17.sp, lineHeight = 27.sp, lineBreak = KeepWords)
    val strong = body.copy(fontWeight = FontWeight.SemiBold)
    val small = TextStyle(fontFamily = Body, fontSize = 15.sp, lineHeight = 23.sp, lineBreak = KeepWords)
}

@Composable
fun Words(text: String, style: TextStyle, modifier: Modifier = Modifier, color: Color = LocalGround.current.ink) =
    BasicText(text, modifier, style.copy(color = color))

/** 큰 글씨와 좁은 화면에서도 숫자를 두 줄로 쪼개지 않고 줄인다. */
@Composable
fun BigNumber(text: String, modifier: Modifier = Modifier) = BasicText(
    text,
    modifier,
    Type.number.copy(color = LocalGround.current.ink),
    maxLines = 1,
    softWrap = false,
    autoSize = TextAutoSize.StepBased(minFontSize = 40.sp, maxFontSize = Type.number.fontSize, stepSize = 2.sp),
)
