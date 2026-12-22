package app.shortstop.core

enum class Move { BACK, HOME_TAB }

sealed interface Step {
    data object None : Step

    /** [move]를 하고 [Guard.SETTLE_MS] 뒤에 새 화면으로 다시 부른다. */
    data class Act(val target: Target, val move: Move, val isFirst: Boolean) : Step

    /** 새 화면에서 숏폼이 사라진 것을 확인했다. */
    data class Returned(val target: Target) : Step

    data class GaveUp(val target: Target) : Step
}

/** 지금 앞에 있는 것. [target]이 null이면 다른 앱이다. 화면을 읽지 못했으면 만들지 않는다. */
data class Look(val target: Target?, val sighting: Sighting?, val windowId: Int)

/**
 * 숏폼 화면에서 한 번에 한 걸음씩 돌려보낸다.
 *
 * 전환 애니메이션 중에는 옛 화면의 노드가 남아 있어, 기다리지 않으면 뒤로 가기가
 * 두 번 나가 앱이 닫힌다. 그래서 행동한 뒤 [SETTLE_MS] 동안은 무엇이 보여도 가만히 있는다.
 */
class Guard {
    private sealed interface State {
        val target: Target?

        data object Idle : State {
            override val target = null
        }

        data class Returning(override val target: Target, val done: List<Move>, val actedAt: Long) : State

        data class Stuck(override val target: Target) : State
    }

    private var state: State = State.Idle

    /**
     * 숏폼이 아닌 화면을 마지막으로 본 창과 때. 방금 본 창이면 뒤로 갈 곳이 있다. 앱을 열자마자 숏폼이거나
     * 다른 앱에 다녀온 사이 화면이 바뀌었으면 뒤로 가기가 앱을 닫을 수 있어 홈 탭을 먼저 누른다.
     */
    private val wayBack = mutableMapOf<Target, Seen>()

    private data class Seen(val windowId: Int, val at: Long)

    /** 돌려보내는 중이거나 포기한 상태. 이벤트가 없어도 호출하는 쪽이 다시 봐야 한다. */
    val isBusy get() = state != State.Idle

    fun reset() {
        state = State.Idle
    }

    fun onLook(now: Long, look: Look): Step {
        if (look.target == null) wayBack.clear()
        if (look.target != null && look.sighting == null) wayBack[look.target] = Seen(look.windowId, now)
        // 다른 대상 앱으로 옮겨 갔으면 새로 들어온 것이다. target이 null인 것은 전환 중 잠깐일 수 있어 기다린다.
        if (look.target != null && state.target != null && look.target != state.target) {
            val ended = finish(look)
            if (!look.isShortForm) return ended
        }
        return when (val current = state) {
            State.Idle -> if (look.isShortForm) act(now, look, done = emptyList()) else Step.None

            is State.Stuck -> if (look.isShortForm) Step.None else finish(look)

            is State.Returning -> when {
                now - current.actedAt < SETTLE_MS -> Step.None

                look.isShortForm -> act(now, look, current.done)

                else -> finish(look)
            }
        }
    }

    private fun finish(look: Look): Step {
        val last = state
        state = State.Idle
        if (last !is State.Returning) return Step.None
        if (last.done.last() == Move.BACK && look.target != last.target) wayBack -= last.target
        return Step.Returned(last.target)
    }

    private val Look.isShortForm get() = target != null && sighting != null

    private fun act(now: Long, look: Look, done: List<Move>): Step {
        val target = checkNotNull(look.target)
        val sighting = checkNotNull(look.sighting)
        val tabFirst = sighting.inShortTab || (done.isEmpty() && !hasWayBack(now, target, look.windowId)) || done.firstOrNull() == Move.HOME_TAB
        val plan = if (tabFirst) TAB_FIRST else BACK_FIRST
        val move = plan.remaining(done).firstOrNull { it == Move.BACK || sighting.homeTab != null }
        if (move == null) {
            state = State.Stuck(target)
            return Step.GaveUp(target)
        }
        state = State.Returning(target, done + move, now)
        return Step.Act(target, move, isFirst = done.isEmpty())
    }

    private fun hasWayBack(now: Long, target: Target, windowId: Int) =
        wayBack[target]?.let { it.windowId == windowId && now - it.at <= WAY_BACK_MS } == true

    private fun List<Move>.remaining(done: List<Move>): List<Move> {
        val left = toMutableList()
        done.forEach { left.remove(it) }
        return left
    }

    companion object {
        const val SETTLE_MS = 700L
        const val WAY_BACK_MS = 3_000L

        // 뒤로 가기가 두 번인 것은 댓글 창이 열려 있으면 첫 번째가 그것만 닫기 때문이다.
        private val BACK_FIRST = listOf(Move.BACK, Move.HOME_TAB, Move.BACK)
        private val TAB_FIRST = listOf(Move.HOME_TAB, Move.BACK, Move.BACK)
    }
}
