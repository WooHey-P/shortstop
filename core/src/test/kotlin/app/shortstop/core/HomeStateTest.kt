package app.shortstop.core

import app.shortstop.core.Block.EXPLORE
import app.shortstop.core.Block.FEED
import app.shortstop.core.Block.REELS
import app.shortstop.core.Block.SHORTS
import app.shortstop.core.Target.INSTAGRAM
import app.shortstop.core.Target.YOUTUBE
import org.junit.Assert.assertEquals
import org.junit.Test

class HomeStateTest {
    private val ok = Facts(
        consent = Consent.GIVEN,
        service = Service.CONNECTED,
        advancedProtection = false,
        installed = setOf(INSTAGRAM, YOUTUBE),
        switchedOn = setOf(REELS, SHORTS),
        coversAgreed = true,
        pauseRemainingMs = 0,
    )

    @Test
    fun `상태마다 설계서의 홈이 나온다`() {
        val table = listOf(
            ok.copy(consent = Consent.UNANSWERED) to HomeState.Intro,
            ok.copy(consent = Consent.DECLINED) to HomeState.Declined,
            ok.copy(service = Service.OFF, advancedProtection = true) to HomeState.ServiceOff(true),
            ok.copy(service = Service.OFF) to HomeState.ServiceOff(false),
            ok.copy(service = Service.CONNECTING) to HomeState.Connecting,
            ok.copy(service = Service.STALLED) to HomeState.Stalled,
            ok.copy(installed = emptySet()) to HomeState.NoApps,
            ok.copy(switchedOn = emptySet()) to HomeState.NothingOn,
            ok.copy(installed = setOf(YOUTUBE), switchedOn = setOf(REELS, EXPLORE, FEED)) to HomeState.NothingOn,
            ok.copy(pauseRemainingMs = 1) to HomeState.Open(1),
            ok to HomeState.Guarding(setOf(REELS, SHORTS)),
            ok.copy(installed = setOf(YOUTUBE)) to HomeState.Guarding(setOf(SHORTS)),
            ok.copy(switchedOn = Block.entries.toSet()) to HomeState.Guarding(Block.entries.toSet()),
            ok.copy(switchedOn = setOf(FEED)) to HomeState.Guarding(setOf(FEED)),
            // 예전 고지에만 동의한 사람에게는 가리기가 켜져 있어도 작동하지 않는다.
            ok.copy(switchedOn = Block.entries.toSet(), coversAgreed = false) to HomeState.Guarding(setOf(REELS, SHORTS)),
            ok.copy(switchedOn = setOf(EXPLORE, FEED), coversAgreed = false) to HomeState.NothingOn,
            ok.copy(advancedProtection = true) to HomeState.Guarding(setOf(REELS, SHORTS)),
        )
        table.forEach { (facts, expected) -> assertEquals(expected, homeState(facts)) }
    }

    @Test
    fun `여러 문제가 겹치면 먼저 풀어야 할 것을 보여 준다`() {
        val broken = Facts(Consent.UNANSWERED, Service.OFF, false, emptySet(), emptySet(), false, 60_000)
        assertEquals(HomeState.Intro, homeState(broken))
        assertEquals(HomeState.ServiceOff(false), homeState(broken.copy(consent = Consent.GIVEN)))
        assertEquals(HomeState.NoApps, homeState(broken.copy(consent = Consent.GIVEN, service = Service.CONNECTED)))
    }

    @Test
    fun `막고 있을 때만 끄기 전에 기다린다`() {
        val table = mapOf(
            HomeState.Intro to SwitchOff.UNAVAILABLE,
            HomeState.Declined to SwitchOff.UNAVAILABLE,
            HomeState.ServiceOff(false) to SwitchOff.NOW,
            HomeState.Connecting to SwitchOff.NOW,
            HomeState.Stalled to SwitchOff.NOW,
            HomeState.NoApps to SwitchOff.UNAVAILABLE,
            HomeState.NothingOn to SwitchOff.NOW,
            HomeState.Open(1) to SwitchOff.AFTER_WAIT,
            HomeState.Guarding(setOf(SHORTS)) to SwitchOff.AFTER_WAIT,
        )
        table.forEach { (state, expected) -> assertEquals("$state", expected, switchOffRule(state)) }
    }
}
