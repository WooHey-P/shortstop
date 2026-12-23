package app.shortstop.core

enum class Target(val packageName: String) {
    INSTAGRAM("com.instagram.android"),
    YOUTUBE("com.google.android.youtube"),
    ;

    companion object {
        fun of(packageName: CharSequence?): Target? = entries.find { it.packageName == packageName?.toString() }
    }
}

/** 따로 켜고 끄는 것 하나. 릴스와 쇼츠는 돌려보내고, 탐색과 홈 피드는 게시물 자리를 덮는다. */
enum class Block(val target: Target, val isCover: Boolean) {
    REELS(Target.INSTAGRAM, isCover = false),
    EXPLORE(Target.INSTAGRAM, isCover = true),
    FEED(Target.INSTAGRAM, isCover = true),
    SHORTS(Target.YOUTUBE, isCover = false),
    ;

    companion object {
        /** 홈 피드는 원하는 사람만 켠다. */
        val DEFAULT = setOf(REELS, EXPLORE, SHORTS)
    }
}

/** 하단 탭 하나를 찾는 방법. */
sealed interface Tab {
    data class ById(val id: String) : Tab

    data class Labeled(val barId: String, val label: String) : Tab

    data class FirstIn(val barId: String) : Tab
}

/**
 * 앱 업데이트로 깨지면 이 파일만 고친다.
 *
 * YouTube 값은 20.10.41에서 직접 확인했다. Instagram 값은 공개 덤프에서 가져왔다. 실기기에서 릴스가
 * 막히는 것은 확인했지만 어느 id로 막혔는지는 모른다(docs/research.md).
 * Instagram의 `reel_viewer_*`는 릴스가 아니라 스토리이므로 넣지 않는다.
 */
data class Rule(val viewerIds: List<String>, val shortTab: Tab, val homeTab: Tab)

fun ruleFor(target: Target): Rule = when (target) {
    Target.INSTAGRAM -> Rule(
        // 뿌리(root_clips_layout)는 영상 목록보다 먼저 붙을 수 있다. 목록만 보면 불러오는 동안 막지 못한다.
        viewerIds = listOf("root_clips_layout", "clips_viewer_view_pager", "clips_viewer_container"),
        shortTab = Tab.ById("clips_tab"),
        homeTab = Tab.ById("feed_tab"),
    )

    Target.YOUTUBE -> Rule(
        viewerIds = listOf("reel_recycler", "reel_watch_fragment_root", "reel_player_page_container"),
        shortTab = Tab.Labeled(barId = "pivot_bar", label = "Shorts"),
        homeTab = Tab.FirstIn(barId = "pivot_bar"),
    )
}

/** Instagram의 홈과 탐색에서 덮을 자리를 정하는 id. 근거는 docs/research.md 6장. */
internal object CoverIds {
    const val EXPLORE_BAR = "explore_action_bar"

    const val TAB_BAR = "tab_bar"
    const val FEED_TAB = "feed_tab"
    const val PROFILE_TAB = "profile_tab"
    const val SEARCH_TAB = "search_tab"
    val OTHER_TABS = listOf("clips_tab", "direct_tab", PROFILE_TAB)

    /** 탐색의 썸네일 한 줄. 해시태그와 검색 결과에도 있다. */
    const val GRID = "grid_card_layout_container"

    /** 이것이 보이면 홈이나 탐색 위에 시트가 떠 있거나 거기서 들어간 다른 화면이다. */
    val NOT_HERE = listOf("bottom_sheet_container", "action_bar_title")

    /** 탐색의 위 막대 없이 이것이 보이면 검색, 스토리, 메시지로 떠난 것이다. */
    val LEFT = listOf("action_bar_search_edit_text", "row_search_edit_text", "search_edit_text", "reel_viewer_root", "reel_viewer_media_container", "inbox_refreshable_thread_list_recyclerview")

    const val CONTENT = "swipeable_tab_view_pager"
    val STORIES = listOf("reels_tray_container", "overlay_stories_tray_container")

    /** 어떤 버전의 스토리 줄. 다른 목록에도 쓰는 이름이라 [LOGO] 바로 아래에 있을 때만 믿는다. */
    const val VAGUE_STORIES = "recycler_view_container_id"
    const val LOGO = "title_logo"
    const val HOME_BAR = "main_feed_action_bar"

    val POST = listOf("row_feed_profile_header", "row_feed_view_group_buttons", "media_group", "carousel_media_group", "video_container")
}
