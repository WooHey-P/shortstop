package app.shortstop.core

/** 게시물 자리에 덮을 곳. [offersStories]는 스토리 줄이 밀려 올라가 덮개가 되돌아갈 길을 줘야 한다는 뜻이다. */
data class CoverPlan(val block: Block, val area: Box, val offersStories: Boolean)

/** Instagram 창보다 위에 있는 창 하나. */
data class Above(val box: Box, val isApp: Boolean)

/** Instagram의 탐색과 홈 피드에서 덮을 자리를 정한다. 확신할 수 없으면 null이다(설계서 14.1). */
class Coverer {
    /** 스토리 줄의 id가 이 기기에서 통하는가. 통하는데 안 보이면 밀려 올라간 것이다. */
    private var knowsStories = false

    /** `스토리 보기`를 누른 때. 스토리가 나오거나 홈을 확실히 떠나면 null이 된다. */
    private var askedStoriesAt: Long? = null

    fun onStoriesAsked(now: Long) {
        askedStoriesAt = now
    }

    fun plan(now: Long, screen: Screen, blocks: Set<Block>): CoverPlan? {
        val found = find(screen, blocks)
        val asked = askedStoriesAt
        // 못 알아본 것은 떠난 증거가 아니다. 스크롤하는 동안 잠깐씩 알아보지 못한다.
        if (asked != null && (found?.storiesAreAway == false || isElsewhere(screen))) askedStoriesAt = null
        // 돌아갈 길이 듣지 않으면 게시물보다 스토리가 먼저다.
        if (found?.storiesAreAway == true && asked != null && now - asked >= STORIES_WAIT_MS) return null
        return found?.plan
    }

    private fun isElsewhere(screen: Screen) = screen.first(CoverIds.EXPLORE_BAR) != null ||
        screen.first(CoverIds.FEED_TAB)?.isTabSelected == false ||
        CoverIds.NOT_HERE.any { screen.first(it) != null }

    private class Found(val plan: CoverPlan, val storiesAreAway: Boolean)

    private fun find(screen: Screen, blocks: Set<Block>): Found? {
        val exploreBar = screen.first(CoverIds.EXPLORE_BAR)
        val block = if (exploreBar != null) Block.EXPLORE else Block.FEED
        if (block !in blocks) return null
        val homeTab = screen.first(CoverIds.FEED_TAB)
        val menuTop = menuTop(screen, homeTab) ?: return null
        if (CoverIds.NOT_HERE.any { screen.first(it) != null }) return null
        val top = if (exploreBar != null) Top(exploreBar.bounds.bottom) else feedTop(screen, homeTab) ?: return null
        val area = screen.bounds.copy(top = top.y, bottom = menuTop)
        if (area.height <= 0 || detect(screen) != null) return null
        return Found(CoverPlan(block, area, top.offersStories), top.storiesAreAway)
    }

    private fun menuTop(screen: Screen, homeTab: ScreenNode?): Int? {
        val top = (screen.first(CoverIds.TAB_BAR) ?: homeTab ?: screen.first(CoverIds.PROFILE_TAB))?.bounds?.top ?: return null
        return top.takeIf { it * 2 > screen.bounds.top + screen.bounds.bottom }
    }

    private class Top(val y: Int, val offersStories: Boolean = false, val storiesAreAway: Boolean = offersStories)

    private fun feedTop(screen: Screen, homeTab: ScreenNode?): Top? {
        val contentTop = screen.first(CoverIds.CONTENT)?.bounds?.top ?: return null
        val stories = storiesIn(screen)
        if (stories != null) {
            knowsStories = true
            return if (stories.top > contentTop) Top(stories.bottom) else Top(contentTop, offersStories = true)
        }
        if (homeTab?.isTabSelected != true) return null
        val barBottom = (screen.first(CoverIds.HOME_BAR) ?: screen.first(CoverIds.LOGO))?.bounds?.bottom
        val firstPost = CoverIds.POST.flatMap { screen.shown(it) }.minOfOrNull { it.bounds.top }
        val underBar = barBottom ?: contentTop
        return when {
            // 탭의 선택 표시는 다른 화면에서도 남아 있을 때가 있어 피드의 것이 함께 보여야 믿는다.
            barBottom == null && firstPost == null -> null
            knowsStories -> Top(underBar, offersStories = true)
            firstPost == null -> null
            // 첫 게시물 위에 자리가 있으면 그것이 이름이 바뀐 스토리 줄일 수 있다.
            else -> Top(maxOf(firstPost, underBar), offersStories = true, storiesAreAway = firstPost <= underBar)
        }
    }

    private fun storiesIn(screen: Screen): Box? {
        val known = CoverIds.STORIES.firstNotNullOfOrNull { screen.first(it) }?.bounds
        if (known != null) return known.takeIf { it.width * 4 > screen.bounds.width * 3 }
        val logo = screen.first(CoverIds.LOGO)?.bounds ?: return null
        return screen.first(CoverIds.VAGUE_STORIES)?.bounds?.takeIf { it.top - logo.bottom in 0..logo.height }
    }

    companion object {
        const val STORIES_WAIT_MS = 1_500L
    }
}

/**
 * 접근성 창은 알림창과 키보드보다 위에 그려지므로 겹친 만큼 비켜선다. 앱 창(다이얼로그, PiP)이 겹치면
 * 덮지 않는다.
 */
fun CoverPlan.awayFrom(windows: List<Above>): CoverPlan? {
    val inWay = windows.filter { it.box.overlaps(area) }
    if (inWay.any { it.isApp }) return null
    val left = inWay.fold(area as Box?) { rest, above -> rest?.awayFrom(above.box) } ?: return null
    return copy(area = left)
}

private fun Box.overlaps(other: Box) = left < other.right && other.left < right && top < other.bottom && other.top < bottom

/** [other]와 겹치지 않는 네 쪽 가운데 가장 넓은 것. */
private fun Box.awayFrom(other: Box): Box? {
    if (!overlaps(other)) return this
    return listOf(copy(bottom = other.top), copy(top = other.bottom), copy(right = other.left), copy(left = other.right))
        .filter { it.width > 0 && it.height > 0 }
        .maxByOrNull { it.width.toLong() * it.height }
}

private fun Screen.shown(id: String) = find(id).filter { it.isVisible && it.bounds.width > 0 && it.bounds.height > 0 && it.bounds.overlaps(bounds) }

private fun Screen.first(id: String) = shown(id).firstOrNull()

/** 어떤 버전은 탭이 아니라 안쪽 아이콘에만 선택을 표시한다. */
private val ScreenNode.isTabSelected get() = isSelected || children.any { it.isSelected }
