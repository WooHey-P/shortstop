package app.shortstop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class RechecksTest {
    private val rechecks = Rechecks()

    @Test
    fun `마지막 이벤트 뒤에도 다섯 번 더 보고 멈춘다`() {
        rechecks.onEvent()
        var now = 0L
        repeat(Rechecks.FOLLOW_UPS) {
            rechecks.followUp(now)
            now += Rechecks.FOLLOW_UP_MS
            assertEquals(now, rechecks.dueAt)
            rechecks.onDue()
        }
        rechecks.followUp(now)
        assertNull(rechecks.dueAt)
    }

    @Test
    fun `새 이벤트가 오면 다시 다섯 번을 센다`() {
        rechecks.onEvent()
        repeat(Rechecks.FOLLOW_UPS) { rechecks.followUp(0) }
        rechecks.onDue()
        rechecks.onEvent()
        rechecks.followUp(1_000)
        assertEquals(1_200L, rechecks.dueAt)
    }

    @Test
    fun `더 이른 재확인은 앞당기고 더 늦은 것은 이미 잡힌 때를 미루지 않는다`() {
        rechecks.after(now = 0, delay = 2_000)
        rechecks.within(now = 0, delay = 200)
        assertEquals(200L, rechecks.dueAt)
        rechecks.within(now = 100, delay = 2_000)
        assertEquals(200L, rechecks.dueAt)
    }

    @Test
    fun `행동 직후의 재확인은 먼저 잡힌 것을 밀어낸다`() {
        rechecks.within(now = 0, delay = 200)
        rechecks.after(now = 100, delay = 700)
        assertEquals(800L, rechecks.dueAt)
    }

    @Test
    fun `지난 재확인이 새 재확인을 막지 않는다`() {
        rechecks.within(now = 0, delay = 200)
        rechecks.onDue()
        rechecks.within(now = 250, delay = 2_000)
        assertEquals(2_250L, rechecks.dueAt)
        rechecks.cancel()
        assertNull(rechecks.dueAt)
    }
}
