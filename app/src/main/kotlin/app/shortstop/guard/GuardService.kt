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
        val pauseLeft = store.pauseRemainingMs()
        if (pauseLeft > 0) return wakeAtExpiry(pauseLeft)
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
        val seen = readScreen()
        when (val step = guard.onLook(SystemClock.elapsedRealtime(), seen.look)) {
            Step.None -> if (guard.isStuck) recheckAfter(STUCK_POLL_MS)

            is Step.Returned -> store.recordBlock(step.target, returned = true)

            is Step.Act -> {
                val done = perform(step.move, seen.look.sighting)
                log("${step.move} on ${step.target}: $done")
                if (step.isFirst) curtain.show(step.target, timeUp = isJustExpired(), over = seen.bounds)
                recheckAfter(Guard.SETTLE_MS + 20)
            }

            is Step.GaveUp -> {
                log("gave up on ${step.target}")
                curtain.hide()
                store.recordBlock(step.target, returned = false)
                recheckAfter(STUCK_POLL_MS)
            }
        }
        // 다른 앱의 이벤트는 오지 않으므로 막이 떠 있는 동안은 떠났는지 직접 본다.
        if (curtain.isShown) {
            if (seen.packageName != null) curtain.keepOnlyOver(seen.packageName)
            if (!handler.hasCallbacks(recheck)) recheckAfter(Guard.SETTLE_MS)
        }
    }

    private fun recheckAfter(delay: Long) {
        handler.removeCallbacks(recheck)
        handler.postDelayed(recheck, delay)
    }

    private class Seen(val look: Look, val bounds: Rect, val packageName: String?)

    private fun readScreen(): Seen {
        val window = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
        val root = window?.root
        val target = Target.of(root?.packageName)?.takeIf { it in store.saved.value.switchedOn }
        val bounds = Rect().also { window?.getBoundsInScreen(it) }
        if (root == null || target == null) return Seen(Look(null, null), bounds, root?.packageName?.toString())
        return Seen(Look(target, detect(NodeScreen(root, target, bounds.toBox()))), bounds, target.packageName)
    }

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
        private const val STUCK_POLL_MS = 2_000L

        private val connection = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = connection
    }
}
