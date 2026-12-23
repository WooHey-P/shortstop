package app.shortstop.core

enum class Move { BACK, HOME_TAB }

sealed interface Step {
    data object None : Step

    /** 숏폼이 보인다. 막은 바로 내려도 되지만 돌려보내기는 [Guard.HOLD_MS] 뒤에 새 화면을 보고 정한다. */
    data class Hold(val target: Target) : Step

    /** 돌려보내기 전에 숏폼이 스스로 사라졌다. */
    data object Vanished : Step

    /** [move]를 하고 [Guard.SETTLE_MS] 뒤에 새 화면으로 다시 부른다. [showCurtain]은 이번 차단에서 막을 아직 내리지 않았다는 뜻이다. */
    data class Act(val target: Target, val move: Move, val showCurtain: Boolean) : Step

    /** 새 화면에서 숏폼이 사라진 것을 확인했다. */
    data class Returned(val target: Target) : Step

    data class GaveUp(val target: Target) : Step
}

/**
 * 지금 앞에 있는 것. [target]이 null이면 다른 앱이다. 화면을 읽지 못했으면 만들지 않는다.
 * [hasHomeTab]이 false면 아직 그려지지 않은 빈 화면일 수 있다.
 */
data class Look(val target: Target?, val sighting: Sighting?, val windowId: Int, val hasHomeTab: Boolean)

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

        data class Noticed(override val target: Target, val at: Long) : State

        data class Returning(override val target: Target, val done: List<Move>, val actedAt: Long) : State

        data class Stuck(override val target: Target) : State
    }

    private var state: State = State.Idle

    /**
     * 앱에 들어온 뒤로 숏폼이 아닌 화면을 본 창. 여기서는 뒤로 갈 곳이 있다. 들어오자마자 숏폼이면
     * 뒤로 가기가 앱을 닫을 수 있어 홈 탭을 먼저 누른다. 앱이 켜질 때 같은 창이 잠깐 비어 있으므로
     * 하단 탭까지 보인 화면만 센다.
     */
    private val wayBack = mutableMapOf<Target, Int>()

    /** 돌려보내는 중이거나 포기한 상태. 이벤트가 없어도 호출하는 쪽이 다시 봐야 한다. */
    val isBusy get() = state != State.Idle

    fun reset() {
        state = State.Idle
    }

    /**
     * 앱에 새로 들어왔다. 다녀온 사이 화면이 바뀌었을 수 있으므로 전에 본 것과 하던 시도를 버린다.
     * 행동한 직후라면 그 행동으로 창이 바뀐 것이라 시도는 이어 간다. 버리면 끝없이 되풀이할 수 있다.
     */
    fun onEnter(now: Long) {
        wayBack.clear()
        when (val current = state) {
            is State.Stuck -> state = State.Idle
            is State.Returning -> if (now - current.actedAt >= SETTLE_MS) state = State.Idle
            is State.Noticed, State.Idle -> Unit
        }
    }

    fun onLook(now: Long, look: Look): Step {
        // 다른 앱이 앞에 있었으면 떠난 것이다. 금방 돌아오면 onEnter가 오지 않기도 한다.
        wayBack.keys.retainAll { it == look.target }
        if (look.target != null && look.sighting == null && look.hasHomeTab) wayBack[look.target] = look.windowId
        // 다른 대상 앱으로 옮겨 갔으면 새로 들어온 것이다. target이 null인 것은 전환 중 잠깐일 수 있어 기다린다.
        if (look.target != null && state.target != null && look.target != state.target) {
            val ended = finish(look)
            if (!look.isShortForm) return ended
        }
        return when (val current = state) {
            State.Idle -> if (look.isShortForm) act(now, look, done = emptyList()) else Step.None

            is State.Noticed -> when {
                !look.isShortForm -> finish(look)
                now - current.at < HOLD_MS -> Step.None
                else -> act(now, look, done = emptyList(), held = true)
            }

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
        if (last is State.Noticed) return Step.Vanished
        if (last !is State.Returning) return Step.None
        return Step.Returned(last.target)
    }

    private val Look.isShortForm get() = target != null && sighting != null

    private fun act(now: Long, look: Look, done: List<Move>, held: Boolean = false): Step {
        val target = checkNotNull(look.target)
        val sighting = checkNotNull(look.sighting)
        val tabFirst = sighting.inShortTab || (done.isEmpty() && wayBack[target] != look.windowId) || done.firstOrNull() == Move.HOME_TAB
        val plan = if (tabFirst) TAB_FIRST else BACK_FIRST
        val move = plan.remaining(done).firstOrNull { it == Move.BACK || sighting.homeTab != null }
        if (move == null) {
            state = State.Stuck(target)
            return Step.GaveUp(target)
        }
        if (move == Move.BACK && done.isEmpty() && !held) {
            state = State.Noticed(target, now)
            return Step.Hold(target)
        }
        state = State.Returning(target, done + move, now)
        return Step.Act(target, move, showCurtain = done.isEmpty() && !held)
    }

    private fun List<Move>.remaining(done: List<Move>): List<Move> {
        val left = toMutableList()
        done.forEach { left.remove(it) }
        return left
    }

    companion object {
        const val SETTLE_MS = 700L

        /**
         * 앱에 돌아올 때 화면 내용이 [onEnter]보다 0.1초쯤 먼저 오고, 앱이 켜질 때는 릴스가 하단 탭보다
         * 먼저 나타나기도 한다. 뒤로 가기는 되돌릴 수 없으므로
         * 첫 행동이 뒤로 가기면 이만큼 기다렸다가 정한다.
         */
        const val HOLD_MS = 300L

        // 뒤로 가기가 두 번인 것은 댓글 창이 열려 있으면 첫 번째가 그것만 닫기 때문이다.
        private val BACK_FIRST = listOf(Move.BACK, Move.HOME_TAB, Move.BACK)
        private val TAB_FIRST = listOf(Move.HOME_TAB, Move.BACK, Move.BACK)
    }
}
