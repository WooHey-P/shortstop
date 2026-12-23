package app.shortstop.core

data class Box(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    val width get() = right - left
    val height get() = bottom - top

    /** 이 상자가 [window]의 가로와 세로를 각각 절반 넘게 덮는가. */
    fun fills(window: Box): Boolean {
        val overlapWidth = minOf(right, window.right) - maxOf(left, window.left)
        val overlapHeight = minOf(bottom, window.bottom) - maxOf(top, window.top)
        return overlapWidth * 2 > window.width && overlapHeight * 2 > window.height
    }
}

interface ScreenNode {
    val label: String?
    val isSelected: Boolean
    val isVisible: Boolean
    val isClickable: Boolean
    val bounds: Box
    val children: Sequence<ScreenNode>
}

/** 앱 창 하나. */
interface Screen {
    val target: Target
    val bounds: Box

    /** 패키지 이름을 뺀 view id로 찾는다. */
    fun find(id: String): List<ScreenNode>
}

/** 돌려보낼 때와 덮개의 `스토리 보기`에서 누르는 탭. */
fun homeTabIn(screen: Screen): ScreenNode? = screen.tab(ruleFor(screen.target).homeTab)

data class Sighting(val inShortTab: Boolean, val homeTab: ScreenNode?)

fun detect(screen: Screen): Sighting? {
    val rule = ruleFor(screen.target)
    val inShortTab = screen.tab(rule.shortTab)?.isSelected == true
    val viewerOpen = rule.viewerIds.any { id ->
        screen.find(id).any { it.isVisible && it.bounds.fills(screen.bounds) }
    }
    if (!inShortTab && !viewerOpen) return null
    return Sighting(inShortTab, homeTabIn(screen))
}

private fun Screen.tab(tab: Tab): ScreenNode? = when (tab) {
    is Tab.ById -> find(tab.id).firstOrNull { it.isVisible }
    is Tab.Labeled -> tabsIn(tab.barId).firstOrNull { it.label == tab.label }
    is Tab.FirstIn -> tabsIn(tab.barId).firstOrNull()
}

private fun Screen.tabsIn(barId: String): Sequence<ScreenNode> =
    find(barId).asSequence().filter { it.isVisible }.flatMap { it.descendants() }.filter { it.isClickable && it.isVisible }

private fun ScreenNode.descendants(): Sequence<ScreenNode> =
    children.flatMap { sequenceOf(it) + it.descendants() }
