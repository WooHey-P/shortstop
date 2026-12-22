package app.shortstop.core

enum class Target(val packageName: String) {
    INSTAGRAM("com.instagram.android"),
    YOUTUBE("com.google.android.youtube"),
    ;

    companion object {
        fun of(packageName: CharSequence?): Target? = entries.find { it.packageName == packageName?.toString() }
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
 * YouTube 값은 20.10.41에서 직접 확인했다. Instagram 값은 공개 덤프에서 가져왔고
 * 실제 앱에서는 확인하지 못했다(docs/research.md).
 * Instagram의 `reel_viewer_*`는 릴스가 아니라 스토리이므로 넣지 않는다.
 */
data class Rule(val viewerIds: List<String>, val shortTab: Tab, val homeTab: Tab)

fun ruleFor(target: Target): Rule = when (target) {
    Target.INSTAGRAM -> Rule(
        viewerIds = listOf("clips_viewer_view_pager", "clips_viewer_container"),
        shortTab = Tab.ById("clips_tab"),
        homeTab = Tab.ById("feed_tab"),
    )

    Target.YOUTUBE -> Rule(
        viewerIds = listOf("reel_recycler", "reel_watch_fragment_root", "reel_player_page_container"),
        shortTab = Tab.Labeled(barId = "pivot_bar", label = "Shorts"),
        homeTab = Tab.FirstIn(barId = "pivot_bar"),
    )
}
