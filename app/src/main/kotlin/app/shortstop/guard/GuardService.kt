package app.shortstop.guard

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityWindowInfo
import app.shortstop.BuildConfig
import app.shortstop.core.Consent
import app.shortstop.core.Guard
import app.shortstop.core.Look
import app.shortstop.core.Move
import app.shortstop.core.Pause
import app.shortstop.core.Sighting
import app.shortstop.core.Step
import app.shortstop.core.Target
import app.shortstop.core.detect
import app.shortstop.core.homeTab
import app.shortstop.data.Saved
import app.shortstop.store
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.distinctUntilChangedBy
import kotlinx.coroutines.launch

class GuardService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    private val guard = Guard()
    private val curtain by lazy { Curtain(this) }
    private var scope: CoroutineScope? = null
    private var lastLookAt = 0L
    private var followUps = 0
    private var recheckAt = 0L
    private var expiredAt = -EXPIRY_NOTICE_MS

    private val lookNow = Runnable { look() }

    // 이벤트가 lookNow를 지워도 남아 있어야 한다. 재확인은 이벤트가 없어도 일어나야 하기 때문이다.
    private val recheck = Runnable { look() }
    private val onExpiry = Runnable {
        expiredAt = SystemClock.elapsedRealtime()
        look()
    }

    override fun onServiceConnected() {
        connection.value = true
        scope?.cancel()
        scope = MainScope().also {
            it.launch { store.saved.distinctUntilChangedBy(::wakeKey).collect { onSettingsChanged() } }
        }
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent) {
        if (store.saved.value.consent != Consent.GIVEN) return
        if (event.isWindowFocused) guard.onEnter(SystemClock.elapsedRealtime())
        val pauseLeft = store.pauseRemainingMs()
        if (pauseLeft > 0) return wakeAtExpiry(pauseLeft)
        followUps = FOLLOW_UPS
        val wait = lastLookAt + LOOK_EVERY_MS - SystemClock.uptimeMillis()
        handler.removeCallbacks(lookNow)
        if (wait <= 0) look() else handler.postDelayed(lookNow, wait)
    }

    override fun onInterrupt() = Unit

    override fun onUnbind(intent: Intent?): Boolean {
        disconnect()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        disconnect()
        super.onDestroy()
    }

    private fun disconnect() {
        connection.value = false
        scope?.cancel()
        handler.removeCallbacksAndMessages(null)
        curtain.hide()
    }

    private fun wakeKey(saved: Saved): Triple<Consent, Set<Target>, Pause?> =
        Triple(saved.consent, saved.switchedOn, saved.pause)

    /** Handler는 절전 시간을 세지 않아 늦어진다. 이벤트가 올 때마다 남은 시간으로 다시 맞춘다. */
    private fun wakeAtExpiry(pauseLeft: Long) {
        handler.removeCallbacks(onExpiry)
        handler.postDelayed(onExpiry, pauseLeft)
    }

    private fun onSettingsChanged() {
        handler.removeCallbacks(onExpiry)
        handler.removeCallbacks(recheck)
        guard.reset()
        curtain.hide()
        val remaining = store.pauseRemainingMs()
        if (remaining > 0) wakeAtExpiry(remaining) else look()
    }

    private fun isGuarding() = store.saved.value.consent == Consent.GIVEN && store.pauseRemainingMs() == 0L

    /** 화면을 새로 읽고 그 자리에서 행동한다. 읽기와 행동 사이를 띄우면 뒤로 가기가 다른 앱에 갈 수 있다. */
    private fun look() {
        if (!isGuarding()) return
        lastLookAt = SystemClock.uptimeMillis()
        // 못 읽은 것은 떠난 증거가 아니다. 하던 일이 있으면 조금 뒤에 다시 읽는다.
        val seen = readScreen() ?: return if (guard.isBusy) recheckWithin(UNREADABLE_RETRY_MS) else followUp()
        when (val step = guard.onLook(SystemClock.elapsedRealtime(), seen.look)) {
            Step.None -> if (guard.isBusy) recheckWithin(POLL_MS)

            is Step.Hold -> {
                show(step.target, seen)
                recheckAfter(Guard.HOLD_MS + CLOCK_SLACK_MS)
            }

            Step.Vanished -> curtain.hide()

            is Step.Returned -> store.recordBlock(step.target, returned = true)

            is Step.Act -> {
                val done = perform(step.move, seen.look.sighting)
                log("${step.move} on ${step.target}: $done")
                if (step.showCurtain) show(step.target, seen)
                recheckAfter(Guard.SETTLE_MS + CLOCK_SLACK_MS)
            }

            is Step.GaveUp -> {
                log("gave up on ${step.target}")
                curtain.hide()
                store.recordBlock(step.target, returned = false)
                recheckAfter(POLL_MS)
            }
        }
        if (!guard.isBusy) followUp()
        // 다른 앱의 이벤트는 오지 않으므로 막이 떠 있는 동안은 떠났는지 직접 본다.
        if (curtain.isShown) {
            curtain.keepOnlyOver(seen.packageName, seen.bounds, isSplit())
            recheckWithin(Guard.SETTLE_MS + CLOCK_SLACK_MS)
        }
    }

    private fun show(target: Target, seen: Seen) =
        curtain.show(target, timeUp = isJustExpired(), over = seen.bounds, isSplit = isSplit())

    /**
     * 뷰가 밀려 들어오는 이동은 이벤트를 만들지 않고, 창이 바뀔 때는 이벤트가 창 목록보다 먼저 온다.
     * 이벤트가 왔을 때 아직 안 보이던 숏폼을 놓치지 않도록 마지막 이벤트 뒤에도 잠깐 더 본다.
     */
    private fun followUp() {
        if (followUps == 0) return
        followUps--
        recheckWithin(FOLLOW_UP_MS)
    }

    private fun recheckAfter(delay: Long) {
        recheckAt = SystemClock.uptimeMillis() + delay
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, delay)
    }

    /** 이미 잡힌 재확인을 앞당길 수는 있어도 뒤로 미루지 않는다. 행동 직후에는 이벤트가 계속 온다. */
    private fun recheckWithin(delay: Long) {
        if (!handler.hasCallbacks(recheck) || SystemClock.uptimeMillis() + delay < recheckAt) recheckAfter(delay)
    }

    private class Seen(val look: Look, val bounds: Rect, val packageName: String)

    private fun readScreen(): Seen? {
        val window = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
        val root = window?.root ?: return null
        val name = root.packageName?.toString() ?: return null
        // 앱이 열리는 동안 창 목록의 크기는 틀릴 수 있다(예: 3300×0). 노드와 같은 곳에서 읽어야 서로 맞는다.
        val bounds = Rect().also(root::getBoundsInScreen)
        val target = guarded(name) ?: return Seen(Look(null, null, window.id, hasHomeTab = false), bounds, name)
        val screen = NodeScreen(root, target, bounds.toBox())
        return Seen(Look(target, detect(screen), window.id, hasHomeTab = homeTab(screen) != null), bounds, name)
    }

    private fun guarded(packageName: CharSequence?) = Target.of(packageName)?.takeIf { it in store.saved.value.switchedOn }

    private fun isSplit() = windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }

    /** 창이 초점을 얻으면 변경 종류 없이 온다. 앱 안에서 화면이 바뀌면 종류(창 제목, 나타남)가 붙는다. */
    private val AccessibilityEvent.isWindowFocused
        get() = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && contentChangeTypes == 0

    private fun perform(move: Move, sighting: Sighting?): Boolean = when (move) {
        Move.BACK -> performGlobalAction(GLOBAL_ACTION_BACK)
        Move.HOME_TAB -> (sighting?.homeTab as? Node)?.click() == true
    }

    private fun isJustExpired() = SystemClock.elapsedRealtime() - expiredAt < EXPIRY_NOTICE_MS

    private fun log(message: String) {
        if (BuildConfig.DEBUG) Log.d("Shortstop", message)
    }

    companion object {
        private const val LOOK_EVERY_MS = 150L
        private const val EXPIRY_NOTICE_MS = 2_000L
        private const val POLL_MS = 2_000L
        private const val UNREADABLE_RETRY_MS = 1_000L
        private const val FOLLOW_UP_MS = 200L
        private const val FOLLOW_UPS = 5

        // 재확인은 uptime으로 예약하고 판단은 elapsedRealtime으로 한다. 1ms만 일찍 봐도 POLL_MS를 더 기다린다.
        private const val CLOCK_SLACK_MS = 20L

        private val connection = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = connection
    }
}
