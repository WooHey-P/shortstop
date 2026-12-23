package app.shortstop.guard

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import app.shortstop.core.Box
import app.shortstop.core.Screen
import app.shortstop.core.ScreenNode
import app.shortstop.core.Target

class NodeScreen(
    private val root: AccessibilityNodeInfo,
    override val target: Target,
    override val bounds: Box,
) : Screen {
    override fun find(id: String): List<ScreenNode> =
        root.findAccessibilityNodeInfosByViewId("${target.packageName}:id/$id").orEmpty().filterNotNull().map(::Node)
}

class Node(private val info: AccessibilityNodeInfo) : ScreenNode {
    override val label get() = info.contentDescription?.toString()
    override val isSelected get() = info.isSelected
    override val isVisible get() = info.isVisibleToUser
    override val isClickable get() = info.isClickable
    override val bounds get() = Rect().also(info::getBoundsInScreen).toBox()
    override val children
        get() = (0 until info.childCount).asSequence().mapNotNull { info.getChild(it) }.map(::Node)

    fun click(): Boolean = info.performAction(AccessibilityNodeInfo.ACTION_CLICK)
}

fun Rect.toBox() = Box(left, top, right, bottom)
