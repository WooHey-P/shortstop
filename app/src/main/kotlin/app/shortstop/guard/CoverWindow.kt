package app.shortstop.guard

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import app.shortstop.R
import app.shortstop.core.Block
import app.shortstop.core.Box
import app.shortstop.core.CoverLayout

/**
 * 게시물 자리에 놓는 조용한 덮개. 움직이지 않고, 필요할 때만 `스토리 보기`가 있다.
 *
 * 자리가 바뀌면 떠 있는 창의 크기와 내용만 바꾼다. 새 창으로 갈아 끼우면 새것이 화면에 나오기 전에 옛것이 사라져 게시물이
 * 드러난다.
 */
class CoverWindow(private val service: AccessibilityService, private val onStories: () -> Unit) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val title = service.getString(R.string.cover_window)
    private val partTitle = service.getString(R.string.cover_part_window)
    private var main: FrameLayout? = null
    private var frame: FrameView? = null
    private var blocked = emptyList<View>()
    private var layout: CoverLayout? = null

    /** 다크 모드나 글자 크기가 바뀌면 다시 만든다. */
    private var drawnFor: Configuration? = null
    val isShown get() = main != null

    fun show(next: CoverLayout) {
        val config = service.resources.configuration
        if (next == layout && config == drawnFor) return
        // 자리가 낮으면 문장부터 뺀다. 버튼까지 못 넣는데 덮으면 스토리로 돌아갈 수 없다.
        val content = listOf(true, false)
            .map { saysWhy -> CoverView(service, next, saysWhy, config.isNight, onStories) }
            .firstOrNull { it.neededHeight(next.area.width) <= next.area.height }
            ?: return hide()
        val isPlaced = runCatching {
            val holder = main ?: FrameLayout(service)
            holder.addView(content, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
            if (holder.childCount > 1) holder.removeViewAt(0)
            place(holder, title, next.area)
            main = holder
            placeFrame(next, content.paper)
            placeBlocked(next.blocked)
        }.isSuccess
        if (!isPlaced) return hide()
        layout = next
        drawnFor = Configuration(config)
    }

    private fun placeFrame(next: CoverLayout, paper: Int) {
        val box = next.frame
        if (box == null) {
            frame?.let(windowManager::removeView)
            frame = null
            return
        }
        val view = frame ?: FrameView(service)
        view.draw(box, next.menu, paper)
        place(view, partTitle, box, WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE)
        frame = view
    }

    private fun placeBlocked(boxes: List<Box>) {
        blocked.drop(boxes.size).forEach(windowManager::removeView)
        blocked = blocked.take(boxes.size)
        boxes.forEachIndexed { index, box ->
            val view = blocked.getOrNull(index) ?: View(service)
            place(view, partTitle, box)
            if (index == blocked.size) blocked += view
        }
    }

    private fun place(view: View, name: String, box: Box, extraFlags: Int = 0) {
        val params = overlayParams(name, Rect(box.left, box.top, box.right, box.bottom)).apply { flags = flags or extraFlags }
        // 둘레의 창에는 화면 읽기가 짚을 것이 없다. 문장과 버튼은 큰 창에만 있다.
        if (name == partTitle) view.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        if (view.parent == null) windowManager.addView(view, params) else windowManager.updateViewLayout(view, params)
    }

    fun hide() {
        (listOfNotNull(main, frame) + blocked).forEach(windowManager::removeView)
        main = null
        frame = null
        blocked = emptyList()
        layout = null
    }

    private val Configuration.isNight get() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}

@SuppressLint("ViewConstructor")
private class CoverView(
    context: Context,
    plan: CoverLayout,
    saysWhy: Boolean,
    isNight: Boolean,
    onStories: () -> Unit,
) : LinearLayout(context) {
    private val ink = context.getColor(if (isNight) R.color.chalk else R.color.ink)
    val paper = context.getColor(if (isNight) R.color.night else R.color.chalk)
    private val linePaint = Paint().apply { color = ink }
    private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.clay) }
    private val ballRadius = dp(9f)
    private val lineHeight = dp(3f)
    private val mark = View(context)
    private val hasContent = saysWhy || plan.offersStories

    init {
        orientation = VERTICAL
        setBackgroundColor(paper)
        setWillNotDraw(false)
        addView(View(context), LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
        addView(mark, LayoutParams(LayoutParams.MATCH_PARENT, (ballRadius * 2 + lineHeight).toInt()))
        if (saysWhy) {
            val why = when (plan.block) {
                Block.EXPLORE -> R.string.cover_explore
                Block.FEED -> R.string.cover_feed
                Block.REELS, Block.SHORTS -> error("덮지 않는 것: ${plan.block}")
            }
            addView(overlayText(context.getString(why), R.font.plex_kr_regular, 17f, ink).apply { setPadding(side, dp(16f).toInt(), side, 0) })
        }
        if (plan.offersStories) {
            val wrap = LayoutParams(LayoutParams.WRAP_CONTENT, LayoutParams.WRAP_CONTENT)
            addView(storiesButton(onStories), wrap.apply { setMargins(side, dp(16f).toInt(), side, dp(8f).toInt()) })
        }
        addView(View(context), LayoutParams(LayoutParams.MATCH_PARENT, 0, 1.6f))
    }

    private val side get() = dp(24f).toInt()

    private fun storiesButton(onStories: () -> Unit) = overlayText(context.getString(R.string.cover_stories), R.font.plex_kr_semibold, 17f, ink).apply {
        gravity = Gravity.CENTER
        minHeight = dp(52f).toInt()
        setPadding(side, dp(8f).toInt(), side, dp(8f).toInt())
        background = GradientDrawable().apply { setStroke(dp(2f).toInt(), ink) }
        accessibilityDelegate = asButton
        setOnClickListener { onStories() }
    }

    /** 내용이 다 들어가는 데 필요한 높이. 내용이 없으면 바탕만 깔므로 0이다. */
    fun neededHeight(width: Int): Int {
        if (!hasContent) return 0
        measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED))
        return measuredHeight
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (!hasContent) return
        val line = mark.bottom - lineHeight
        canvas.drawRect(0f, line, width.toFloat(), line + lineHeight, linePaint)
        canvas.drawCircle(width - dp(52f), line - ballRadius, ballRadius, ballPaint)
    }
}

/** 떠 있는 하단 메뉴의 둘레. 메뉴 자리만 둥글게 비운다. 그리기만 하므로 조금 넘쳐도 탭은 눌린다. */
private class FrameView(context: Context) : View(context) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val shape = Path()

    fun draw(frame: Box, menu: Box?, paper: Int) {
        paint.color = paper
        shape.reset()
        shape.fillType = Path.FillType.EVEN_ODD
        shape.addRect(0f, 0f, frame.width.toFloat(), frame.height.toFloat(), Path.Direction.CW)
        if (menu != null) {
            val hole = RectF(menu.left.toFloat(), menu.top.toFloat(), menu.right.toFloat(), menu.bottom.toFloat()).apply { offset(-frame.left.toFloat(), -frame.top.toFloat()) }
            shape.addRoundRect(hole, hole.height() / 2, hole.height() / 2, Path.Direction.CW)
        }
        invalidate()
    }

    override fun onDraw(canvas: Canvas) = canvas.drawPath(shape, paint)
}

private val asButton = object : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = Button::class.java.name
    }
}
