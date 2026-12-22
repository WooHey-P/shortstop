package app.shortstop.core

enum class Move { BACK, HOME_TAB }

sealed interface Step {
    data object None : Step

    /** [move]를 하고 [Guard.SETTLE_MS] 뒤에 새 화면으로 다시 부른다. */
    data class Act(val target: Target, val move: Move, val isFirst: Boolean) : Step

    data class Returned(val target: Target) : Step

    data class GaveUp(val target: Target) : Step
}

/** 지금 앞에 있는 것. [target]이 null이면 다른 앱이다. */
data class Look(val target: Target?, val sighting: Sighting?)

/**
 * 숏폼 화면에서 한 번에 한 걸음씩 돌려보낸다.
 *
 * 전환 애니메이션 중에는 옛 화면의 노드가 남아 있어, 기다리지 않으면 뒤로 가기가
 * 두 번 나가 앱이 닫힌다. 그래서 행동한 뒤 [SETTLE_MS] 동안은 무엇이 보여도 가만히 있는다.
 */
class Guard {
    private sealed interface State {
        data object Idle : State

        data class Returning(val target: Target, val done: List<Move>, val actedAt: Long) : State

        data class Stuck(val target: Target) : State
    }

    private var state: State = State.Idle

    /** 뒤로 갔더니 앱을 나가 버린 대상. 다음에는 홈 탭을 먼저 누른다. */
    private val backExits = mutableSetOf<Target>()

    fun reset() {
        state = State.Idle
    }

    fun onLook(now: Long, look: Look): Step = when (val current = state) {
        State.Idle -> if (look.isShortForm) act(now, look, done = emptyList()) else Step.None

        is State.Stuck -> {
            if (!look.isShortForm || look.target != current.target) state = State.Idle
            Step.None
        }

        is State.Returning -> when {
            now - current.actedAt < SETTLE_MS -> Step.None

            look.isShortForm && look.target == current.target -> act(now, look, current.done)

            else -> {
                if (look.target == null && current.done.last() == Move.BACK) backExits += current.target
                state = State.Idle
                Step.Returned(current.target)
            }
        }
    }

    private val Look.isShortForm get() = target != null && sighting != null

    private fun act(now: Long, look: Look, done: List<Move>): Step {
        val target = checkNotNull(look.target)
        val sighting = checkNotNull(look.sighting)
        val tabFirst = sighting.inShortTab || (done.isEmpty() && backExits.remove(target)) || done.firstOrNull() == Move.HOME_TAB
        val plan = if (tabFirst) TAB_FIRST else BACK_FIRST
        val move = plan.remaining(done).firstOrNull { it == Move.BACK || sighting.homeTab != null }
        if (move == null) {
            state = State.Stuck(target)
            return Step.GaveUp(target)
        }
        state = State.Returning(target, done + move, now)
        return Step.Act(target, move, isFirst = done.isEmpty())
    }

    private fun List<Move>.remaining(done: List<Move>): List<Move> {
        val left = toMutableList()
        done.forEach { left.remove(it) }
        return left
    }

    companion object {
        const val SETTLE_MS = 700L

        // 뒤로 가기가 두 번인 것은 댓글 창이 열려 있으면 첫 번째가 그것만 닫기 때문이다.
        private val BACK_FIRST = listOf(Move.BACK, Move.HOME_TAB, Move.BACK)
        private val TAB_FIRST = listOf(Move.HOME_TAB, Move.BACK, Move.BACK)
    }
}
