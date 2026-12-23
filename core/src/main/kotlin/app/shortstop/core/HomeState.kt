package app.shortstop.core

enum class Consent { UNANSWERED, DECLINED, GIVEN }

enum class Service { OFF, CONNECTING, STALLED, CONNECTED }

data class Facts(
    val consent: Consent,
    val service: Service,
    val advancedProtection: Boolean,
    val installed: Set<Target>,
    val switchedOn: Set<Block>,
    val coversAgreed: Boolean,
    val pauseRemainingMs: Long,
)

/** 설계서 3장의 S1–S9. */
sealed interface HomeState {
    data object Intro : HomeState

    data object Declined : HomeState

    data class ServiceOff(val advancedProtection: Boolean) : HomeState

    data object Connecting : HomeState

    data object Stalled : HomeState

    data object NoApps : HomeState

    data object NothingOn : HomeState

    data class Open(val remainingMs: Long) : HomeState

    data class Guarding(val blocks: Set<Block>) : HomeState
}

fun homeState(facts: Facts): HomeState {
    val guarded = facts.switchedOn.filter { it.target in facts.installed && (facts.coversAgreed || !it.isCover) }.toSet()
    return when {
        facts.consent == Consent.UNANSWERED -> HomeState.Intro
        facts.consent == Consent.DECLINED -> HomeState.Declined
        facts.service == Service.OFF -> HomeState.ServiceOff(facts.advancedProtection)
        facts.service == Service.CONNECTING -> HomeState.Connecting
        facts.service == Service.STALLED -> HomeState.Stalled
        facts.installed.isEmpty() -> HomeState.NoApps
        guarded.isEmpty() -> HomeState.NothingOn
        facts.pauseRemainingMs > 0 -> HomeState.Open(facts.pauseRemainingMs)
        else -> HomeState.Guarding(guarded)
    }
}

enum class SwitchOff { NOW, AFTER_WAIT, UNAVAILABLE }

/** 막고 있을 때만 기다리게 한다. 막지 않는 동안의 설정 변경에는 마찰이 필요 없다. */
fun switchOffRule(state: HomeState): SwitchOff = when (state) {
    HomeState.Intro, HomeState.Declined, HomeState.NoApps -> SwitchOff.UNAVAILABLE
    is HomeState.ServiceOff, HomeState.Connecting, HomeState.Stalled, HomeState.NothingOn -> SwitchOff.NOW
    is HomeState.Open, is HomeState.Guarding -> SwitchOff.AFTER_WAIT
}
