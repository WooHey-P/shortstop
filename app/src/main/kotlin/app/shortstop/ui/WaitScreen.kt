package app.shortstop.ui

import android.os.Build
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shortstop.R
import app.shortstop.Wait
import app.shortstop.Wait.Phase
import app.shortstop.core.Block
import app.shortstop.core.Pause
import app.shortstop.core.ReleaseLog

/** 여는 버튼은 언제나 테두리만, 그만두는 버튼은 채워서 보여 준다. */
@Composable
fun WaitScreen(wait: Wait, onMinutes: (Int) -> Unit, onBegin: () -> Unit, onConfirm: () -> Unit, onQuit: () -> Unit) {
    val phase = wait.phase
    val view = LocalView.current
    DisposableEffect(phase is Phase.Counting) {
        view.keepScreenOn = phase is Phase.Counting
        onDispose { view.keepScreenOn = false }
    }
    LaunchedEffect(phase == Phase.Ready) {
        if (phase == Phase.Ready && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            view.performHapticFeedback(HapticFeedbackConstants.CONFIRM)
        }
    }
    Page(
        Mood.GUARDING,
        top = {
            Words(stringResource(R.string.app_name), Type.mark, Modifier.edge())
        },
        bottom = {
            Column(Modifier.edge()) { WaitStatement(wait) }
            StopLine(gap = openedShare(wait) * 0.3f, Ball.RESTING, steady = phase is Phase.Counting)
            Column(Modifier.edge()) {
                if (wait.switchOff == null && phase == Phase.Choosing) {
                    Row(Modifier.selectableGroup(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                        Pause.MINUTES.forEach { minutes ->
                            Bar(
                                stringResource(R.string.wait_minutes, minutes),
                                { onMinutes(minutes) },
                                Modifier.weight(1f),
                                filled = minutes == wait.minutes,
                                selected = minutes == wait.minutes,
                            )
                        }
                    }
                    Spacer(Modifier.height(24.dp))
                }
                when (phase) {
                    Phase.Choosing -> Bar(stringResource(R.string.wait_begin, wait.seconds), onBegin, filled = false)
                    Phase.Interrupted -> Bar(stringResource(R.string.wait_begin_again, wait.seconds), onBegin, filled = false)
                    Phase.Ready -> Bar(confirmLabel(wait), onConfirm, filled = false)
                    is Phase.Counting -> Unit
                }
                if (phase !is Phase.Counting) Spacer(Modifier.height(12.dp))
                Bar(stringResource(R.string.wait_quit), onQuit)
            }
        },
    )
}

private fun openedShare(wait: Wait): Float = when (val phase = wait.phase) {
    Phase.Choosing, Phase.Interrupted -> 0f
    // 애니메이션이 1초 뒤를 따라가므로 한 칸 앞을 목표로 준다.
    is Phase.Counting -> ((wait.seconds - phase.left + 1f) / wait.seconds).coerceAtMost(1f)
    Phase.Ready -> 1f
}

@Composable
private fun WaitStatement(wait: Wait) {
    val phase = wait.phase
    if (phase is Phase.Counting) {
        val spoken = stringResource(R.string.wait_counting_spoken, wait.seconds)
        BigNumber(
            phase.left.toString(),
            Modifier.clearAndSetSemantics {
                contentDescription = spoken
                liveRegion = LiveRegionMode.Polite
            },
        )
        Spacer(Modifier.height(8.dp))
        Words(stringResource(R.string.wait_counting), Type.body)
        return
    }
    val title = when (phase) {
        Phase.Choosing -> when (wait.switchOff) {
            null -> R.string.wait_open_title
            Block.REELS -> R.string.wait_off_reels_title
            Block.EXPLORE -> R.string.wait_off_explore_title
            Block.FEED -> R.string.wait_off_feed_title
            Block.SHORTS -> R.string.wait_off_shorts_title
        }

        Phase.Interrupted -> R.string.wait_interrupted_title

        else -> if (wait.switchOff == null) R.string.wait_ready_open else R.string.wait_ready_off
    }
    Words(
        stringResource(title),
        Type.statement,
        Modifier.semantics {
            heading()
            liveRegion = LiveRegionMode.Polite
        },
    )
    Spacer(Modifier.height(12.dp))
    val detail = when (phase) {
        Phase.Choosing -> stringResource(R.string.wait_why, ReleaseLog.WAIT_STEP, ReleaseLog.WAIT_MAX)
        Phase.Interrupted -> stringResource(R.string.wait_interrupted)
        else -> if (wait.switchOff == null) stringResource(R.string.wait_ready_open_detail, wait.minutes) else stringResource(R.string.wait_ready_off_detail)
    }
    Words(detail, Type.body, color = LocalGround.current.quiet)
}

@Composable
private fun confirmLabel(wait: Wait) = when (wait.switchOff) {
    null -> stringResource(R.string.wait_open, wait.minutes)
    Block.REELS -> stringResource(R.string.wait_off_reels)
    Block.EXPLORE -> stringResource(R.string.wait_off_explore)
    Block.FEED -> stringResource(R.string.wait_off_feed)
    Block.SHORTS -> stringResource(R.string.wait_off_shorts)
}
