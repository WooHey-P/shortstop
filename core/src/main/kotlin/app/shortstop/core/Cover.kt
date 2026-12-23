package app.shortstop.core

/**
 * 게시물 자리에 덮을 곳. [offersStories]는 덮개가 스토리로 되돌아갈 길을 줘야 한다는 뜻이다.
 *
 * 하단 메뉴가 떠 있으면 그 둘레로도 게시물이 보인다. 그때 [floor]는 [area]보다 아래인 창의 바닥이고, 그 사이에서
 * [menu]만 남긴다. [highest]는 넘기는 동안 덮개가 올라갈 곳이다.
 */
data class CoverPlan(val block: Block, val area: Box, val offersStories: Boolean, val menu: Box? = null, val floor: Int = area.bottom, val highest: Int = area.top, val isMoving: Boolean = false) {
    /** 위 막대와 스토리 줄과 메뉴를 따라가면 늘 한발 늦어 게시물이 드러난다. 넘기는 동안에는 남김없이 가린다. */
    fun whileMoving() = copy(area = area.copy(top = minOf(area.top, highest)), isMoving = true)
}

/** 실제로 놓을 창들. [frame]은 [menu] 자리만 뚫고 그리기만 하며 터치는 [blocked]가 막는다. 넘기는 동안에는 뚫지 않는다. */
data class CoverLayout(val block: Block, val area: Box, val offersStories: Boolean, val menu: Box?, val frame: Box?, val blocked: List<Box>)

/** Instagram 창보다 위에 있는 창 하나. */
data class Above(val box: Box, val isApp: Boolean, val isFocused: Boolean = false)

/** Instagram의 탐색과 홈 피드에서 덮을 자리를 정한다. 확신할 수 없으면 null이다(설계서 14.1). */
class Coverer {
    /** 스토리 줄의 id가 이 기기에서 통하는가. 통하는데 안 보이면 밀려 올라간 것이다. */
    private var knowsStories = false

    /** `스토리 보기`를 누른 때. 스토리가 나오거나 홈을 확실히 떠나면 null이 된다. */
    private var askedStoriesAt: Long? = null

    /** 마지막으로 알아본 곳. 넘기는 동안 알아볼 단서가 하나씩 사라져도 떠난 증거가 없으면 그곳이다. */
    private var here: Here? = null

    private class Here(val window: Int, val block: Block, val seenAt: Long, val top: Int, val movedAt: Long?, val menu: Menu?)

    fun onStoriesAsked(now: Long) {
        askedStoriesAt = now
    }

    /** 덮고 있는 창의 내용이 위아래로 움직였다. */
    fun onScrolled(now: Long) {
        here = here?.run { Here(window, block, seenAt, top, movedAt = now, menu) }
    }

