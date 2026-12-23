package app.shortstop.core

/**
 * 다음에 화면을 다시 볼 때를 정한다. 뷰가 밀려 들어오는 이동은 이벤트를 만들지 않고, 창이 바뀔 때는 이벤트가
 * 창 목록보다 먼저 온다. 이벤트가 왔을 때 아직 안 보이던 것을 놓치지 않도록 마지막 이벤트 뒤에도 잠깐 더 본다.
 */
class Rechecks {
    private var followUps = 0

    /** 예약된 시각. 없으면 null. */
    var dueAt: Long? = null
        private set

    fun onEvent() {
        followUps = FOLLOW_UPS
    }

    /** 예약한 때가 되어 다시 본다. */
    fun onDue() {
        dueAt = null
    }

    fun cancel() {
        dueAt = null
    }

    fun after(now: Long, delay: Long) {
        dueAt = now + delay
    }

    /** 이미 잡힌 재확인을 앞당길 수는 있어도 뒤로 미루지 않는다. 행동 직후에는 이벤트가 계속 온다. */
    fun within(now: Long, delay: Long) {
        dueAt = minOf(dueAt ?: Long.MAX_VALUE, now + delay)
    }

    fun followUp(now: Long) {
        if (followUps == 0) return
        followUps--
        within(now, FOLLOW_UP_MS)
    }

    companion object {
        const val FOLLOW_UP_MS = 200L
        const val FOLLOW_UPS = 5
    }
}
