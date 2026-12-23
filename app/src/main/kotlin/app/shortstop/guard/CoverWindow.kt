package app.shortstop.guard

import android.accessibilityservice.AccessibilityService
import android.annotation.SuppressLint
import android.content.Context
import android.content.res.Configuration
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.Button
import android.widget.LinearLayout
import app.shortstop.R
import app.shortstop.core.Block
import app.shortstop.core.CoverPlan

/** 게시물 자리에 놓는 조용한 덮개. 움직이지 않고, 필요할 때만 `스토리 보기`가 있다. */
class CoverWindow(private val service: AccessibilityService, private val onStories: () -> Unit) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val title = service.getString(R.string.cover_window)
    private var view: CoverView? = null
    private var plan: CoverPlan? = null

    /** 다크 모드나 글자 크기가 바뀌면 다시 만든다. */
    private var drawnFor: Configuration? = null
    val isShown get() = view != null

    fun show(next: CoverPlan) {
        val config = service.resources.configuration
        if (next == plan && config == drawnFor) return
        val area = Rect(next.area.left, next.area.top, next.area.right, next.area.bottom)
        // 자리가 낮으면 문장부터 뺀다. 버튼까지 못 넣는데 덮으면 스토리로 돌아갈 수 없다.
        val fresh = listOf(true, false)
            .map { saysWhy -> CoverView(service, next, saysWhy, config.isNight, onStories) }
            .firstOrNull { it.neededHeight(area.width()) <= area.height() }
            ?: return hide()
        val old = view
        if (runCatching { windowManager.addView(fresh, overlayParams(title, area)) }.isFailure) return hide()
        // 새것을 얹은 뒤에 걷어야 그 사이로 게시물이 보이지 않는다.
        old?.let(windowManager::removeView)
        view = fresh
        plan = next
        drawnFor = Configuration(config)
    }

    fun hide() {
        view?.let(windowManager::removeView)
        view = null
        plan = null
    }

    private val Configuration.isNight get() = uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
}

@SuppressLint("ViewConstructor")
private class CoverView(
    context: Context,
    plan: CoverPlan,
    saysWhy: Boolean,
    isNight: Boolean,
    onStories: () -> Unit,
) : LinearLayout(context) {
    private val ink = context.getColor(if (isNight) R.color.chalk else R.color.ink)
    private val linePaint = Paint().apply { color = ink }
    private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.clay) }
    private val ballRadius = dp(9f)
    private val lineHeight = dp(3f)
    private val mark = View(context)
    private val hasContent = saysWhy || plan.offersStories

    init {
        orientation = VERTICAL
        setBackgroundColor(context.getColor(if (isNight) R.color.night else R.color.chalk))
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

private val asButton = object : View.AccessibilityDelegate() {
    override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(host, info)
        info.className = Button::class.java.name
    }
}
