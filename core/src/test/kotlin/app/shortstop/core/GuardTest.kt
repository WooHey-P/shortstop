package app.shortstop.core

import app.shortstop.core.Move.BACK
import app.shortstop.core.Move.HOME_TAB
import app.shortstop.core.Target.INSTAGRAM
import app.shortstop.core.Target.YOUTUBE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class GuardTest {
    private val guard = Guard()
    private var now = 0L

    private fun shorts(target: Target = YOUTUBE, inTab: Boolean = false, homeTab: Boolean = true, window: Int = target.ordinal) =
        Look(target, Sighting(inTab, if (homeTab) FakeNode() else null), window, homeTab)

    private val normal = Look(YOUTUBE, null, YOUTUBE.ordinal, hasHomeTab = true)
    private val otherApp = Look(null, null, windowId = 99, hasHomeTab = false)

    /** 두 앱 모두 숏폼이 아닌 화면을 지나왔다. */
    @Before
    fun walkIn() {
        Target.entries.forEach { look(Look(it, null, it.ordinal, hasHomeTab = true)) }
    }

    private fun lookOnce(look: Look, after: Long): Step {
        now += after
        return guard.onLook(now, look)
    }

    /** 기다리라고 하면 기다렸다가 다시 본다. */
    private fun look(look: Look, after: Long = Guard.SETTLE_MS): Step {
        val step = lookOnce(look, after)
        return if (step is Step.Hold) lookOnce(look, Guard.HOLD_MS) else step
    }

    @Test
    fun `일반 화면과 다른 앱에서는 아무것도 하지 않는다`() {
        assertEquals(Step.None, look(normal))
        assertEquals(Step.None, look(otherApp))
    }

    @Test
    fun `전환 중에 옛 화면이 남아 있어도 뒤로 가기는 한 번만 한다`() {
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(shorts()))
        assertEquals(Step.None, look(shorts(), after = 100))
        assertEquals(Step.None, look(otherApp, after = 100))
        assertEquals(Step.None, look(shorts(), after = 100))
        assertEquals(Step.Returned(YOUTUBE), look(normal))
        assertEquals(Step.None, look(normal))
    }

    @Test
    fun `숏폼 탭에서는 홈 탭을 먼저 누른다`() {
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts(inTab = true)))
    }

    @Test
    fun `그대로면 다음 방법을 쓰고 모두 실패하면 멈춘다`() {
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(shorts()))
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = false), look(shorts()))
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(shorts()))
        assertEquals(Step.GaveUp(YOUTUBE), look(shorts()))
        repeat(5) { assertEquals(Step.None, look(shorts())) }
        assertTrue(guard.isBusy)
        look(otherApp)
        assertFalse(guard.isBusy)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts()))
    }

    @Test
    fun `홈 탭이 안 보이면 뒤로 가기만 두 번 한다`() {
        val viewer = shorts(INSTAGRAM, homeTab = false)
        assertEquals(Step.Act(INSTAGRAM, BACK, showCurtain = false), look(viewer))
        assertEquals(Step.Act(INSTAGRAM, BACK, showCurtain = false), look(viewer))
        assertEquals(Step.GaveUp(INSTAGRAM), look(viewer))
    }

    @Test
    fun `뒤로 갔더니 앱을 나갔으면 다음에는 홈 탭을 먼저 누른다`() {
        look(shorts())
        look(otherApp)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts()))
        look(normal)
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(shorts()))
    }

    @Test
    fun `열자마자 숏폼이면 뒤로 가기가 앱을 닫으므로 홈 탭을 먼저 누른다`() {
        val firstScreen = shorts(window = 7)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(firstScreen))
        assertEquals(Step.Returned(YOUTUBE), look(Look(YOUTUBE, null, 7, hasHomeTab = true)))
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(firstScreen))
        look(Look(YOUTUBE, null, 7, hasHomeTab = true))
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(shorts(window = 8, homeTab = false)))
    }

    @Test
    fun `앱에 다시 들어오자마자 숏폼이면 전에 본 화면을 믿지 않고 홈 탭을 먼저 누른다`() {
        look(normal)
        guard.onEnter(now)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts()))
    }

    @Test
    fun `켜지는 중의 빈 화면은 돌아갈 곳으로 치지 않는다`() {
        guard.onEnter(now)
        look(Look(YOUTUBE, null, YOUTUBE.ordinal, hasHomeTab = false))
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts()))
    }

    @Test
    fun `하단 탭이 없는 대화로 들어와 연 릴스는 뒤로 간다`() {
        guard.onEnter(now)
        look(Look(INSTAGRAM, null, INSTAGRAM.ordinal, hasHomeTab = false))
        assertEquals(Step.Act(INSTAGRAM, BACK, showCurtain = false), look(shorts(INSTAGRAM, homeTab = false)))
    }

    @Test
    fun `다른 앱이 앞에 보였으면 신호가 없어도 다시 들어온 것으로 친다`() {
        look(normal)
        look(otherApp)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts()))
    }

    @Test
    fun `들어왔다는 신호가 화면보다 조금 늦게 와도 뒤로 가지 않는다`() {
        assertEquals(Step.Hold(YOUTUBE), lookOnce(shorts(), after = 1))
        guard.onEnter(now)
        assertEquals(Step.None, lookOnce(shorts(), after = Guard.HOLD_MS - 1))
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = false), lookOnce(shorts(), after = 1))
    }

    @Test
    fun `포기한 뒤 바로 다시 들어오면 처음부터 막는다`() {
        repeat(4) { look(shorts()) }
        assertTrue(guard.isBusy)
        guard.onEnter(now)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts(), after = 1))
    }

    @Test
    fun `행동하고 충분히 지난 뒤 들어오면 이전 시도를 잇지 않는다`() {
        val tab = shorts(inTab = true)
        look(tab)
        guard.onEnter(now + Guard.SETTLE_MS - 1)
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(tab))
        guard.onEnter(now + Guard.SETTLE_MS)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(tab))
    }

    @Test
    fun `행동으로 창이 바뀐 것은 다시 들어온 것이 아니므로 되풀이하지 않고 포기한다`() {
        repeat(3) {
            look(shorts())
            guard.onEnter(now)
        }
        assertEquals(Step.GaveUp(YOUTUBE), look(shorts()))
    }

    @Test
    fun `켜지는 중에 하단 탭이 늦게 나타나도 뒤로 가지 않는다`() {
        assertEquals(Step.Hold(YOUTUBE), lookOnce(shorts(window = 7, homeTab = false), after = 1))
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = false), lookOnce(shorts(window = 7), after = Guard.HOLD_MS))
    }

    @Test
    fun `기다리는 사이 숏폼이 사라지면 막만 걷는다`() {
        assertEquals(Step.Hold(YOUTUBE), lookOnce(shorts(), after = 1))
        assertEquals(Step.Vanished, lookOnce(normal, after = 100))
        assertFalse(guard.isBusy)
    }

    @Test
    fun `다른 앱으로 옮겨 가면 남은 행동을 버린다`() {
        look(shorts())
        assertEquals(Step.Returned(YOUTUBE), look(otherApp))
        repeat(3) { assertEquals(Step.None, look(otherApp)) }
    }

    @Test
    fun `해제로 초기화하면 다시 처음부터 센다`() {
        look(shorts())
        guard.reset()
        assertEquals(Step.Act(YOUTUBE, BACK, showCurtain = false), look(shorts(), after = 1))
    }

    @Test
    fun `다른 대상 앱의 숏폼으로 옮겨 가면 기다리지 않고 새로 막는다`() {
        look(shorts())
        assertEquals(Step.Act(INSTAGRAM, HOME_TAB, showCurtain = true), lookOnce(shorts(INSTAGRAM), after = 100))
        repeat(3) { look(shorts(INSTAGRAM)) }
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, showCurtain = true), look(shorts()))
    }

    @Test
    fun `나간 곳이 다른 대상 앱이어도 뒤로 가면 나간다는 것을 기억한다`() {
        look(shorts(INSTAGRAM))
        assertEquals(Step.Returned(INSTAGRAM), look(normal, after = 100))
        assertEquals(Step.Act(INSTAGRAM, HOME_TAB, showCurtain = true), look(shorts(INSTAGRAM)))
    }
}
