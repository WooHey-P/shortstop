package app.shortstop.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit
import app.shortstop.core.Block
import app.shortstop.core.Consent
import app.shortstop.core.Pause
import app.shortstop.core.ReleaseLog
import app.shortstop.core.Target
import java.time.LocalDate
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

data class LastBlock(val target: Target, val atMillis: Long, val returned: Boolean)

data class Saved(
    val consent: Consent,
    /** 동의한 고지의 판. 1은 릴스와 쇼츠만 말한다. */
    val agreedDisclosure: Int,
    val switchedOn: Set<Block>,
    val pause: Pause?,
    val releases: ReleaseLog,
    val last: LastBlock?,
) {
    val coversAgreed get() = consent == Consent.GIVEN && agreedDisclosure >= COVER_DISCLOSURE

    /** 켜 둔 것 가운데 동의까지 받아 실제로 작동하는 것. */
    val working get() = if (coversAgreed) switchedOn else switchedOn.filterNot { it.isCover }.toSet()

    companion object {
        /** 탐색과 홈 피드를 가린다고 처음 알린 고지. */
        const val COVER_DISCLOSURE = 2
    }
}

/** 기기 안에만 남는 값 전부. 화면과 서비스가 같은 프로세스에서 함께 쓴다. */
class Store(private val context: Context) {
    private val prefs = context.getSharedPreferences("shortstop", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(read())
    val saved: StateFlow<Saved> = state

    private val bootCount get() = Settings.Global.getInt(context.contentResolver, Settings.Global.BOOT_COUNT, 0)
    private val today get() = LocalDate.now().toEpochDay()

    fun pauseRemainingMs(): Long =
        state.value.pause?.remainingMs(SystemClock.elapsedRealtime(), bootCount) ?: 0

    fun waitSeconds(): Int = state.value.releases.waitSeconds(today)

    fun setConsent(consent: Consent) = with(state.value) {
        write(copy(consent = consent, agreedDisclosure = if (consent == Consent.GIVEN) Saved.COVER_DISCLOSURE else 0))
    }

    fun switch(block: Block, on: Boolean) = with(state.value) {
        write(copy(switchedOn = if (on) switchedOn + block else switchedOn - block))
    }

    fun switchOffAfterWait(block: Block) = with(state.value) {
        write(copy(switchedOn = switchedOn - block, releases = releases.plusOne(today)))
    }

    fun open(minutes: Int) = with(state.value) {
        val endsAt = SystemClock.elapsedRealtime() + minutes * 60_000L
        write(copy(pause = Pause(endsAt, bootCount), releases = releases.plusOne(today)))
    }

    fun closeNow() = write(state.value.copy(pause = null))

    fun recordBlock(target: Target, returned: Boolean) =
        write(state.value.copy(last = LastBlock(target, System.currentTimeMillis(), returned)))

    private fun write(next: Saved) {
        prefs.edit {
            putString(CONSENT, next.consent.name)
            putInt(AGREED_DISCLOSURE, next.agreedDisclosure)
            putStringSet(BLOCKS, next.switchedOn.map { it.name }.toSet())
            putLong(PAUSE_ENDS, next.pause?.endsAtElapsed ?: 0)
            putInt(PAUSE_BOOT, next.pause?.bootCount ?: 0)
            putLong(RELEASE_DAY, next.releases.day)
            putInt(RELEASE_COUNT, next.releases.count)
            putString(LAST_TARGET, next.last?.target?.name)
            putLong(LAST_AT, next.last?.atMillis ?: 0)
            putBoolean(LAST_RETURNED, next.last?.returned ?: true)
        }
        state.value = next
    }

    private fun read() = Saved(
        consent = Consent.entries.find { it.name == prefs.getString(CONSENT, null) } ?: Consent.UNANSWERED,
        agreedDisclosure = prefs.getInt(AGREED_DISCLOSURE, if (prefs.getString(CONSENT, null) == Consent.GIVEN.name) 1 else 0),
        switchedOn = readBlocks(),
        pause = prefs.getLong(PAUSE_ENDS, 0).takeIf { it > 0 }?.let { Pause(it, prefs.getInt(PAUSE_BOOT, 0)) },
        releases = ReleaseLog(prefs.getLong(RELEASE_DAY, 0), prefs.getInt(RELEASE_COUNT, 0)),
        last = Target.entries.find { it.name == prefs.getString(LAST_TARGET, null) }
            ?.let { LastBlock(it, prefs.getLong(LAST_AT, 0), prefs.getBoolean(LAST_RETURNED, true)) },
    )

    private fun readBlocks(): Set<Block> {
        val saved = prefs.getStringSet(BLOCKS, null)
        if (saved != null) return Block.entries.filter { it.name in saved }.toSet()
        // 0.1.x는 앱 단위로 저장했다. Instagram을 꺼 둔 사람에게는 새 기능도 켜지 않는다.
        val targets = prefs.getStringSet(SWITCHED_ON_BEFORE_0_2, null) ?: return Block.DEFAULT
        return Block.DEFAULT.filter { it.target.name in targets }.toSet()
    }

    private companion object {
        const val CONSENT = "consent"
        const val AGREED_DISCLOSURE = "agreed_disclosure"
        const val BLOCKS = "blocks"
        const val SWITCHED_ON_BEFORE_0_2 = "switched_on"
        const val PAUSE_ENDS = "pause_ends_elapsed"
        const val PAUSE_BOOT = "pause_boot_count"
        const val RELEASE_DAY = "release_day"
        const val RELEASE_COUNT = "release_count"
        const val LAST_TARGET = "last_target"
        const val LAST_AT = "last_at"
        const val LAST_RETURNED = "last_returned"
    }
}
