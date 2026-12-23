package app.shortstop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.shortstop.core.Consent
import app.shortstop.core.Facts
import app.shortstop.core.HomeState
import app.shortstop.core.Pause
import app.shortstop.core.Service
import app.shortstop.core.SwitchOff
import app.shortstop.core.Target
import app.shortstop.core.homeState
import app.shortstop.core.switchOffRule
import app.shortstop.data.Device
import app.shortstop.data.LastBlock
import app.shortstop.data.Store

enum class Screen { HOME, DISCLOSURE, WAIT, HELP, ABOUT }

/** 무엇을 위해 기다리는가. [switchOff]가 null이면 일시 해제다. */
data class Wait(
    val switchOff: Target?,
    val seconds: Int,
    val minutes: Int = Pause.MINUTES.first(),
    val phase: Phase = Phase.Choosing,
) {
    sealed interface Phase {
        data object Choosing : Phase

        data class Counting(val startedAt: Long, val left: Int) : Phase

        data object Ready : Phase

        data object Interrupted : Phase
    }
}

data class TargetRow(val target: Target, val installed: Boolean, val on: Boolean)

data class HomeUi(val state: HomeState, val rows: List<TargetRow>, val last: LastBlock?, val waitSeconds: Int)

class AppModel(private val store: Store, private val device: Device) : ViewModel() {
    private val stack = mutableStateListOf(Screen.HOME)
    val screen get() = stack.last()
    val canGoBack get() = stack.size > 1

    var home by mutableStateOf(readHome())
        private set
    var wait by mutableStateOf<Wait?>(null)
        private set

    val hasAgreed get() = store.saved.value.consent == Consent.GIVEN
    val isServiceEnabled get() = device.isServiceEnabled()
    val hasAdvancedProtection get() = device.hasAdvancedProtection()

    private var connectingSince: Long? = null

    /** 화면이 보이는 동안 자주 부른다. 권한과 설치 여부는 앱 밖에서 바뀌고 알려 주지 않는다. */
    fun refresh() {
        home = readHome()
        val current = wait ?: return
        val counting = current.phase as? Wait.Phase.Counting ?: return
        val left = current.seconds - ((device.now() - counting.startedAt) / 1000).toInt()
        wait = current.copy(phase = if (left <= 0) Wait.Phase.Ready else counting.copy(left = left))
    }

    private fun readHome(): HomeUi {
        val saved = store.saved.value
        val installed = device.installed()
        val facts = Facts(
            consent = saved.consent,
            service = readService(),
            advancedProtection = device.hasAdvancedProtection(),
            installed = installed,
            switchedOn = saved.switchedOn,
            pauseRemainingMs = store.pauseRemainingMs(),
        )
        return HomeUi(
            state = homeState(facts),
            rows = Target.entries.map { TargetRow(it, it in installed, it in saved.switchedOn) },
            last = saved.last,
            waitSeconds = store.waitSeconds(),
        )
    }

    private fun readService(): Service {
        val waitingSince = connectingSince
        connectingSince = null
        return when {
            !device.isServiceEnabled() -> Service.OFF
            device.isServiceConnected() -> Service.CONNECTED
            else -> {
                val since = waitingSince ?: device.now()
                connectingSince = since
                if (device.now() - since < STALLED_AFTER_MS) Service.CONNECTING else Service.STALLED
            }
        }
    }

    fun go(next: Screen) {
        if (screen != next) stack += next
    }

    fun back() {
        if (screen == Screen.WAIT) wait = null
        if (canGoBack) stack.removeAt(stack.lastIndex)
        refresh()
    }

    fun answerDisclosure(agreed: Boolean) {
        store.setConsent(if (agreed) Consent.GIVEN else Consent.DECLINED)
        goHome()
    }

    fun toggle(target: Target, on: Boolean) {
        when {
            on -> store.switch(target, true)

            else -> when (switchOffRule(readHome().state)) {
                SwitchOff.NOW -> store.switch(target, false)
                SwitchOff.AFTER_WAIT -> startWait(target)
                SwitchOff.UNAVAILABLE -> Unit
            }
        }
        refresh()
    }

    fun askToOpen() = startWait(switchOff = null)

    private fun startWait(switchOff: Target?) {
        wait = Wait(switchOff, store.waitSeconds())
        go(Screen.WAIT)
    }

    fun chooseMinutes(minutes: Int) {
        wait = wait?.copy(minutes = minutes)
    }

    fun beginCounting() {
        // 기다림 길이는 날짜가 바뀌면 달라지므로 시작할 때 다시 잰다.
        val seconds = store.waitSeconds()
        wait = wait?.copy(seconds = seconds, phase = Wait.Phase.Counting(device.now(), seconds))
    }

    fun leftScreen() {
        val current = wait ?: return
        if (current.phase is Wait.Phase.Counting || current.phase == Wait.Phase.Ready) {
            wait = current.copy(phase = Wait.Phase.Interrupted)
        }
    }

    /** 기다리는 사이 권한이나 앱이 바뀌었을 수 있어 다시 확인하고, 맞지 않으면 바뀐 홈을 보여 준다. */
    fun confirmWait() {
        val current = wait?.takeIf { it.phase == Wait.Phase.Ready } ?: return
        val state = readHome().state
        val target = current.switchOff
        when {
            target == null -> if (state is HomeState.Guarding) store.open(current.minutes)
            target !in device.installed() -> Unit
            switchOffRule(state) == SwitchOff.AFTER_WAIT -> store.switchOffAfterWait(target)
            switchOffRule(state) == SwitchOff.NOW -> store.switch(target, false)
        }
        goHome()
    }

    fun closeNow() {
        store.closeNow()
        refresh()
    }

    private fun goHome() {
        wait = null
        while (stack.size > 1) stack.removeAt(stack.lastIndex)
        refresh()
    }

    private companion object {
        const val STALLED_AFTER_MS = 3_000L
    }
}