    fun plan(now: Long, screen: Screen, blocks: Set<Block>, window: Int = 0): CoverPlan? {
        val found = find(now, screen, blocks, window)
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

    private fun find(now: Long, screen: Screen, blocks: Set<Block>, window: Int): Found? {
        val before = here?.takeIf { it.window == window }
        val exploreBar = screen.first(CoverIds.EXPLORE_BAR)
        // 홈 피드를 끈 사람의 홈에서는 여기서 그만둔다.
        if (exploreBar == null && Block.FEED !in blocks && before == null && !isTabSelected(screen, CoverIds.SEARCH_TAB)) return null
        val spot = spot(now, screen, exploreBar, before)
        if (spot == null) {
            if (before != null) here = null
            return null
        }
        val isRising = before?.block == spot.block && spot.top.y < before.top
        val movedAt = if (isRising) now else before?.takeIf { it.block == spot.block }?.movedAt
        here = Here(window, spot.block, if (spot.isSure) now else before?.seenAt ?: now, spot.top.y, movedAt, spot.menu)
        if (spot.block !in blocks) return null
        val top = spot.top
        val menu = spot.menu
        val bottom = menu?.top ?: screen.bounds.bottom
        val area = screen.bounds.copy(top = top.y, bottom = bottom)
        if (area.height <= 0) return null
        val floor = if (menu == null || menu.isFloating) screen.bounds.bottom else bottom
        val plan = CoverPlan(spot.block, area, top.offersStories || menu == null, menu?.spot?.takeIf { menu.isFloating }, floor, spot.highest)
        val isMoving = movedAt != null && now - movedAt < MOVING_MS
        return Found(if (isMoving) plan.whileMoving() else plan, top.storiesAreAway || menu == null)
    }

    /** 덮을 화면 하나. [highest]는 위 막대가 움직이는 동안 덮개가 올라갈 곳, [menu]가 null이면 메뉴가 숨은 것이다. */
    private class Spot(val block: Block, val top: Top, val highest: Int, val menu: Menu?, val isSure: Boolean)

    private fun spot(now: Long, screen: Screen, exploreBar: ScreenNode?, before: Here?): Spot? {
        if (CoverIds.NOT_HERE.any { screen.first(it) != null } || detect(screen) != null) return null
        val menu = menu(screen, before?.menu)
        val contentTop = screen.first(CoverIds.CONTENT)?.bounds?.top
        if (exploreBar != null && (menu != null || before?.block == Block.EXPLORE)) {
            return Spot(Block.EXPLORE, Top(exploreBar.bounds.bottom), contentTop ?: exploreBar.bounds.top, menu, isSure = true)
        }
        if (contentTop == null) return null
        val homeTab = screen.first(CoverIds.FEED_TAB)
        if (menu != null) feedTop(screen, homeTab)?.let { return Spot(Block.FEED, it, contentTop, menu, isSure = true) }
        val hasGrid = screen.first(CoverIds.GRID) != null
        if (menu != null && hasGrid && isTabSelected(screen, CoverIds.SEARCH_TAB)) return Spot(Block.EXPLORE, Top(contentTop), contentTop, menu, isSure = true)
        if (before == null || CoverIds.LEFT.any { screen.first(it) != null } || isInOtherTab(screen, before.block)) return null
        val isSure = when (before.block) {
            Block.EXPLORE -> hasGrid
            Block.FEED -> hasFeed(screen)
            Block.REELS, Block.SHORTS -> error("덮지 않는 것: ${before.block}")
        }
        if (!isSure && now - before.seenAt >= UNSURE_KEEP_MS) return null
        val top = if (before.block == Block.FEED) feedTop(screen, homeTab, isHome = true) else Top(contentTop)
        return top?.let { Spot(before.block, it, contentTop, menu, isSure) }
    }

    private fun isTabSelected(screen: Screen, id: String) = screen.first(id)?.isTabSelected == true

    private fun isInOtherTab(screen: Screen, block: Block): Boolean {
        val others = CoverIds.OTHER_TABS + if (block == Block.FEED) listOf(CoverIds.SEARCH_TAB) else emptyList()
        return others.any { isTabSelected(screen, it) }
    }

    private fun hasFeed(screen: Screen) =
        (CoverIds.POST + CoverIds.STORIES + CoverIds.HOME_BAR + CoverIds.LOGO).any { screen.first(it) != null }

    /** [spot]은 탭이 모두 들어가는 자리다. */
    private class Menu(val top: Int, val spot: Box, val isFloating: Boolean)

    private fun menu(screen: Screen, before: Menu?): Menu? {
        val window = screen.bounds
        val ends = listOf(CoverIds.FEED_TAB, CoverIds.PROFILE_TAB).mapNotNull { screen.first(it)?.bounds }
        val tabs = if (ends.size == 2) ends else ends + (CoverIds.OTHER_TABS + CoverIds.SEARCH_TAB).mapNotNull { screen.first(it)?.bounds }
        val bar = screen.first(CoverIds.TAB_BAR)?.bounds
        // 막대의 크기가 바뀌는 사이에는 탭이 잠깐 읽히지 않는다. 붙은 메뉴로 잘못 알면 둘레가 드러난다.
        if (tabs.isEmpty() && bar != null && before?.isFloating == true) return before
        val around = tabs.reduceOrNull { all, tab -> Box(minOf(all.left, tab.left), minOf(all.top, tab.top), maxOf(all.right, tab.right), maxOf(all.bottom, tab.bottom)) } ?: bar ?: return null
        if (around.top * 2 <= window.top + window.bottom) return null
        val gaps = listOf(around.left - window.left, window.right - around.right)
        val gap = gaps.min()
        if (gap * FLOATING_GAP <= window.width) return Menu(bar?.top ?: around.top, around, isFloating = false)
        // 막대의 진짜 둘레는 알 수 없어 탭 자리만 남긴다. 막대 끝이 조금 덮여도 게시물이 비치지는 않는다.
        // 끝 탭의 이름이 바뀌어 하나를 못 찾았으면 막대가 가운데 있다고 본다. 탭은 꼭 눌려야 한다.
        val spot = if (ends.size == 2) around else around.copy(left = window.left + gap, right = window.right - gap)
        return Menu(spot.top, spot, isFloating = true)
    }

    private class Top(val y: Int, val offersStories: Boolean = false, val storiesAreAway: Boolean = offersStories)

    /** [isHome]은 홈인 것을 이미 안다는 뜻이다. */
    private fun feedTop(screen: Screen, homeTab: ScreenNode?, isHome: Boolean = false): Top? {
        val contentTop = screen.first(CoverIds.CONTENT)?.bounds?.top ?: return null
        val stories = storiesIn(screen)
        if (stories != null) {
            knowsStories = true
            return if (stories.top > contentTop) Top(stories.bottom) else Top(contentTop, offersStories = true)
        }
        if (!isHome && homeTab?.isTabSelected != true) return null
        val barBottom = (screen.first(CoverIds.HOME_BAR) ?: screen.first(CoverIds.LOGO))?.bounds?.bottom
        val firstPost = CoverIds.POST.flatMap { screen.shown(it) }.minOfOrNull { it.bounds.top }
        val underBar = barBottom ?: contentTop
        return when {
            // 탭의 선택 표시는 다른 화면에서도 남아 있을 때가 있어 피드의 것이 함께 보여야 믿는다.
            !isHome && barBottom == null && firstPost == null -> null
            knowsStories -> Top(underBar, offersStories = true)
            firstPost == null -> if (isHome) Top(underBar, offersStories = true) else null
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

        /** 단서가 하나도 안 보여도 이만큼은 그대로 둔다. */
        const val UNSURE_KEEP_MS = 500L

        /** 내용이 마지막으로 움직인 뒤 이만큼은 아직 움직이는 것으로 본다. */
        const val MOVING_MS = 300L

        /** 탭의 양옆이 창 폭의 1/50보다 비면 떠 있는 메뉴다. */
        private const val FLOATING_GAP = 50
    }
}

/**
 * 접근성 창은 알림창과 키보드보다 위에 그려지므로 겹친 만큼 비켜선다. 앱 창(다이얼로그, PiP)이 겹치면 덮지 않는다.
 *
 * 제스처를 받는 창은 비켜서지 않는다. 화면 옆의 [slim]보다 좁은 창과, 닿는 동안 화면만큼 커지지만 초점은 없는
 * 창이다. 비켜서면 양옆으로 게시물이 보이고 닿을 때마다 덮개가 걷힌다. 바닥의 [slim]보다 낮은 창은 홈으로 가는 손짓을
 * 받으므로 그리기만 하고 터치는 넘긴다.
 */
fun CoverPlan.awayFrom(windows: List<Above>, slim: Int = 0): CoverLayout? {
    val whole = area.copy(bottom = floor)
    val inWay = windows.filter { it.box.overlaps(whole) }
    if (inWay.any { it.isApp }) return null
    val solid = inWay.map { above -> above to above.box }
        .filterNot { (above, box) -> !above.isFocused && (box.coversMostOf(area) || box.width < slim && (box.left <= whole.left || box.right >= whole.right)) }
        .map { it.second }
    val left = area.awayFrom(solid) ?: return null
    val (homeStrips, others) = solid.partition { it.height < slim && it.bottom >= whole.bottom }
    val top = if (floor > area.bottom) area.bottom else homeStrips.minOfOrNull { it.top } ?: floor
    if (top >= floor) return CoverLayout(block, left, offersStories, null, null, emptyList())
    val band = whole.copy(top = top)
    val around = if (menu == null) emptyList() else listOf(
        Box(band.left, band.top, menu.left, band.bottom),
        Box(menu.right, band.top, band.right, band.bottom),
        Box(menu.left, menu.bottom, menu.right, band.bottom),
    )
    return CoverLayout(
        block, left, offersStories, menu.takeIf { !isMoving },
        frame = band.awayFrom(others),
        blocked = around.mapNotNull { it.takeIf { box -> box.width > 0 && box.height > 0 }?.awayFrom(solid) },
    )
}

private fun Box.awayFrom(others: List<Box>) = others.fold(this as Box?) { rest, other -> rest?.awayFrom(other) }

/** 화면만큼 커진 창도 상태 막대나 바닥의 띠만큼은 짧다. 키보드는 이만큼 크지 않다. */
private fun Box.coversMostOf(other: Box): Boolean {
    val width = minOf(right, other.right) - maxOf(left, other.left)
    val height = minOf(bottom, other.bottom) - maxOf(top, other.top)
    return width > 0 && height > 0 && width.toLong() * height * 10 >= other.width.toLong() * other.height * 9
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
