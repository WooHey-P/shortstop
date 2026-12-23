package app.shortstop.core

import app.shortstop.core.Block.EXPLORE
import app.shortstop.core.Block.FEED
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * id와 위치는 공개된 Instagram 화면 덤프에서 옮겼다. 앞의 것들은 Mahmoud-Alshinawy/Hush의
 * `app/src/test/resources/screens/instagram/`, 떠 있는 메뉴는 SysAdminDoc/HushGram의 `scripts/test-walk-plan.ps1`.
 */
class CoverTest {
    private val phone = Box(0, 0, 1080, 2412)
    private val both = setOf(EXPLORE, FEED)
    private val coverer = Coverer()
    private var now = 0L

    private val pager = "swipeable_tab_view_pager" to node(0, 114, 1080, 2154)
    private val menu = arrayOf(
        "tab_bar" to node(0, 2154, 1080, 2298),
        "feed_tab" to node(0, 2154, 216, 2298),
        "profile_tab" to node(864, 2154, 1080, 2298),
    )
    private val menuAtHome = arrayOf(menu[0], "feed_tab" to node(0, 2154, 216, 2298, selected = true), menu[2])
    private val exploreBar = "explore_action_bar" to node(0, 114, 1080, 282)
    private val homeBar = arrayOf("main_feed_action_bar" to node(0, 114, 1080, 282), "title_logo" to node(365, 136, 714, 259))
    private val stories = "reels_tray_container" to node(0, 282, 1080, 635)
    private val post = "row_feed_profile_header" to node(0, 635, 1080, 791)
    private val postAtTop = "media_group" to node(0, 114, 1080, 1500)

    private val explore = screen(pager, exploreBar, *menu)
    private val homeTop = screen(pager, *homeBar, stories, post, *menuAtHome)
    private val homeScrolled = screen(pager, postAtTop, *menuAtHome)

    private fun node(left: Int, top: Int, right: Int, bottom: Int, selected: Boolean = false, visible: Boolean = true, kids: List<ScreenNode> = emptyList()) =
        FakeNode(Box(left, top, right, bottom), isSelected = selected, isVisible = visible, kids = kids)

    private fun screen(vararg nodes: Pair<String, ScreenNode>, bounds: Box = phone) =
        FakeScreen(Target.INSTAGRAM, nodes.groupBy({ it.first }, { it.second }), bounds)

    private fun plan(screen: Screen, blocks: Set<Block> = both) = coverer.plan(now, screen, blocks)

    private fun cover(block: Block, top: Int, bottom: Int = 2154, button: Boolean = false) =
        CoverPlan(block, Box(0, top, 1080, bottom), button)

    @Test
    fun `탐색은 검색창 아래부터 하단 메뉴 위까지 덮는다`() {
        assertEquals(cover(EXPLORE, 282), plan(explore))
        // 탐색인데 홈 탭이 선택되어 있다고 나오는 덤프가 있다.
        assertEquals(cover(EXPLORE, 282), plan(screen(pager, exploreBar, *menuAtHome)))
    }

    @Test
    fun `홈은 스토리 줄 아래부터 하단 메뉴 위까지 덮는다`() {
        assertEquals(cover(FEED, 635), plan(homeTop))
        val overlay = "overlay_stories_tray_container" to node(0, 282, 1080, 635)
        assertEquals(cover(FEED, 635), plan(screen(pager, *homeBar, overlay, postAtTop, *menuAtHome)))
        val vague = "recycler_view_container_id" to node(0, 282, 1080, 652)
        assertEquals(cover(FEED, 652), plan(screen(pager, *homeBar, vague, *menuAtHome)))
    }

    @Test
    fun `떠 있는 하단 메뉴는 덮지 않는다`() {
        val floating = arrayOf(
            "tab_bar" to node(0, 2047, 1080, 2340),
            "feed_tab" to node(56, 2070, 249, 2205, selected = true),
        )
        assertEquals(cover(FEED, 635, bottom = 2047), plan(screen(pager, *homeBar, stories, *floating)))
        assertEquals(cover(EXPLORE, 282, bottom = 2070), plan(screen(pager, exploreBar, floating[1])))
    }

    @Test
    fun `켠 것만 덮는다`() {
        assertNull(plan(explore, setOf(FEED)))
        assertNull(plan(homeTop, setOf(EXPLORE)))
        assertNull(plan(homeTop, setOf(Block.REELS)))
        assertEquals(cover(EXPLORE, 282), plan(explore, setOf(EXPLORE)))
    }

    @Test
    fun `스토리, 메시지, 검색, 프로필, 시트, 릴스에는 덮지 않는다`() {
        val sheet = "bottom_sheet_container" to node(0, 988, 1080, 2298)
        val title = "action_bar_title" to node(376, 114, 698, 282)
        val screens = mapOf(
            "스토리" to screen("swipeable_tab_view_pager" to node(0, 114, 1080, 2298), "reel_viewer_root" to node(0, 114, 1080, 2298)),
            "메시지 목록" to screen(pager, *menu),
            "대화" to screen(),
            "검색 입력" to screen("swipeable_tab_view_pager" to node(0, 114, 1080, 2298)),
            "프로필" to screen(pager, title, menu[0], menu[1], "profile_tab" to node(864, 2154, 1080, 2298, selected = true)),
            "탭 표시가 남은 프로필" to screen(pager, title, postAtTop, *menuAtHome),
            "홈 위의 시트" to screen(pager, *homeBar, stories, post, sheet, *menuAtHome),
            "탐색 위의 시트" to screen(pager, exploreBar, sheet, *menu),
            "릴스 탭" to screen(pager, "root_clips_layout" to node(0, 114, 1080, 2154), *menuAtHome, postAtTop),
            "옆 탭에 붙어 있는 탐색" to screen(pager, "explore_action_bar" to node(0, 114, 1080, 282, visible = false), *menu),
            "화면 밖의 탐색" to screen(pager, "explore_action_bar" to node(1080, 114, 2160, 282), *menu),
            "홈 탭만 선택된 모르는 화면" to screen(pager, *menuAtHome),
            "메뉴가 위에 있는 화면" to screen(pager, exploreBar, "tab_bar" to node(0, 0, 1080, 114)),
        )
        screens.forEach { (name, screen) -> assertNull(name, plan(screen)) }
    }

