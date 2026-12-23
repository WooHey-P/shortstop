package app.shortstop.guard

import android.accessibilityservice.AccessibilityService
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.core.content.ContextCompat
import app.shortstop.BuildConfig
import app.shortstop.Probe
import app.shortstop.R
import app.shortstop.core.Above
import app.shortstop.core.Block
import app.shortstop.core.Consent
import app.shortstop.core.CoverLayout
import app.shortstop.core.CoverPlan
import app.shortstop.core.Coverer
import app.shortstop.core.Guard
import app.shortstop.core.Look
import app.shortstop.core.Move
import app.shortstop.core.Rechecks
import app.shortstop.core.Sighting
import app.shortstop.core.Step
import app.shortstop.core.Target
import app.shortstop.core.awayFrom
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
    private val curtain by lazy { Curtain(this) { if (connection.value) placeCover() } }
    private val coverer = Coverer()
    private val cover by lazy { CoverWindow(this, ::goToStories) }
    private val ownWindows by lazy {
        setOf(R.string.cover_window, R.string.cover_part_window, R.string.curtain_reels, R.string.curtain_shorts, R.string.curtain_time_up).map(::getString).toSet()
    }
    private val rechecks = Rechecks()
    private var scope: CoroutineScope? = null
    private var lastLookAt = 0L

    /** 덮을 화면이 있는 창. 다른 창에 가려 덮개를 치웠어도 남아 있다. null이면 창을 지켜볼 까닭이 없다. */
    private var coveredWindow: Int? = null
    private var coverReadAt = 0L
    private var movingUntil = 0L
    private var eventTimeout = GATHER_EVENTS_MS
    private var unreadableSince: Long? = null
    private var windowsAtRead: List<Any> = emptyList()
    private var lastPlan: CoverPlan? = null
    private var lastBounds: Rect? = null
    private var expiredAt = -EXPIRY_NOTICE_MS

    private val lookNow = Runnable { look() }

    // 이벤트가 lookNow를 지워도 남아 있어야 한다. 재확인은 이벤트가 없어도 일어나야 하기 때문이다.
    private val recheck = Runnable {
        rechecks.onDue()
        look()
    }
    private val watchCover = Runnable { watchCover() }
    private val checkStories = Runnable { placeCover() }
    private val lookAfterMoving = Runnable { look() }
    private val onExpiry = Runnable {
        expiredAt = SystemClock.elapsedRealtime()
        look()
    }

    /** 접근성 창은 잠금 화면 위에도 보인다. */
    private val onScreenChange = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action != Intent.ACTION_SCREEN_OFF) return look()
            handler.removeCallbacks(lookNow)
            cancelRecheck()
            curtain.drop()
            clearCover()
        }
    }

    override fun onServiceConnected() {
        if (!connection.value) {
            val changes = IntentFilter(Intent.ACTION_SCREEN_OFF).apply {
                addAction(Intent.ACTION_SCREEN_ON)
                addAction(Intent.ACTION_USER_PRESENT)
            }
            ContextCompat.registerReceiver(this, onScreenChange, changes, ContextCompat.RECEIVER_NOT_EXPORTED)
        }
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
        rechecks.onEvent()
        Probe.onEvent(event)
        when (event.eventType) {
            AccessibilityEvent.TYPE_VIEW_SCROLLED -> if (event.scrollDeltaY != 0 && event.windowId == coveredWindow) return coverWhileMoving()
            // 화면이나 탭이 바뀌었으면 넘기던 중이라도 바로 읽는다.
            AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED, AccessibilityEvent.TYPE_VIEW_SELECTED -> movingUntil = 0
            else -> Unit
        }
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
        if (connection.value) unregisterReceiver(onScreenChange)
        connection.value = false
        scope?.cancel()
        handler.removeCallbacksAndMessages(null)
        curtain.drop()
        clearCover()
    }

    private fun wakeKey(saved: Saved) = listOf(saved.consent, saved.agreedDisclosure, saved.switchedOn, saved.pause)

    /** Handler는 절전 시간을 세지 않아 늦어진다. 이벤트가 올 때마다 남은 시간으로 다시 맞춘다. */
    private fun wakeAtExpiry(pauseLeft: Long) {
        handler.removeCallbacks(onExpiry)
        handler.postDelayed(onExpiry, pauseLeft)
    }

    private fun onSettingsChanged() {
        handler.removeCallbacks(onExpiry)
        cancelRecheck()
        guard.reset()
        clearCover()
        curtain.hide()
        val remaining = store.pauseRemainingMs()
        if (remaining > 0) wakeAtExpiry(remaining) else look()
    }

    private fun isGuarding() = store.saved.value.consent == Consent.GIVEN && store.pauseRemainingMs() == 0L && isAwake()

    private fun isAwake() =
        getSystemService(PowerManager::class.java).isInteractive && !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    private fun look() {
        if (!isGuarding() || SystemClock.uptimeMillis() < movingUntil) return
        lastLookAt = SystemClock.uptimeMillis()
        sendBack()
        placeCover()
        Probe.onLook(this)
    }

    /** 화면을 새로 읽고 그 자리에서 행동한다. 읽기와 행동 사이를 띄우면 뒤로 가기가 다른 앱에 갈 수 있다. */
    private fun sendBack() {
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
                val done = isStillIn(seen) && perform(step.move, seen.look.sighting)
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

    private fun show(target: Target, seen: Seen) {
        log("curtain")
        curtain.show(target, timeUp = isJustExpired(), over = seen.bounds, isSplit = isSplit())
    }

    private fun followUp() {
        rechecks.followUp(SystemClock.uptimeMillis())
        scheduleRecheck()
    }

    private fun recheckAfter(delay: Long) {
        rechecks.after(SystemClock.uptimeMillis(), delay)
        scheduleRecheck()
    }

    private fun recheckWithin(delay: Long) {
        rechecks.within(SystemClock.uptimeMillis(), delay)
        scheduleRecheck()
    }

    private fun cancelRecheck() {
        rechecks.cancel()
        scheduleRecheck()
    }

    private fun scheduleRecheck() {
        handler.removeCallbacks(recheck)
        rechecks.dueAt?.let { handler.postAtTime(recheck, it) }
    }

    /**
     * 보이는 Instagram 창을 새로 읽고 게시물 자리에 덮개를 놓거나 걷는다. 돌려보내기와 달리 초점을 보지
     * 않는다. 분할 화면에서 옆 앱을 쓰는 동안에도 게시물은 보이기 때문이다.
     */
    private fun placeCover() {
        val blocks = store.saved.value.working.filter { it.isCover }.toSet()
        if (blocks.isEmpty() || !isGuarding()) return clearCover()
        // 막이 떠 있는 동안은 막이 다 가린다. 지금 놓으면 막 위로 올라온다. 걷히기 시작할 때 막이 다시 부른다.
        if (curtain.isShown) return keepWatching()
        coverReadAt = SystemClock.uptimeMillis()
        val found = windows.firstNotNullOfOrNull { window -> planFor(window, blocks)?.let { window.id to it } }
        // 읽는 사이 창이 겹치거나 잠겼을 수 있다. 놓을 자리는 읽고 난 뒤의 창 목록으로 정한다.
        val now = windows
        windowsAtRead = now.others().map(::markOf)
        if (!isAwake()) return clearCover()
        if (found == null && now.isUnreadable()) return keepWhileUnreadable(now)
        unreadableSince = null
        val window = now.find { it.id == found?.first }
        if (found == null || window == null) return clearCover()
        coveredWindow = window.id
        lastPlan = found.second
        lastBounds = boundsOf(window)
        place(found.second, window, now)
        keepWatching()
    }

    private fun place(plan: CoverPlan, window: AccessibilityWindowInfo, all: List<AccessibilityWindowInfo>) {
        val above = all.others().filter { it.layer > window.layer }
            .map { Above(boundsOf(it).toBox(), isApp = it.type == AccessibilityWindowInfo.TYPE_APPLICATION, isFocused = it.isFocused) }
        // 확대하면 읽은 좌표와 창을 놓는 좌표가 어긋난다.
        val visible = if (isMagnified()) null else plan.awayFrom(above, slim = (SLIM_DP * resources.displayMetrics.density).toInt())
        if (visible == null) hideCover() else showCover(visible)
        Probe.note { "cover ${plan.block} ${plan.area} -> ${visible?.area}" }
    }

    private fun planFor(window: AccessibilityWindowInfo, blocks: Set<Block>): CoverPlan? {
        if (window.type != AccessibilityWindowInfo.TYPE_APPLICATION) return null
        val root = window.root ?: return null
        if (Target.of(root.packageName) != Target.INSTAGRAM) return null
        return coverer.plan(SystemClock.elapsedRealtime(), NodeScreen(root, Target.INSTAGRAM, boundsOf(root)), blocks, window.id)
    }

    private fun List<AccessibilityWindowInfo>.isUnreadable() = any { it.id == coveredWindow && it.root == null }

    /** 못 읽은 것은 떠난 증거가 아니다. 다만 오래 두면 엉뚱한 화면을 가릴 수 있다. 겹친 창은 못 읽는 동안에도 비켜선다. */
    private fun keepWhileUnreadable(all: List<AccessibilityWindowInfo>) {
        val since = unreadableSince ?: coverReadAt.also { unreadableSince = it }
        val window = all.first { it.id == coveredWindow }
        val plan = lastPlan?.takeIf { cover.isShown && boundsOf(window) == lastBounds && SystemClock.uptimeMillis() - since < UNREADABLE_KEEP_MS }
        if (plan == null) hideCover() else place(plan, window, all)
        keepWatching()
    }

    private fun keepWatching() {
        handler.removeCallbacks(watchCover)
        handler.postDelayed(watchCover, WATCH_EVERY_MS)
    }

    /**
     * 덮은 화면을 넘기고 있다. 읽지 않고 마지막 자리에서 바로 넓히고, 멈춘 뒤에 읽는다. 넘기는 동안 읽으면 바쁜 앱의 답을
     * 기다리느라 넓힌 덮개를 그리지도 못한다.
     */
    private fun coverWhileMoving() {
        coverer.onScrolled(SystemClock.elapsedRealtime())
        movingUntil = SystemClock.uptimeMillis() + Coverer.MOVING_MS
        val all = windows
        val window = all.find { it.id == coveredWindow } ?: return
        if (cover.isShown && isAwake() && boundsOf(window) == lastBounds) lastPlan?.let { place(it.whileMoving(), window, all) }
        handler.removeCallbacks(lookAfterMoving)
        handler.postDelayed(lookAfterMoving, Coverer.MOVING_MS + CLOCK_SLACK_MS)
    }

    /** 알림창, 키보드, 다이얼로그는 이벤트 없이 덮개 위로 온다. 창 목록은 서비스 안에 있어 자주 봐도 싸다. */
    private fun watchCover() {
        val now = SystemClock.uptimeMillis()
        val isOld = now - coverReadAt >= REREAD_EVERY_MS && now >= movingUntil
        if (isOld || unreadableSince != null || windows.others().map(::markOf) != windowsAtRead) placeCover() else keepWatching()
    }

    private fun clearCover() {
        handler.removeCallbacks(watchCover)
        coveredWindow = null
        unreadableSince = null
        hideCover()
    }

    private fun showCover(plan: CoverLayout) {
        if (!cover.isShown) log("cover ${plan.block}")
        cover.show(plan)
        gatherEvents(!cover.isShown)
    }

    private fun hideCover() {
        if (cover.isShown) log("uncover")
        cover.hide()
        gatherEvents(true)
    }

    /** 모아 받으면 같은 이벤트가 이어지는 동안 하나도 오지 않아 넘기는 것을 끝난 뒤에야 안다. 덮고 있는 동안만 바로 받는다. */
    private fun gatherEvents(isGathering: Boolean) {
        val timeout = if (isGathering) GATHER_EVENTS_MS else 0
        if (eventTimeout == timeout) return
        eventTimeout = timeout
        serviceInfo = serviceInfo?.apply { notificationTimeout = timeout } ?: return
    }

    private fun goToStories() {
        coverer.onStoriesAsked(SystemClock.elapsedRealtime())
        val window = windows.find { it.id == coveredWindow }
        val screen = window?.root?.let { NodeScreen(it, Target.INSTAGRAM, boundsOf(it)) }
        val isClicked = (screen?.let(::homeTab) as? Node)?.click()
        Probe.note { "stories asked, clicked=$isClicked" }
        handler.removeCallbacks(checkStories)
        handler.postDelayed(checkStories, Coverer.STORIES_WAIT_MS + CLOCK_SLACK_MS)
    }

    private fun List<AccessibilityWindowInfo>.others() =
        filterNot { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY && it.title?.toString() in ownWindows }

    private fun markOf(window: AccessibilityWindowInfo) = listOf(window.id, window.type, window.layer, window.isFocused, boundsOf(window))

    /** 앱이 열리는 동안 창 목록의 크기는 틀릴 수 있다(예: 3300×0). 노드와 같은 곳에서 읽어야 서로 맞는다. */
    private fun boundsOf(root: AccessibilityNodeInfo) = Rect().also(root::getBoundsInScreen).toBox()

    private fun boundsOf(window: AccessibilityWindowInfo) = Rect().also(window::getBoundsInScreen)

    @Suppress("DEPRECATION") // 새 API는 Android 13부터 있다.
    private fun isMagnified(): Boolean {
        val scale = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) magnificationController.magnificationConfig?.scale else magnificationController.scale
        return (scale ?: 1f) > 1f
    }

    private class Seen(val look: Look, val bounds: Rect, val packageName: String)

    private fun readScreen(): Seen? {
        val window = windows.firstOrNull { it.type == AccessibilityWindowInfo.TYPE_APPLICATION && it.isFocused }
        val root = window?.root ?: return null
        val name = root.packageName?.toString() ?: return null
        val bounds = Rect().also(root::getBoundsInScreen)
        val target = guarded(name) ?: return Seen(Look(null, null, window.id, hasHomeTab = false), bounds, name)
        val screen = NodeScreen(root, target, bounds.toBox())
        return Seen(Look(target, detect(screen), window.id, hasHomeTab = homeTab(screen) != null), bounds, name)
    }

    private fun guarded(packageName: CharSequence?) = Target.of(packageName)?.takeIf { target -> store.saved.value.working.any { it.target == target && !it.isCover } }

    private fun isSplit() = windows.any { it.type == AccessibilityWindowInfo.TYPE_SPLIT_SCREEN_DIVIDER }

    /** 창이 초점을 얻으면 변경 종류 없이 온다. 앱 안에서 화면이 바뀌면 종류(창 제목, 나타남)가 붙는다. */
    private val AccessibilityEvent.isWindowFocused
        get() = eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED && contentChangeTypes == 0

    /** 읽기가 늦어지는 사이 다른 앱으로 옮겼거나 잠겼을 수 있다. 뒤로 가기는 그때 앞에 있는 앱이 받는다. */
    private fun isStillIn(seen: Seen) = isAwake() && windows.any { it.id == seen.look.windowId && it.isFocused }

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

        /** res/xml의 notificationTimeout과 같다. */
        private const val GATHER_EVENTS_MS = 100L
        private const val EXPIRY_NOTICE_MS = 2_000L
        private const val POLL_MS = 2_000L
        private const val UNREADABLE_RETRY_MS = 1_000L
        private const val WATCH_EVERY_MS = 100L
        /** 이보다 좁은 시스템 창은 제스처를 받는 띠다. 음량 막대는 이보다 넓다. */
        private const val SLIM_DP = 32
        private const val REREAD_EVERY_MS = 1_000L
        private const val UNREADABLE_KEEP_MS = 500L

        // 재확인은 uptime으로 예약하고 판단은 elapsedRealtime으로 한다. 1ms만 일찍 봐도 POLL_MS를 더 기다린다.
        private const val CLOCK_SLACK_MS = 20L

        private val connection = MutableStateFlow(false)
        val isConnected: StateFlow<Boolean> = connection
    }
}
