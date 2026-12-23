package app.shortstop.ui

import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.shortstop.R

private val Corner = RoundedCornerShape(3.dp)

/** 글자에 붙지 않도록 줄 바깥 여백에 그린다. */
private fun Modifier.focusRing(focused: Boolean, color: Color) = if (!focused) {
    this
} else {
    drawBehind {
        val out = 10.dp.toPx()
        drawRoundRect(color, Offset(-out, 0f), Size(size.width + out * 2, size.height), CornerRadius(3.dp.toPx()), Stroke(3.dp.toPx()))
    }
}

enum class Ball { FALLING, RESTING, PASSED }

/**
 * 이 앱의 유일한 그림. 선이 이어지면 막는 중이고, 벌어지면 공이 지나간다.
 * 상태는 언제나 문장으로도 말하므로 TalkBack에서는 건너뛴다.
 */
@Composable
fun StopLine(gap: Float, ball: Ball, modifier: Modifier = Modifier, steady: Boolean = false) {
    val ground = LocalGround.current
    var arrived by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { arrived = true }
    // 세는 동안(steady)에는 1초에 걸쳐 고르게, 상태가 바뀔 때는 짧고 단단하게. 튕기지 않는다.
    val gapNow by animateFloatAsState(gap, tween(if (steady) 1000 else 140, easing = if (steady) LinearEasing else LinearOutSlowInEasing), label = "틈")
    val depth by animateFloatAsState(
        when {
            !arrived -> -1f
            ball == Ball.FALLING -> -0.32f
            ball == Ball.RESTING -> 0f
            else -> 1f
        },
        tween(280, easing = FastOutLinearInEasing),
        label = "공",
    )
    Canvas(modifier.fillMaxWidth().height(128.dp).clearAndSetSemantics {}) {
        clipRect { drawStop(ground.line, ground.ball, gapNow, depth, lineHeight = 14.dp.toPx(), radius = 17.dp.toPx(), ballAt = 0.8f) }
    }
}

/** [depth] -1은 위쪽 끝, 0은 선 위에 멈춤, 1은 선 아래. */
private fun DrawScope.drawStop(line: Color, ball: Color, gap: Float, depth: Float, lineHeight: Float, radius: Float, ballAt: Float) {
    val top = size.height * 0.52f
    val ballX = size.width * ballAt
    val half = size.width * gap / 2
    val gapStart = (ballX - half).coerceAtLeast(0f)
    val gapEnd = (ballX + half).coerceAtMost(size.width)
    if (gap <= 0f) {
        drawRect(line, Offset(0f, top), Size(size.width, lineHeight))
    } else {
        drawRect(line, Offset(0f, top), Size(gapStart, lineHeight))
        drawRect(line, Offset(gapEnd, top), Size(size.width - gapEnd, lineHeight))
    }
    val rest = top - radius
    val y = if (depth <= 0) rest + (rest + radius) * depth else rest + (lineHeight * 1.2f + radius * 2) * depth
    drawCircle(ball, radius, Offset(ballX, y))
}

@Composable
fun Bar(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, filled: Boolean = true, selected: Boolean? = null) {
    val ground = LocalGround.current
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val focused by touches.collectIsFocusedAsState()
    val shape = if (filled) Modifier.background(ground.ink, Corner) else Modifier.border(1.5.dp, ground.ink, Corner)
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 60.dp)
            .alpha(if (pressed) 0.72f else 1f)
            .then(if (focused) Modifier.border(3.dp, ground.ball, Corner).padding(5.dp) else Modifier)
            .then(shape)
            .clickable(touches, indication = null, role = if (selected == null) Role.Button else Role.RadioButton, onClick = onClick)
            .then(if (selected == null) Modifier else Modifier.semantics { this.selected = selected })
            .padding(horizontal = 20.dp, vertical = 14.dp),
        contentAlignment = Alignment.Center,
    ) {
        Words(text, Type.strong.copy(textAlign = TextAlign.Center), color = if (filled) ground.base else ground.ink)
    }
}

/** 한 줄짜리 이동. 오른쪽 덧붙임은 누르면 무슨 일이 생기는지 미리 말한다. */
@Composable
fun LinkRow(text: String, onClick: () -> Unit, note: String? = null) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    val focused by touches.collectIsFocusedAsState()
    Column(
        Modifier
            .fillMaxWidth()
            .alpha(if (pressed) 0.6f else 1f)
            .focusRing(focused, LocalGround.current.ball)
            .clickable(touches, indication = null, role = Role.Button, onClick = onClick)
            .heightIn(min = 56.dp)
            .padding(vertical = 14.dp),
    ) {
        Words(text, Type.strong)
        if (note != null) Words(note, Type.small, color = LocalGround.current.quiet)
    }
}

@Composable
fun Rule() = Box(Modifier.fillMaxWidth().height(1.dp).background(LocalGround.current.rule))

/** 스위치도 선과 공이다. 켜면 공이 선 위에 멈추고, 끄면 벌어진 틈으로 빠진다. */
@Composable
fun StopSwitchRow(name: String, on: Boolean, onWord: Int, offWord: Int, installed: Boolean, enabled: Boolean, onToggle: (Boolean) -> Unit) {
    val ground = LocalGround.current
    val touches = remember { MutableInteractionSource() }
    val focused by touches.collectIsFocusedAsState()
    val gap by animateFloatAsState(if (on) 0f else 0.46f, tween(140), label = "스위치 틈")
    val depth by animateFloatAsState(if (on) 0f else 1f, tween(160, easing = FastOutLinearInEasing), label = "스위치 공")
    val word = stringResource(
        when {
            !installed -> R.string.row_not_installed
            on -> onWord
            else -> offWord
        },
    )
    Row(
        Modifier
            .fillMaxWidth()
            .focusRing(focused, ground.ball)
            .toggleable(on && installed, touches, indication = null, enabled = installed && enabled, role = Role.Switch, onValueChange = onToggle)
            .semantics { stateDescription = word }
            .heightIn(min = 72.dp)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f).clearAndSetSemantics { text = AnnotatedString(name) }) {
            Words(name, Type.strong)
            Words(word, Type.small, color = ground.quiet)
        }
        if (installed) {
            Canvas(Modifier.padding(start = 16.dp).size(64.dp, 44.dp).alpha(if (enabled) 1f else 0.45f)) {
                drawStop(ground.line, ground.ball, gap, depth, lineHeight = 6.dp.toPx(), radius = 8.dp.toPx(), ballAt = 0.5f)
            }
        }
    }
}
