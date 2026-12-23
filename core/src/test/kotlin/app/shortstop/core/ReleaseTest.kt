package app.shortstop.core

import org.junit.Assert.assertEquals
import org.junit.Test

class ReleaseTest {
    @Test
    fun `해제는 시간이 지나거나 재시작하면 끝난다`() {
        val pause = Pause(endsAtElapsed = 400_000, bootCount = 7)
        assertEquals(300_000, pause.remainingMs(100_000, 7))
        assertEquals(0, pause.remainingMs(400_000, 7))
        assertEquals(0, pause.remainingMs(900_000, 7))
        assertEquals(0, pause.remainingMs(1_000, 8))
    }

    @Test
    fun `기다림은 해제할수록 길어지고 날짜가 바뀌면 돌아온다`() {
        var log = ReleaseLog(day = 0, count = 0)
        val waits = List(8) { log.waitSeconds(10).also { log = log.plusOne(10) } }
        assertEquals(listOf(20, 40, 60, 80, 100, 120, 120, 120), waits)
        assertEquals(20, log.waitSeconds(11))
        assertEquals(ReleaseLog(11, 1), log.plusOne(11))
    }
}
