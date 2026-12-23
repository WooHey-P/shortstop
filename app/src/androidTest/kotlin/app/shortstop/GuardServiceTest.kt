package app.shortstop

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import app.shortstop.core.Consent
import app.shortstop.core.Target
import app.shortstop.guard.GuardService
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test

/** 진짜 서비스를 켜고 :fixture(Instagram 흉내 앱)를 조작한다. fixture가 없으면 건너뛴다. */
class GuardServiceTest {
    private val automation = InstrumentationRegistry.getInstrumentation()
        .getUiAutomation(UiAutomation.FLAG_DONT_SUPPRESS_ACCESSIBILITY_SERVICES)
    private val store get() = appContext.store
    private var servicesBefore: String? = null

    @Before
    fun setUp() {
        val version = shell("dumpsys package $INSTAGRAM").lines().find { "versionName=" in it }.orEmpty()
        assumeTrue("fixture가 설치되어 있어야 한다", "fixture" in version)
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        store.setConsent(Consent.GIVEN)
        Target.entries.forEach { store.switch(it, true) }
        store.closeNow()
        servicesBefore = shell("settings get secure enabled_accessibility_services").trim()
        shell("settings put secure enabled_accessibility_services app.shortstop/${GuardService::class.java.name}")
        waitUntil("서비스 연결", 15_000) { GuardService.isConnected.value }
    }

    @After
    fun tearDown() {
        // 건너뛴 테스트에도 불린다. 바꾼 것이 없으면 아무것도 건드리지 않는다.
        val servicesBefore = servicesBefore ?: return
        shell("settings delete secure enabled_accessibility_services")
        val isOff = comesTrue(5_000) { !GuardService.isConnected.value }
        shell("am force-stop $INSTAGRAM")
        if (servicesBefore != "null" && servicesBefore.isNotEmpty()) {
            shell("settings put secure enabled_accessibility_services $servicesBefore")
        }
        assertTrue("서비스 끊김", isOff)
    }

    @Test
    fun 릴스_탭은_피드로_돌아온다() {
        launch()
        tap("clips_tab")
        waitUntil("피드") { isOn("open_feed_reel") }
        waitUntil("성공 기록") { store.saved.value.last?.let { it.target == Target.INSTAGRAM && it.returned } == true }
    }

    @Test
    fun 릴스가_첫_화면이어도_앱을_닫지_않는다() {
        listOf(0, 0, 0, 0, 0, 400, 1_000).forEach { blankMs ->
            leave()
            shell("am force-stop $INSTAGRAM")
            launch("--es start clips --ez hideSelected true --ei blankMs $blankMs")
            waitUntil("피드") { isOn("open_feed_reel") }
            SystemClock.sleep(SETTLED)
            assertTrue(isOn("open_feed_reel"))
        }
    }

    @Test
    fun 쓰던_앱에_릴스로_다시_들어와도_앱을_닫지_않는다() {
        // 0.4초는 손으로 낼 수 있는 가장 빠른 왕복쯤이다. 서비스가 떠난 것을 아직 따라잡는 중일 수 있다.
        listOf(400, 400, SETTLED).forEach { away ->
            launch()
            leave(away)
            launch("--es start clips --ez hideSelected true")
            waitUntil("피드") { isOn("open_feed_reel") }
            SystemClock.sleep(SETTLED)
            assertTrue(isOn("open_feed_reel"))
        }
    }

    @Test
    fun 피드와_DM에서_연_릴스는_열었던_자리로_돌아온다() {
        launch()
        tap("open_feed_reel")
        waitUntil("피드") { isOn("open_feed_reel") }
        SystemClock.sleep(SETTLED)
        tap("direct_tab")
        tap("open_thread")
        // 이벤트 없이 오래 머물러도 열었던 자리를 잊지 않는다.
        SystemClock.sleep(3_000)
        tap("open_dm_reel")
        waitUntil("대화") { isOn("open_dm_reel") }
    }

    @Test
    fun 스토리와_대화는_그대로_둔다() {
        launch()
        tap("open_story")
        waitUntil("스토리") { find("reel_viewer_root") != null }
        SystemClock.sleep(SETTLED)
        assertNotNull(find("reel_viewer_root"))
        launch()
        tap("direct_tab")
        tap("open_thread")
        waitUntil("대화") { find("open_dm_reel") != null }
        SystemClock.sleep(SETTLED)
        assertNotNull(find("open_dm_reel"))
    }

    @Test
    fun 동의_전과_꺼_둔_앱과_열린_동안에는_막지_않는다() {
        val quiet = listOf(
            { store.setConsent(Consent.UNANSWERED) },
            { store.setConsent(Consent.GIVEN); store.switch(Target.INSTAGRAM, false) },
            { store.switch(Target.INSTAGRAM, true); store.open(5) },
        )
        quiet.forEach { prepare ->
            prepare()
            launch()
            tap("clips_tab")
            SystemClock.sleep(SETTLED)
            assertTrue(isOnReels())
        }
        // 다시 막으면 새 이벤트가 없어도 보고 있던 화면을 바로 막는다.
        store.closeNow()
        waitUntil("피드") { isOn("open_feed_reel") }
    }

    @Test
    fun 돌려보내지_못하면_멈추고_실패를_남기며_떠났다_오면_다시_막는다() {
        launch("--es start clips --ez stubborn true")
        waitUntil("실패 기록", 8_000) { store.saved.value.last?.returned == false }
        SystemClock.sleep(SETTLED)
        assertTrue(isOnReels())
        shell("input keyevent KEYCODE_HOME")
        SystemClock.sleep(3_000)
        launch("--es start clips")
        waitUntil("피드") { isOn("open_feed_reel") }
        waitUntil("성공 기록") { store.saved.value.last?.returned == true }
    }

