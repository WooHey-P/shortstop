package app.shortstop.data

import android.content.Context
import android.os.SystemClock
import android.provider.Settings
import androidx.core.content.edit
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
    val switchedOn: Set<Target>,
    val pause: Pause?,
    val releases: ReleaseLog,
    val last: LastBlock?,
)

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

    fun setConsent(consent: Consent) = write(state.value.copy(consent = consent))

    fun switch(target: Target, on: Boolean) = with(state.value) {
        write(copy(switchedOn = if (on) switchedOn + target else switchedOn - target))
    }

    fun switchOffAfterWait(target: Target) = with(state.value) {
        write(copy(switchedOn = switchedOn - target, releases = releases.plusOne(today)))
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
            putStringSet(SWITCHED_ON, next.switchedOn.map { it.name }.toSet())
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
        switchedOn = prefs.getStringSet(SWITCHED_ON, null)
            ?.mapNotNull { name -> Target.entries.find { it.name == name } }?.toSet()
            ?: Target.entries.toSet(),
        pause = prefs.getLong(PAUSE_ENDS, 0).takeIf { it > 0 }?.let { Pause(it, prefs.getInt(PAUSE_BOOT, 0)) },
        releases = ReleaseLog(prefs.getLong(RELEASE_DAY, 0), prefs.getInt(RELEASE_COUNT, 0)),
        last = Target.entries.find { it.name == prefs.getString(LAST_TARGET, null) }
            ?.let { LastBlock(it, prefs.getLong(LAST_AT, 0), prefs.getBoolean(LAST_RETURNED, true)) },
    )

    private companion object {
        const val CONSENT = "consent"
        const val SWITCHED_ON = "switched_on"
        const val PAUSE_ENDS = "pause_ends_elapsed"
        const val PAUSE_BOOT = "pause_boot_count"
        const val RELEASE_DAY = "release_day"
        const val RELEASE_COUNT = "release_count"
        const val LAST_TARGET = "last_target"
        const val LAST_AT = "last_at"
        const val LAST_RETURNED = "last_returned"
    }
}
