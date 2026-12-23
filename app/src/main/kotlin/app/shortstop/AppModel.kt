package app.shortstop

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import app.shortstop.core.Block
import app.shortstop.core.Consent
import app.shortstop.core.Facts
import app.shortstop.core.HomeState
import app.shortstop.core.Pause
import app.shortstop.core.Service
import app.shortstop.core.SwitchOff
import app.shortstop.core.homeState
import app.shortstop.core.switchOffRule
import app.shortstop.data.Device
import app.shortstop.data.LastBlock
import app.shortstop.data.Store

enum class Screen { HOME, DISCLOSURE, WAIT, HELP, ABOUT }

/** 무엇을 위해 기다리는가. [switchOff]가 null이면 일시 해제다. */
data class Wait(
    val switchOff: Block?,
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

/** [on]은 실제로 작동하는가다. 새 고지에 동의하지 않은 가리기는 켜 두었어도 꺼진 것으로 보인다. */
data class BlockRow(val block: Block, val installed: Boolean, val on: Boolean)

/** 업데이트한 사람에게 새로 가릴 수 있다고 알린다. */
enum class CoverOffer { NONE, EXPLORE_TURNS_ON, NOTHING_TURNS_ON }

data class HomeUi(val state: HomeState, val rows: List<BlockRow>, val offer: CoverOffer, val last: LastBlock?, val waitSeconds: Int)

class AppModel(private val store: Store, private val device: Device) : ViewModel() {
    private val stack = mutableStateListOf(Screen.HOME)
    val screen get() = stack.last()
    val canGoBack get() = stack.size > 1

    var home by mutableStateOf(readHome())
        private set
    var wait by mutableStateOf<Wait?>(null)
        private set

    private val consent get() = store.saved.value.consent
    val coversAgreed get() = store.saved.value.coversAgreed
    val isServiceEnabled get() = device.isServiceEnabled()
    val hasAdvancedProtection get() = device.hasAdvancedProtection()

    private var connectingSince: Long? = null

    /** 새 고지에 동의하면 켤 것. 고지로 보낸 스위치를 다시 누르지 않게 한다. */
    private var turnOnAfterAgreeing: Block? = null

    /** 새 고지에 동의하면 켜져 있을 가리기. 알릴 것이 없으면 null이다. */
    val turnsOnByAgreeing: Set<Block>?
        get() = if (home.offer == CoverOffer.NONE) null else (store.saved.value.switchedOn + setOfNotNull(turnOnAfterAgreeing)).filter { it.isCover }.toSet()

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
            coversAgreed = saved.coversAgreed,
            pauseRemainingMs = store.pauseRemainingMs(),
        )
        return HomeUi(
            state = homeState(facts),
            rows = Block.entries.map { BlockRow(it, it.target in installed, it in saved.working) },
            offer = when {
                saved.consent != Consent.GIVEN || saved.coversAgreed || Block.EXPLORE.target !in installed -> CoverOffer.NONE
                Block.EXPLORE in saved.switchedOn -> CoverOffer.EXPLORE_TURNS_ON
                else -> CoverOffer.NOTHING_TURNS_ON
            },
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
        if (screen == Screen.DISCLOSURE) turnOnAfterAgreeing = null
        if (canGoBack) stack.removeAt(stack.lastIndex)
        refresh()
    }

    fun answerDisclosure(agreed: Boolean) {
        if (agreed) {
            store.setConsent(Consent.GIVEN)
            turnOnAfterAgreeing?.let { store.switch(it, true) }
        } else if (consent != Consent.GIVEN) {
            // 예전 고지에 동의한 사람이 새 고지를 미루는 것은 거절이 아니다. 거절로 치면 기다림 없는 끄기가 된다.
            store.setConsent(Consent.DECLINED)
        }
        turnOnAfterAgreeing = null
        goHome()
    }

    fun toggle(block: Block, on: Boolean) {
        when {
            on && block.isCover && !coversAgreed -> {
                turnOnAfterAgreeing = block
                go(Screen.DISCLOSURE)
            }

            on -> store.switch(block, true)

            else -> when (switchOffRule(readHome().state)) {
                SwitchOff.NOW -> store.switch(block, false)
                SwitchOff.AFTER_WAIT -> startWait(block)
                SwitchOff.UNAVAILABLE -> Unit
            }
        }
        refresh()
    }

    fun askToOpen() = startWait(switchOff = null)

    private fun startWait(switchOff: Block?) {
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
        val block = current.switchOff
        when {
            block == null -> if (state is HomeState.Guarding) store.open(current.minutes)
            block.target !in device.installed() -> Unit
            switchOffRule(state) == SwitchOff.AFTER_WAIT -> store.switchOffAfterWait(block)
            switchOffRule(state) == SwitchOff.NOW -> store.switch(block, false)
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