    @Test
    fun 메시지의_릴스는_어떻게_열려도_바로_막는다() {
        val ways = listOf("", "--ez modal true", "--ei slideMs 500", "--ez modal true --ei slideMs 500", "--ei loadMs 2000", "--ez modal true --ei loadMs 2000", "--ei blinkMs 300")
        val waits = ways.associateWith { way -> List(3) { curtainDelay(way) } }
        Log.i("Shortstop", "막이 내려오기까지 $waits")
        assertTrue("$waits", waits.values.flatten().max() < 1_200)
    }

    private fun curtainDelay(way: String): Long {
        launch(way)
        tap("direct_tab")
        tap("open_thread")
        waitUntil("대화") { find("open_dm_reel") != null }
        SystemClock.sleep(1_000)
        val from = SystemClock.uptimeMillis()
        find("open_dm_reel")!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        // 끝내 막지 않으면 가장 긴 값으로 남겨 어느 길이 늦는지 한 번에 보인다.
        while (!hasCurtain() && SystemClock.uptimeMillis() - from < NEVER) SystemClock.sleep(20)
        val delay = SystemClock.uptimeMillis() - from
        if (delay < NEVER) waitUntil("대화") { !hasCurtain() && isOn("open_dm_reel") }
        return delay
    }

    @Test
    fun 눌러서_걷은_막은_다시_내려오지_않는다() {
        launch()
        tap("direct_tab")
        tap("open_thread")
        tap("open_dm_reel")
        waitUntil("막") { hasCurtain() }
        waitUntil("막을 누름", 250) { curtain()?.root?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true }
        waitUntil("막이 걷힘", 800) { !hasCurtain() }
        repeat(12) {
            assertTrue("막이 다시 내려왔다", !hasCurtain())
            SystemClock.sleep(50)
        }
        waitUntil("대화") { isOn("open_dm_reel") }
    }

    private fun curtain() = automation.windows.find { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }

    private fun hasCurtain() = curtain() != null

    @Test
    fun 막은_뒤에_열고_돌아오면_릴스_소리가_난다() {
        launch()
        tap("clips_tab")
        waitUntil("피드") { !hasCurtain() && isOn("open_feed_reel") }
        openAndComeBack()
        assertSoundsIn("clips_tab")

        store.closeNow()
        curtainDelay("")
        openAndComeBack()
        assertSoundsIn("open_dm_reel")
    }

    private fun openAndComeBack() {
        waitUntil("조용함") { !isSounding() }
        store.open(5)
        shell("am start -W -n app.shortstop/.MainActivity")
        launch("--ez stay true")
    }

    private fun assertSoundsIn(button: String) {
        tap(button)
        if (!comesTrue(12_000) { isSounding() }) {
            throw AssertionError("소리가 나지 않는다: ${shell("dumpsys audio").lines().filter { INSTAGRAM in it || "u/pid" in it }}")
        }
        SystemClock.sleep(SETTLED)
        assertTrue(isOnReels() && isSounding() && !hasCurtain())
    }

    /** 흉내 앱의 플레이어가 돌고 있고 시스템이 음소거하지 않았는가. 스피커로 나오는 소리까지 재지는 않는다. */
    private fun isSounding(): Boolean {
        val uid = appContext.packageManager.getPackageUid(INSTAGRAM, 0)
        return shell("dumpsys audio").lines().any {
            "u/pid:$uid/" in it && "state:started" in it && !Regex("mutedState:(?!none)").containsMatchIn(it)
        }
    }

    private fun launch(extras: String = "") {
        shell("am start -n $INSTAGRAM/fixture.FakeInstagram $extras")
        waitUntil("fixture") { find("swipeable_tab_view_pager") != null }
        SystemClock.sleep(300)
    }

    /**
     * 홈 화면으로 나가 서비스가 흉내 앱을 더 읽지 않을 때까지 기다린다. 읽히는 중인 앱을 종료하면 시스템이 답을 5초
     * 기다리고, 0.1초 안에 되돌아오면 앱이 초점을 잃은 줄도 모른다. 둘 다 사람이 쓸 때는 없는 일이다.
     */
    private fun leave(quiet: Long = SETTLED) {
        shell("input keyevent KEYCODE_HOME")
        waitUntil("홈 화면") { find("swipeable_tab_view_pager") == null }
        SystemClock.sleep(quiet)
    }

    private fun isOnReels() = find("open_feed_reel") == null && find("clips_video_container") != null

    /** 그 버튼이 있고, 막이 걷힌 뒤에도 남아 있는가. */
    private fun isOn(id: String) = find(id) != null && !isOnReels()

    private fun find(id: String): AccessibilityNodeInfo? =
        automation.rootInActiveWindow?.findAccessibilityNodeInfosByViewId("$INSTAGRAM:id/$id")?.firstOrNull { it.isVisibleToUser }

    private fun tap(id: String) {
        waitUntil(id) { find(id) != null }
        find(id)!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        SystemClock.sleep(200)
    }

    private fun waitUntil(what: String, timeout: Long = 5_000, condition: () -> Boolean) {
        if (!comesTrue(timeout, condition)) throw AssertionError("시간 안에 오지 않았다: $what")
    }

    private fun comesTrue(timeout: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + timeout
        while (SystemClock.uptimeMillis() < end) {
            if (condition()) return true
            SystemClock.sleep(50)
        }
        return false
    }

    private fun shell(command: String): String =
        ParcelFileDescriptor.AutoCloseInputStream(automation.executeShellCommand(command)).bufferedReader().use { it.readText() }

    private companion object {
        const val INSTAGRAM = "com.instagram.android"
        const val SETTLED = 1_200L
        const val NEVER = 4_000L
    }
}
