package app.shortstop.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

private val FULL = Box(0, 0, 1080, 2400)
private val TAB = Box(0, 2227, 216, 2353)

data class FakeNode(
    override val bounds: Box = FULL,
    override val label: String? = null,
    override val isSelected: Boolean = false,
    override val isVisible: Boolean = true,
    override val isClickable: Boolean = false,
    private val kids: List<ScreenNode> = emptyList(),
) : ScreenNode {
    override val children get() = kids.asSequence()
}

class FakeScreen(
    override val target: Target,
    private val nodes: Map<String, List<ScreenNode>>,
    override val bounds: Box = FULL,
) : Screen {
    override fun find(id: String) = nodes[id].orEmpty()
}

class DetectorTest {
    private fun instagram(vararg nodes: Pair<String, ScreenNode>, bounds: Box = FULL) =
        FakeScreen(Target.INSTAGRAM, nodes.groupBy({ it.first }, { it.second }), bounds)

    private fun youtubeBar(selected: String) = "pivot_bar" to listOf(
        FakeNode(
            bounds = Box(0, 2227, 1080, 2353),
            kids = listOf(
                FakeNode(
                    kids = listOf("홈", "Shorts", "구독", "내 페이지").map {
                        FakeNode(TAB, label = it, isSelected = it == selected, isClickable = true)
                    },
                ),
            ),
        ),
    )

    @Test
    fun `YouTube Shorts 탭을 알아보고 첫 탭으로 돌려보낼 수 있다`() {
        val screen = FakeScreen(Target.YOUTUBE, mapOf("reel_recycler" to listOf(FakeNode()), youtubeBar("Shorts")))
        val sighting = detect(screen)
        assertTrue(sighting!!.inShortTab)
        assertEquals("홈", sighting.homeTab?.label)
    }

    @Test
    fun `뷰어 id가 바뀌어도 숏폼 탭이 선택되어 있으면 알아본다`() {
        assertNotNull(detect(FakeScreen(Target.YOUTUBE, mapOf(youtubeBar("Shorts")))))
        assertNotNull(detect(instagram("clips_tab" to FakeNode(TAB, isSelected = true))))
    }

    @Test
    fun `YouTube 홈과 일반 영상은 막지 않는다`() {
        assertNull(detect(FakeScreen(Target.YOUTUBE, mapOf(youtubeBar("홈"), "reel_time_bar" to listOf(FakeNode())))))
        assertNull(detect(FakeScreen(Target.YOUTUBE, mapOf("watch_player" to listOf(FakeNode()), "watch_panel" to listOf(FakeNode())))))
    }

    @Test
    fun `Instagram 릴스 뷰어는 탭이 없어도 알아본다`() {
        val sighting = detect(instagram("clips_viewer_view_pager" to FakeNode()))
        assertFalse(sighting!!.inShortTab)
        assertNull(sighting.homeTab)
    }

    @Test
    fun `옆에 붙어 있는 폭 0이거나 화면 밖인 뷰어는 무시한다`() {
        val feedTab = "feed_tab" to FakeNode(TAB, isSelected = true)
        val offscreen = listOf(Box(0, 126, 0, 2227), Box(1080, 126, 2160, 2227), Box(900, 126, 1980, 2227))
        offscreen.forEach { assertNull(detect(instagram(feedTab, "clips_viewer_view_pager" to FakeNode(it)))) }
        assertNull(detect(instagram(feedTab, "clips_viewer_view_pager" to FakeNode(isVisible = false))))
    }

    @Test
    fun `스토리와 DM과 피드는 막지 않는다`() {
        assertNull(detect(instagram("reel_viewer_root" to FakeNode(), "reel_viewer_media_container" to FakeNode())))
        assertNull(detect(instagram("direct_tab" to FakeNode(TAB, isSelected = true), "clips_tab" to FakeNode(TAB))))
        assertNull(detect(instagram("video_container" to FakeNode(), "clips_tab" to FakeNode(TAB))))
    }

    @Test
    fun `분할 화면에서는 기기가 아니라 창을 기준으로 잰다`() {
        val half = Box(0, 1210, 1080, 2400)
        assertNotNull(detect(instagram("clips_viewer_view_pager" to FakeNode(half), bounds = half)))
        assertNull(detect(instagram("clips_viewer_view_pager" to FakeNode(Box(0, 0, 1080, 1190)), bounds = half)))
    }

    @Test
    fun `뷰어 id는 각각 혼자서도 알아본다`() {
        Target.entries.forEach { target ->
            ruleFor(target).viewerIds.forEach { id ->
                assertNotNull("$target $id", detect(FakeScreen(target, mapOf(id to listOf(FakeNode())))))
            }
        }
        assertEquals(
            setOf("root_clips_layout", "clips_viewer_view_pager", "clips_viewer_container", "reel_recycler", "reel_watch_fragment_root", "reel_player_page_container"),
            Target.entries.flatMap { ruleFor(it).viewerIds }.toSet(),
        )
    }

    @Test
    fun `가로와 세로가 모두 절반을 넘어야 한다`() {
        val window = Box(0, 0, 100, 100)
        assertFalse(Box(0, 0, 50, 100).fills(window))
        assertFalse(Box(0, 0, 100, 50).fills(window))
        assertTrue(Box(0, 0, 51, 51).fills(window))
        assertFalse(Box(-60, 0, 40, 100).fills(window))
    }
}
