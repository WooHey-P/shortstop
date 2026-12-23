package app.shortstop.ui

import android.text.format.DateUtils
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.shortstop.CoverOffer
import app.shortstop.HomeUi
import app.shortstop.R
import app.shortstop.core.Block
import app.shortstop.core.HomeState
import app.shortstop.core.SwitchOff
import app.shortstop.core.Target
import app.shortstop.core.switchOffRule
import app.shortstop.data.LastBlock

@Composable
fun HomeScreen(
    home: HomeUi,
    onReadDisclosure: () -> Unit,
    onOpenAccessibility: () -> Unit,
    onAskToOpen: () -> Unit,
    onCloseNow: () -> Unit,
    onToggle: (Block, Boolean) -> Unit,
    onHelp: () -> Unit,
    onAbout: () -> Unit,
) {
    val state = home.state
    val mood = when (state) {
        is HomeState.Guarding -> Mood.GUARDING
        is HomeState.Open -> Mood.OPEN
        HomeState.Intro, HomeState.Declined, is HomeState.ServiceOff, HomeState.Connecting,
        HomeState.Stalled, HomeState.NoApps, HomeState.NothingOn,
        -> Mood.BLANK
    }
    Page(
        mood,
        top = {
            Words(stringResource(R.string.app_name), Type.mark, Modifier.edge())
        },
        bottom = {
            Column(Modifier.fillMaxWidth().edge()) { Statement(state) }
            when (state) {
                is HomeState.Guarding -> StopLine(gap = 0f, Ball.RESTING)
                is HomeState.Open -> StopLine(gap = 0.3f, Ball.PASSED)
                else -> StopLine(gap = 0.3f, Ball.FALLING)
            }
            Column(Modifier.edge()) {
                when (state) {
                    HomeState.Declined -> Bar(stringResource(R.string.home_read_again), onReadDisclosure)

                    is HomeState.ServiceOff -> Bar(stringResource(R.string.home_turn_on), onOpenAccessibility)

                    HomeState.Stalled -> Bar(stringResource(R.string.home_restart), onOpenAccessibility)

                    is HomeState.Open -> Bar(stringResource(R.string.home_close_now), onCloseNow)

                    HomeState.Intro, HomeState.Connecting, HomeState.NoApps, HomeState.NothingOn, is HomeState.Guarding -> Unit
                }
                if (state is HomeState.ServiceOff) {
                    LinkRow(stringResource(R.string.home_switch_locked), onHelp)
                }
                Spacer(Modifier.height(8.dp))
                if (state != HomeState.Declined) {
                    when (home.offer) {
                        CoverOffer.NONE -> null
                        CoverOffer.EXPLORE_TURNS_ON -> R.string.offer_explore_turns_on
                        CoverOffer.NOTHING_TURNS_ON -> R.string.offer_nothing_turns_on
                    }?.let {
                        LinkRow(stringResource(R.string.offer_title), onReadDisclosure, stringResource(it))
                        Rule()
                    }
                    home.rows.forEach { row ->
                        StopSwitchRow(
                            name = stringResource(row.block.rowName),
                            on = row.on,
                            onWord = when (state) {
                                is HomeState.Guarding -> if (row.block.isCover) R.string.row_cover_on else R.string.row_on
                                is HomeState.Open -> if (row.block.isCover) R.string.row_cover_after_open else R.string.row_after_open
                                else -> if (row.block.isCover) R.string.row_cover_will_guard else R.string.row_will_guard
                            },
                            offWord = if (row.block.isCover) R.string.row_cover_off else R.string.row_off,
                            installed = row.installed,
                            enabled = !row.on || switchOffRule(state) != SwitchOff.UNAVAILABLE,
                            onToggle = { onToggle(row.block, it) },
                        )
                        Rule()
                    }
                    home.last?.let { LastLine(it) }
                }
                if (state is HomeState.Guarding) {
                    LinkRow(stringResource(R.string.home_ask_open), onAskToOpen, stringResource(R.string.home_ask_open_note, home.waitSeconds))
                }
                if (state !is HomeState.ServiceOff && state != HomeState.Declined) LinkRow(stringResource(R.string.home_help), onHelp)
                LinkRow(stringResource(R.string.home_about), onAbout)
            }
        },
    )
}

