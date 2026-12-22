package app.shortstop.core

import app.shortstop.core.Move.BACK
import app.shortstop.core.Move.HOME_TAB
import app.shortstop.core.Target.INSTAGRAM
import app.shortstop.core.Target.YOUTUBE
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GuardTest {
    private val guard = Guard()
    private var now = 0L

    private fun shorts(target: Target = YOUTUBE, inTab: Boolean = false, homeTab: Boolean = true) =
        Look(target, Sighting(inTab, if (homeTab) FakeNode() else null))

    private val normal = Look(YOUTUBE, null)
    private val otherApp = Look(null, null)

    private fun look(look: Look, after: Long = Guard.SETTLE_MS): Step {
        now += after
        return guard.onLook(now, look)
    }

    @Test
    fun `일반 화면과 다른 앱에서는 아무것도 하지 않는다`() {
        assertEquals(Step.None, look(normal))
        assertEquals(Step.None, look(otherApp))
    }

    @Test
    fun `전환 중에 옛 화면이 남아 있어도 뒤로 가기는 한 번만 한다`() {
        assertEquals(Step.Act(YOUTUBE, BACK, isFirst = true), look(shorts()))
        assertEquals(Step.None, look(shorts(), after = 100))
        assertEquals(Step.None, look(otherApp, after = 100))
        assertEquals(Step.None, look(shorts(), after = 100))
        assertEquals(Step.Returned(YOUTUBE), look(normal))
        assertEquals(Step.None, look(normal))
    }

    @Test
    fun `숏폼 탭에서는 홈 탭을 먼저 누른다`() {
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, isFirst = true), look(shorts(inTab = true)))
    }

    @Test
    fun `그대로면 다음 방법을 쓰고 모두 실패하면 멈춘다`() {
        assertEquals(Step.Act(YOUTUBE, BACK, isFirst = true), look(shorts()))
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, isFirst = false), look(shorts()))
        assertEquals(Step.Act(YOUTUBE, BACK, isFirst = false), look(shorts()))
        assertEquals(Step.GaveUp(YOUTUBE), look(shorts()))
        repeat(5) { assertEquals(Step.None, look(shorts())) }
        assertTrue(guard.isStuck)
        look(otherApp)
        assertFalse(guard.isStuck)
        assertEquals(Step.Act(YOUTUBE, BACK, isFirst = true), look(shorts()))
    }

    @Test
    fun `홈 탭이 안 보이면 뒤로 가기만 두 번 한다`() {
        val viewer = shorts(INSTAGRAM, homeTab = false)
        assertEquals(Step.Act(INSTAGRAM, BACK, isFirst = true), look(viewer))
        assertEquals(Step.Act(INSTAGRAM, BACK, isFirst = false), look(viewer))
        assertEquals(Step.GaveUp(INSTAGRAM), look(viewer))
    }

    @Test
    fun `뒤로 갔더니 앱을 나갔으면 다음에는 홈 탭을 먼저 누른다`() {
        look(shorts())
        look(otherApp)
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, isFirst = true), look(shorts()))
        look(normal)
        assertEquals(Step.Act(YOUTUBE, BACK, isFirst = true), look(shorts()))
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
        assertEquals(Step.Act(YOUTUBE, BACK, isFirst = true), look(shorts(), after = 1))
    }

    @Test
    fun `다른 대상 앱의 숏폼으로 옮겨 가면 기다리지 않고 새로 막는다`() {
        look(shorts())
        assertEquals(Step.Act(INSTAGRAM, BACK, isFirst = true), look(shorts(INSTAGRAM), after = 100))
        repeat(3) { look(shorts(INSTAGRAM)) }
        assertEquals(Step.Act(YOUTUBE, HOME_TAB, isFirst = true), look(shorts()))
    }

    @Test
    fun `나간 곳이 다른 대상 앱이어도 뒤로 가면 나간다는 것을 기억한다`() {
        look(shorts(INSTAGRAM))
        assertEquals(Step.Returned(INSTAGRAM), look(normal, after = 100))
        assertEquals(Step.Act(INSTAGRAM, HOME_TAB, isFirst = true), look(shorts(INSTAGRAM)))
    }
}
