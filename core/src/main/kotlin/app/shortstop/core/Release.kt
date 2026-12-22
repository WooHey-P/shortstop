package app.shortstop.core

/** 일시 해제. 벽시계 대신 부팅 후 시간을 써서 기기 시각을 바꿔도 늘어나지 않는다. */
data class Pause(val endsAtElapsed: Long, val bootCount: Int) {
    fun remainingMs(nowElapsed: Long, bootCount: Int): Long =
        if (bootCount != this.bootCount) 0 else (endsAtElapsed - nowElapsed).coerceIn(0, MAX_MINUTES * 60_000L)

    companion object {
        val MINUTES = listOf(5, 15)
        const val MAX_MINUTES = 15
    }
}

/** [day]에 [count]번 해제했다. */
data class ReleaseLog(val day: Long, val count: Int) {
    fun countOn(today: Long): Int = if (day == today) count else 0

    fun plusOne(today: Long) = ReleaseLog(today, countOn(today) + 1)

    /** 해제할수록 길어진다. 늘 같으면 금방 익숙해져 멈출 틈이 되지 못한다. */
    fun waitSeconds(today: Long): Int = (WAIT_STEP * (countOn(today) + 1)).coerceAtMost(WAIT_MAX)

    companion object {
        const val WAIT_STEP = 20
        const val WAIT_MAX = 120
    }
}