@Composable
private fun Statement(state: HomeState) {
    if (state is HomeState.Open) return Countdown(state.remainingMs)
    val title = when (state) {
        HomeState.Intro, HomeState.Declined -> stringResource(R.string.home_state_declined)

        is HomeState.ServiceOff -> stringResource(R.string.home_state_off)

        HomeState.Connecting -> stringResource(R.string.home_state_connecting)

        HomeState.Stalled -> stringResource(R.string.home_state_stalled)

        HomeState.NoApps -> stringResource(R.string.home_state_no_apps)

        HomeState.NothingOn -> stringResource(R.string.home_state_nothing_on)

        is HomeState.Open -> ""

        is HomeState.Guarding -> stringResource(guardingTitle(state.blocks))
    }
    val detail = when (state) {
        HomeState.Intro, HomeState.Declined -> stringResource(R.string.home_detail_declined)
        is HomeState.ServiceOff -> stringResource(if (state.advancedProtection) R.string.home_detail_off_protected else R.string.home_detail_off)
        HomeState.Connecting -> stringResource(R.string.home_detail_connecting)
        HomeState.Stalled -> stringResource(R.string.home_detail_stalled)
        HomeState.NoApps -> stringResource(R.string.home_detail_no_apps)
        HomeState.NothingOn -> stringResource(R.string.home_detail_nothing_on)
        is HomeState.Open -> ""
        is HomeState.Guarding -> stringResource(R.string.home_detail_guarding)
    }
    Words(title, Type.statement, Modifier.semantics { heading() })
    Spacer(Modifier.height(12.dp))
    Words(detail, Type.body, color = LocalGround.current.quiet)
}

@Composable
private fun Countdown(remainingMs: Long) {
    // 0:00에서 멈춰 보이지 않게 올림한다.
    val seconds = ((remainingMs + 999) / 1000).toInt()
    val spoken = stringResource(R.string.open_spoken, seconds / 60, seconds % 60)
    Column(
        Modifier.clearAndSetSemantics {
            contentDescription = spoken
            heading()
        },
    ) {
        BigNumber("%d:%02d".format(seconds / 60, seconds % 60))
        Words(stringResource(R.string.home_state_open), Type.title)
    }
    Spacer(Modifier.height(12.dp))
    Words(stringResource(R.string.home_detail_open), Type.body)
}

@Composable
private fun LastLine(last: LastBlock) {
    val context = LocalContext.current
    val day = DateUtils.getRelativeTimeSpanString(last.atMillis, System.currentTimeMillis(), DateUtils.DAY_IN_MILLIS)
    val time = DateUtils.formatDateTime(context, last.atMillis, DateUtils.FORMAT_SHOW_TIME)
    val app = stringResource(last.target.appName)
    val text = stringResource(if (last.returned) R.string.last_returned else R.string.last_failed, "$day $time", app)
    Words(text, Type.small, Modifier.padding(vertical = 14.dp), LocalGround.current.quiet)
}

/** 돌려보내는 것이 있으면 그것을 말한다. 가리는 것은 아래 스위치에 보인다. */
private fun guardingTitle(blocks: Set<Block>) = when {
    Block.REELS in blocks && Block.SHORTS in blocks -> R.string.home_state_guarding_both
    Block.REELS in blocks -> R.string.home_state_guarding_reels
    Block.SHORTS in blocks -> R.string.home_state_guarding_shorts
    Block.EXPLORE in blocks && Block.FEED in blocks -> R.string.home_state_covering_both
    Block.EXPLORE in blocks -> R.string.home_state_covering_explore
    else -> R.string.home_state_covering_feed
}

private val Block.rowName get() = when (this) {
    Block.REELS -> R.string.row_reels
    Block.EXPLORE -> R.string.row_explore
    Block.FEED -> R.string.row_feed
    Block.SHORTS -> R.string.row_shorts
}

private val Target.appName get() = when (this) {
    Target.INSTAGRAM -> R.string.instagram
    Target.YOUTUBE -> R.string.youtube
}
