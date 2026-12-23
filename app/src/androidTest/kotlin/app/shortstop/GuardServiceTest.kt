package app.shortstop

import android.accessibilityservice.AccessibilityServiceInfo
import android.app.UiAutomation
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.Rect
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.util.Log
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import androidx.test.platform.app.InstrumentationRegistry
import app.shortstop.core.Block
import app.shortstop.core.Consent
import app.shortstop.core.Target
import app.shortstop.guard.GuardService
import java.io.File
import kotlin.concurrent.thread
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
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
        shell("appops set $INSTAGRAM SYSTEM_ALERT_WINDOW allow")
        automation.serviceInfo = automation.serviceInfo.apply { flags = flags or AccessibilityServiceInfo.FLAG_REPORT_VIEW_IDS or AccessibilityServiceInfo.FLAG_RETRIEVE_INTERACTIVE_WINDOWS }
        store.setConsent(Consent.GIVEN)
        Block.entries.forEach { store.switch(it, it in Block.DEFAULT) }
        store.closeNow()
        servicesBefore = shell("settings get secure enabled_accessibility_services").trim()
        // 이미 켜져 있으면 같은 값을 다시 써도 시스템이 연결하지 않는다.
        shell("settings delete secure enabled_accessibility_services")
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
            { store.setConsent(Consent.GIVEN); store.switch(Block.REELS, false) },
            { store.switch(Block.REELS, true); store.open(5) },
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

    private fun overlays() = automation.windows.filter { it.type == AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY }

    private fun curtain() = overlays().find { it.title?.toString() !in setOf(R.string.cover_window, R.string.cover_part_window).map(appContext::getString) }

    /** 덮개의 자리. 없으면 null. */
    private fun cover(): Rect? = overlays().find { it.title?.toString() == appContext.getString(R.string.cover_window) }?.let(::boundsOf)

    private fun boundsOf(window: AccessibilityWindowInfo) = Rect().also(window::getBoundsInScreen)

    private fun boundsOf(id: String): Rect? = find(id)?.let { node -> Rect().also(node::getBoundsInScreen) }

    /** 앱이 열리는 동안에는 좌표가 밀려 있으므로 볼 때마다 새로 잰다. */
    private fun waitForCover(top: () -> Int?) {
        val fits = { cover()?.let { it.top == top() && it.bottom in listOf(boundsOf("tab_bar")?.top, boundsOf("feed_tab")?.top) } == true }
        if (!comesTrue(8_000, fits)) throw AssertionError("덮개 ${cover()}, 기대 ${top()}–${boundsOf("tab_bar")?.top}")
    }

    private val underSearch = { boundsOf("explore_action_bar")?.bottom }
    private val underStories = { boundsOf("reels_tray_container")?.bottom }
    private val wholeContent = { boundsOf("swipeable_tab_view_pager")?.top }

    private fun waitForNoCover(what: String, timeout: Long = 5_000) = waitUntil("$what 덮개 없음", timeout) { cover() == null }

    /** Android 10은 화면이 꺼진 동안 접근성 창 목록을 갱신하지 않는다. 그때는 시스템이 실제로 가진 창을 본다. */
    private fun hasCoverWindow() = appContext.getString(R.string.cover_window) in shell("dumpsys window windows")

    private fun assertStaysOffWhileAsleep(what: String) {
        waitUntil("$what 덮개 없음") { !hasCoverWindow() }
        repeat(8) {
            assertFalse(what, hasCoverWindow())
            SystemClock.sleep(100)
        }
    }

    /** 잠깐 사라졌다가 다시 뜨지 않는지도 본다. */
    private fun assertStaysUncovered(what: String) {
        waitForNoCover(what)
        repeat(15) {
            assertNull(what, cover())
            SystemClock.sleep(100)
        }
    }

    @Test
    fun 탐색은_썸네일만_덮고_검색과_다른_화면은_그대로_둔다() {
        launch("--es start explore")
        waitForCover(underSearch)
        tap("open_search")
        assertStaysUncovered("검색 입력")
        shell("input keyevent KEYCODE_BACK")
        if (find("search_edit_text") != null) shell("input keyevent KEYCODE_BACK")
        waitForCover(underSearch)
        listOf("profile_tab", "direct_tab", "feed_tab").forEach {
            tap(it)
            assertStaysUncovered(it)
        }
    }

    @Test
    fun 홈_피드는_스토리와_하단_메뉴_사이만_덮고_스토리와_메시지는_그대로_둔다() {
        store.switch(Block.FEED, true)
        listOf("", "--ez floating true").forEach { way ->
            launch(way)
            waitForCover(underStories)
            tap("open_story")
            assertStaysUncovered("스토리")
            shell("input keyevent KEYCODE_BACK")
            waitForCover(underStories)
            tap("direct_tab")
            assertStaysUncovered("메시지")
        }
    }

    /** 접근성 행동이 아니라 화면 좌표를 만진다. 덮개가 터치를 정말 받는지는 이렇게만 알 수 있다. */
    @Test
    fun 덮개를_손으로_밀거나_눌러도_게시물이_움직이거나_열리지_않는다() {
        store.switch(Block.FEED, true)
        launch()
        waitForCover(underStories)
        val before = boundsOf("reels_tray_container")
        shell("input swipe 500 1800 500 800 200")
        shell("input tap 500 ${boundsOf("open_feed_reel")!!.centerY()}")
        SystemClock.sleep(SETTLED)
        assertEquals(before, boundsOf("reels_tray_container"))
        assertFalse(isOnReels())
        // 스토리 줄에서 세로로 밀면 피드가 뒤에서 움직인다. 그래도 게시물은 가려져 있고 버튼으로 돌아온다.
        repeat(3) { shell("input swipe 900 ${before!!.centerY()} 900 200 300") }
        if (comesTrue(2_000) { boundsOf("reels_tray_container") != before }) {
            waitUntil("덮개") { cover()?.let { it.top <= (boundsOf("reels_tray_container") ?: it).bottom } == true }
            pressStories()
            waitForCover(underStories)
        }
        shell("am force-stop $INSTAGRAM")
        launch("--es start explore")
        waitForCover(underSearch)
        shell("input tap 500 1500")
        SystemClock.sleep(SETTLED)
        assertNotNull(find("explore_action_bar"))
        shell("input tap ${boundsOf("open_search")!!.centerX()} ${boundsOf("open_search")!!.centerY()}")
        assertStaysUncovered("검색 입력")
    }

    /** 오너의 실기기처럼 메뉴가 안쪽으로 떠 있고, 화면 양옆에 제스처용 시스템 창이 있다. */
    @Test
    fun 양끝과_떠_있는_메뉴_둘레까지_덮고_탭은_눌린다() {
        store.switch(Block.FEED, true)
        listOf("feed" to "reels_tray_container", "explore" to "explore_action_bar").forEach { (start, anchor) ->
            launch("--es start $start --ez floating true --ez edges true")
            waitUntil("$start 덮개") { cover() != null }
            assertNoPosts(start)
            val before = boundsOf(anchor)
            val (width, height) = appContext.resources.displayMetrics.run { widthPixels to boundsOf("tab_bar")!!.bottom }
            val menu = boundsOf("feed_tab")!!
            listOf(8 to height / 2, width - 8 to height / 2, 8 to menu.centerY(), width - 8 to menu.centerY(), width / 2 to menu.top - 12).forEach { (x, y) ->
                shell("input swipe $x $y $x ${y - 500} 200")
            }
            SystemClock.sleep(SETTLED)
            assertEquals(start, before, boundsOf(anchor))
            assertNoPosts("$start 가장자리를 민 뒤")
            touch("profile_tab")
            assertStaysUncovered("프로필")
            touch("feed_tab")
            waitForCover(underStories)
        }
    }

    @Test
    fun 넘겨서_메뉴와_위_막대가_움직여도_홈과_탐색에서는_계속_덮는다() {
        store.switch(Block.FEED, true)
        val menus = listOf("", "--es onScroll hide", "--es onScroll shrink", "--es onScroll hide --ez hideSelected true")
        listOf("--es start feed", "--es start explore --ez loose true").forEach { start ->
            menus.forEach { menu ->
                val way = "$start --ez floating true --ez edges true $menu"
                launch(way)
                waitUntil("$way 덮개") { cover() != null }
                repeat(3) {
                    find("scroller")!!.performAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD)
                    repeat(10) {
                        assertNotNull("$way 에서 걷혔다", cover())
                        SystemClock.sleep(50)
                    }
                }
                assertNoPosts(way)
            }
        }
    }

    /** 가장자리 창은 닿는 동안 화면만큼 커진다. 그것을 알림창처럼 비켜서면 손이 닿을 때마다 덮개가 걷힌다. */
    /** 창의 좌표가 맞아도 화면에는 틈이 있을 수 있다. 실제로 그려진 것에 게시물 색이 남았는지 본다. */
    private fun assertNoPosts(what: String) {
        if (!comesTrue(3_000) { postPixels(what) == 0 }) throw AssertionError("$what: 게시물이 ${postPixels(what)}픽셀 보인다")
    }

    private fun postPixels(what: String): Int {
        val shot = automation.takeScreenshot().copy(Bitmap.Config.ARGB_8888, false)
        File(appContext.externalCacheDir, "${what.replace(Regex("[^가-힣a-zA-Z]+"), "_")}.png").outputStream().use { shot.compress(Bitmap.CompressFormat.PNG, 100, it) }
        val pixels = IntArray(shot.width * shot.height).also { shot.getPixels(it, 0, shot.width, 0, 0, shot.width, shot.height) }
        return pixels.count { Color.blue(it) > 150 && Color.red(it) < 40 && Color.green(it) < 130 }
    }

    /** 접근성 행동이 아니라 그 자리를 실제로 만진다. */
    private fun touch(id: String) {
        val at = boundsOf(id)!!
        shell("input tap ${at.centerX()} ${at.centerY()}")
        SystemClock.sleep(200)
    }

    @Test
    fun 시트와_다이얼로그를_가리지_않고_닫히면_다시_덮는다() {
        store.switch(Block.FEED, true)
        launch()
        waitForCover(underStories)
        tap("open_sheet")
        assertStaysUncovered("시트")
        find("bottom_sheet_container")!!.performAction(AccessibilityNodeInfo.ACTION_CLICK)
        waitUntil("덮개") { cover() != null }
        tap("open_dialog")
        assertStaysUncovered("다이얼로그")
        shell("input keyevent KEYCODE_BACK")
        waitUntil("덮개") { cover() != null }
        shell("cmd statusbar expand-notifications")
        assertStaysUncovered("알림창")
        shell("cmd statusbar collapse")
        waitUntil("덮개") { cover() != null }
        shell("input keyevent KEYCODE_HOME")
        assertStaysUncovered("홈 화면")
    }

    @Test
    fun 스토리가_밀려_올라가면_다_덮고_버튼으로_돌아온다() {
        store.switch(Block.FEED, false)
        launch()
        waitForNoCover("꺼짐")
        store.switch(Block.FEED, true)
        waitUntil("덮개") { cover() != null }
        store.open(5)
        waitForNoCover("열림")
        scrollFeed()
        store.closeNow()
        waitForCover(wholeContent)
        pressStories()
        waitForCover(underStories)
    }

    @Test
    fun 스토리로_돌아가지_못하면_덮개가_물러난다() {
        store.switch(Block.FEED, true)
        launch("--ez deafHome true")
        waitUntil("덮개") { cover() != null }
        store.open(5)
        waitForNoCover("열림")
        scrollFeed()
        store.closeNow()
        waitUntil("덮개") { cover() != null }
        pressStories()
        waitForNoCover("돌아가지 못함", timeout = STALLED)
        assertStaysUncovered("돌아가지 못함")
        tap("search_tab")
        waitUntil("탐색 덮개") { cover() != null }
    }

    @Test
    fun 새_고지에_동의하지_않았거나_꺼_두면_덮지_않고_릴스만_꺼도_덮는다() {
        store.setConsent(Consent.DECLINED)
        launch("--es start explore")
        assertStaysUncovered("거절")
        store.setConsent(Consent.GIVEN)
        waitUntil("덮개") { cover() != null }
        store.switch(Block.REELS, false)
        waitUntil("덮개") { cover() != null }
        store.switch(Block.EXPLORE, false)
        assertStaysUncovered("탐색 끔")
    }

    @Test
    fun 화면이_꺼지면_걷고_켜지면_다시_덮는다() {
        launch("--es start explore")
        waitUntil("덮개") { cover() != null }
        assertTrue(hasCoverWindow())
        shell("input keyevent KEYCODE_SLEEP")
        assertStaysOffWhileAsleep("화면 꺼짐")
        // 잠긴 동안 설정이 바뀌어도 띄우지 않는다.
        store.switch(Block.FEED, true)
        assertStaysOffWhileAsleep("꺼진 채 설정 변경")
        shell("input keyevent KEYCODE_WAKEUP")
        shell("wm dismiss-keyguard")
        waitUntil("덮개") { hasCoverWindow() && cover() != null }
    }

    @Test
    fun 릴스_막이_걷히면_홈_덮개가_먼저_와_있다() {
        store.switch(Block.FEED, true)
        launch()
        waitUntil("덮개") { cover() != null }
        tap("clips_tab")
        waitUntil("막") { hasCurtain() }
        waitUntil("막이 걷힘") { !hasCurtain() }
        assertNotNull(cover())
        assertTrue(isOn("open_story"))
    }

    private fun scrollFeed() {
        repeat(3) { shell("input swipe 500 1500 500 500 150") }
        waitUntil("스토리가 밀려 올라감") { find("reels_tray_container") == null }
    }

    private fun pressStories() {
        val button = { overlays().firstNotNullOfOrNull { it.root?.findAccessibilityNodeInfosByText("스토리 보기")?.firstOrNull() } }
        waitUntil("스토리 보기", STALLED) { button() != null }
        assertTrue(button()!!.performAction(AccessibilityNodeInfo.ACTION_CLICK))
    }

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

        /** Android 10에서 테스트와 서비스가 함께 화면을 읽으면 드물게 5초 멈춘다. 앱만 돌 때는 보지 못했다(reviews/10). */
        const val STALLED = 10_000L
        const val NEVER = 4_000L
    }
}
