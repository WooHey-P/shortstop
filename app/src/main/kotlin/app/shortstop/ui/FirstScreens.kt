package app.shortstop.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shortstop.R
import app.shortstop.core.Block

@Composable
fun IntroScreen(onNext: () -> Unit) = Page(
    Mood.GUARDING,
    top = {
        Words(stringResource(R.string.app_name), Type.mark, Modifier.edge())
    },
    bottom = {
        Words(stringResource(R.string.intro_title), Type.statement, Modifier.edge().semantics { heading() })
        StopLine(gap = 0f, Ball.RESTING)
        Column(Modifier.edge()) {
            Words(stringResource(R.string.intro_body), Type.body)
            Spacer(Modifier.height(32.dp))
            Bar(stringResource(R.string.intro_next), onNext)
        }
    },
)

/** Play 정책의 눈에 띄는 고지. 다른 안내와 섞지 않고, 뒤로 가기는 동의가 아니다. [turnsOn]은 예전 고지에 동의한 사람에게만 온다. */
@Composable
fun DisclosureScreen(
    alreadyAgreed: Boolean,
    turnsOn: Set<Block>?,
    serviceAlreadyOn: Boolean,
    onAnswer: (Boolean) -> Unit,
    onBack: () -> Unit,
    onOpenAccessibility: () -> Unit,
) = Page(
    Mood.BLANK,
    top = {
        Column(Modifier.edge()) {
            Words(stringResource(R.string.disclosure_title), Type.title, Modifier.semantics { heading() })
            Spacer(Modifier.height(20.dp))
            Words(stringResource(R.string.disclosure_lead), Type.body)
            Passage(R.string.disclosure_why_title, R.string.disclosure_why)
            Passage(R.string.disclosure_windows_title, R.string.disclosure_windows)
            Passage(R.string.disclosure_not_title, R.string.disclosure_not)
            Passage(R.string.disclosure_keep_title, R.string.disclosure_keep)
            when (turnsOn) {
                null -> null
                setOf(Block.EXPLORE, Block.FEED) -> R.string.disclosure_agree_both
                setOf(Block.EXPLORE) -> R.string.disclosure_agree_explore
                setOf(Block.FEED) -> R.string.disclosure_agree_feed
                else -> R.string.disclosure_agree_nothing
            }?.let { Passage(R.string.disclosure_agree_title, it) }
            Spacer(Modifier.height(32.dp))
        }
    },
    bottom = {
        Column(Modifier.edge()) {
            if (alreadyAgreed) {
                // 다시 읽는 화면에 거절 버튼을 두면 기다림을 건너뛰는 끄기가 된다. 철회는 접근성 설정에서 바로 한다.
                Bar(stringResource(R.string.back_home), onBack, filled = false)
            } else {
                Bar(stringResource(R.string.disclosure_agree), { onAnswer(true) })
                Spacer(Modifier.height(12.dp))
                Bar(stringResource(R.string.disclosure_decline), { onAnswer(false) }, filled = false)
            }
            if (serviceAlreadyOn) LinkRow(stringResource(R.string.disclosure_turn_off), onOpenAccessibility)
        }
    },
)

@Composable
fun Passage(title: Int, body: Int) {
    Spacer(Modifier.height(24.dp))
    Words(stringResource(title), Type.strong, Modifier.semantics { heading() })
    Spacer(Modifier.height(4.dp))
    Words(stringResource(body), Type.body, color = LocalGround.current.quiet)
}