    @Test
    fun `스토리 줄이 밀려 올라가면 다 덮고 돌아가는 버튼을 준다`() {
        plan(homeTop)
        assertEquals(cover(FEED, 114, button = true), plan(homeScrolled))
        assertEquals(cover(FEED, 282, button = true), plan(screen(pager, *homeBar, postAtTop, *menuAtHome)))
        val clipped = "reels_tray_container" to node(0, 114, 1080, 300)
        assertEquals(cover(FEED, 114, button = true), plan(screen(pager, clipped, post, *menuAtHome)))
    }

    @Test
    fun `스토리 줄을 본 적이 없으면 첫 게시물 위에 있는 것을 남긴다`() {
        assertEquals(cover(FEED, 635, button = true), plan(screen(pager, *homeBar, post, *menuAtHome)))
        assertNull(plan(screen(pager, *homeBar, *menuAtHome)))
    }

    @Test
    fun `선택 표시가 탭 안의 아이콘에만 있어도 홈을 알아본다`() {
        val icon = "feed_tab" to node(0, 2154, 216, 2298, kids = listOf(FakeNode(isSelected = true)))
        assertEquals(cover(FEED, 635, button = true), plan(screen(pager, *homeBar, post, menu[0], icon)))
        assertNull(plan(screen(pager, *homeBar, post, *menu)))
    }

    @Test
    fun `스토리로 돌아가지 못하면 덮개를 걷고 스토리가 보이거나 홈을 떠나면 다시 덮는다`() {
        listOf(homeTop, explore, screen(pager, *menu)).forEach { wayOut ->
            plan(homeTop)
            coverer.onStoriesAsked(now)
            plan(screen())
            now += Coverer.STORIES_WAIT_MS - 1
            assertEquals(cover(FEED, 114, button = true), plan(homeScrolled))
            now += 1
            assertNull(plan(homeScrolled))
            // 스크롤하는 동안 피드를 잠깐 못 알아봐도 약속이 풀리지 않는다.
            plan(screen(pager, *menuAtHome))
            plan(screen())
            now += 60_000
            assertNull(plan(homeScrolled))
            plan(wayOut)
            assertEquals(cover(FEED, 114, button = true), plan(homeScrolled))
        }
    }

    @Test
    fun `스토리로 돌아가면 덮개가 그대로 있다`() {
        val top = screen(pager, *homeBar, post, *menuAtHome)
        // 스토리 줄의 id를 모르는 버전에서도 첫 게시물 위에 자리가 생기면 돌아간 것이다.
        plan(homeScrolled)
        coverer.onStoriesAsked(now)
        now += 100
        plan(top)
        now += 10_000
        assertEquals(cover(FEED, 635, button = true), plan(top))
        assertEquals(cover(FEED, 114, button = true), plan(homeScrolled))
    }

    @Test
    fun `분할 화면에서는 그 창 안에서만 덮는다`() {
        val half = Box(0, 1200, 1080, 2412)
        val screen = screen("explore_action_bar" to node(0, 1230, 1080, 1398), "tab_bar" to node(0, 2154, 1080, 2298), bounds = half)
        assertEquals(cover(EXPLORE, 1398), plan(screen))
    }

    @Test
    fun `겹치는 시스템 창에서는 넓은 쪽만 남기고 앱 창에서는 걷는다`() {
        val plan = cover(EXPLORE, 282)
        fun away(vararg above: Above) = plan.awayFrom(above.toList())
        fun system(left: Int, top: Int, right: Int, bottom: Int) = Above(Box(left, top, right, bottom), isApp = false)
        assertEquals(plan, away(system(0, 0, 1080, 114), system(0, 2298, 1080, 2412)))
        assertEquals("키보드", cover(EXPLORE, 282, bottom = 1500), away(system(0, 1500, 1080, 2412)))
        assertEquals("알림 하나", cover(EXPLORE, 400), away(system(0, 100, 1080, 400)))
        assertEquals("음량 조절", CoverPlan(EXPLORE, Box(0, 282, 960, 2154), false), away(system(960, 700, 1080, 1400)))
        assertEquals("키보드와 음량", CoverPlan(EXPLORE, Box(0, 282, 960, 1500), false), away(system(0, 1500, 1080, 2412), system(960, 700, 1080, 1400)))
        assertNull("알림창", away(system(0, 0, 1080, 2412)))
        assertNull("다이얼로그", away(Above(Box(100, 800, 980, 1600), isApp = true)))
        assertEquals("겹치지 않는 앱 창", plan, away(Above(Box(0, 0, 1080, 200), isApp = true)))
    }
}
