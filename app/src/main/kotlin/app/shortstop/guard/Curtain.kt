package app.shortstop.guard

import android.accessibilityservice.AccessibilityService
import android.animation.ValueAnimator
import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.TypedValue
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.widget.LinearLayout
import app.shortstop.R
import app.shortstop.core.Target

/**
 * 막힌 순간에 잠깐 내려오는 막. 언제나 스스로 걷히고, 누르면 바로 걷힌다. [onLeaving]은 걷히는 움직임이
 * 시작되기 직전에 부른다. 막 뒤로 게시물이 보이기 전에 덮개를 놓을 틈이다.
 */
class Curtain(private val service: AccessibilityService, private val onLeaving: () -> Unit) {
    private val windowManager = service.getSystemService(WindowManager::class.java)
    private val accessibility = service.getSystemService(AccessibilityManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var view: CurtainView? = null
    private var target: Target? = null

    /** 걷히는 움직임이 끝나지 않은 막. */
    private var lifting: CurtainView? = null

    /** 분할 화면에서 막이 덮은 자리. 화면 전체를 덮었으면 null. */
    private var splitArea: Rect? = null
    private var shownAt = 0L
    val isShown get() = view != null

    fun show(target: Target, timeUp: Boolean, over: Rect, isSplit: Boolean) {
        drop()
        val next = CurtainView(service, target, timeUp, over.height())
        next.setOnClickListener { hide() }
        runCatching { windowManager.addView(next, layoutParams(next.title, over, isSplit)) }.onFailure { return }
        view = next
        this.target = target
        splitArea = over.takeIf { isSplit }
        shownAt = SystemClock.uptimeMillis()
        next.play()
        handler.postDelayed(::hide, visibleMs())
    }

    /** 접근성 설정으로 오래 떠 있을 때, 다른 앱으로 옮겨 가거나 창 크기를 바꾼 사람을 가로막지 않는다. */
    fun keepOnlyOver(packageName: String, bounds: Rect, isSplit: Boolean) {
        if (packageName == target?.packageName && splitArea != bounds.takeIf { isSplit }) return hide()
        if (packageName != target?.packageName && SystemClock.uptimeMillis() - shownAt >= SHOW_MS) hide()
    }

    fun hide() {
        val leaving = view ?: return
        handler.removeCallbacksAndMessages(null)
        view = null
        onLeaving()
        if (!ValueAnimator.areAnimatorsEnabled()) return windowManager.removeView(leaving)
        lifting = leaving
        leaving.animate().translationY(-leaving.height.toFloat()).setDuration(LIFT_MS)
            .setInterpolator(AccelerateInterpolator())
            .withEndAction { if (lifting === leaving) dropLifting() }
    }

    /** 화면이 꺼지거나 서비스가 끝나면 움직임을 기다리지 않는다. 기다리면 잠금 화면 위에 남는다. */
    fun drop() {
        remove()
        dropLifting()
    }

    private fun dropLifting() {
        lifting?.let(windowManager::removeView)
        lifting = null
    }

    private fun remove() {
        handler.removeCallbacksAndMessages(null)
        view?.let(windowManager::removeView)
        view = null
    }

    private fun visibleMs(): Long {
        val base = if (accessibility.isTouchExplorationEnabled) TALKBACK_MS else SHOW_MS
        // 눌러야 할 것이 없으므로 읽는 시간만 따른다. 조작 시간까지 따르면 TalkBack에서 10초 동안 앱을 가린다.
        return accessibility.getRecommendedTimeoutMillis(base, AccessibilityManager.FLAG_CONTENT_TEXT).toLong()
    }

    /**
     * 분할 화면에서 옆 앱까지 가리지 않도록 막는 창만 덮는다. 앱이 열리는 애니메이션 중에는 창 좌표가
     * 밀려 있으므로, 분할 화면이 아니고 화면을 거의 다 쓰는 창이면 좌표 대신 화면 전체를 덮는다.
     */
    private fun layoutParams(windowTitle: CharSequence, over: Rect, isSplit: Boolean): WindowManager.LayoutParams {
        val display = service.resources.displayMetrics
        val isFull = !isSplit && over.width() > display.widthPixels * 3 / 4 && over.height() > display.heightPixels * 3 / 4
        if (!isFull) return overlayParams(windowTitle, over)
        return overlayParams(windowTitle, Rect()).apply {
            width = WindowManager.LayoutParams.MATCH_PARENT
            height = WindowManager.LayoutParams.MATCH_PARENT
        }
    }

    private companion object {
        const val SHOW_MS = 1_600
        const val TALKBACK_MS = 4_000
        const val LIFT_MS = 180L
    }
}

@SuppressLint("ViewConstructor")
private class CurtainView(context: Context, target: Target, timeUp: Boolean, windowHeight: Int) : LinearLayout(context) {
    private val chalk = context.getColor(R.color.chalk)
    private val linePaint = Paint().apply { color = chalk }
    private val ballPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = context.getColor(R.color.clay) }
    private val lineHeight = dp(14f)
    private val ballRadius = dp(18f)
    private var drawn = 1f
    private var fallen = 1f

    val title: String = when {
        timeUp -> context.getString(R.string.curtain_time_up)

        else -> when (target) {
            Target.INSTAGRAM -> context.getString(R.string.curtain_reels)
            Target.YOUTUBE -> context.getString(R.string.curtain_shorts)
        }
    }
    private val lineView = View(context)

    init {
        orientation = VERTICAL
        setBackgroundColor(context.getColor(R.color.field))
        setWillNotDraw(false)
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        accessibilityLiveRegion = ACCESSIBILITY_LIVE_REGION_ASSERTIVE
        val stays = when (target) {
            Target.INSTAGRAM -> R.string.curtain_instagram_stays
            Target.YOUTUBE -> R.string.curtain_youtube_stays
        }
        val side = dp(24f).toInt()
        addView(
            overlayText(title, R.font.black_han_sans, 56f, chalk).apply {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                gravity = Gravity.BOTTOM or Gravity.START
                setAutoSizeTextTypeUniformWithConfiguration(24, 80, 2, TypedValue.COMPLEX_UNIT_SP)
                setPadding(side, dp(48f).toInt(), dp(88f).toInt(), dp(20f).toInt())
            },
            LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f),
        )
        addView(lineView, LayoutParams(LayoutParams.MATCH_PARENT, lineHeight.toInt()))
        addView(
            overlayText(context.getString(stays) + "\n" + context.getString(R.string.curtain_how_to_open), R.font.plex_kr_regular, 17f, chalk).apply {
                importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
                setLineSpacing(0f, 1.35f)
                setPadding(side, dp(24f).toInt(), side, dp(32f).toInt())
                // 글자가 커지면 설명이 늘어나고 제목이 줄어든다. 설명은 잘리면 안 된다.
                minHeight = windowHeight * 2 / 5
            },
            LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT),
        )
        contentDescription = "$title. ${context.getString(stays)}. ${context.getString(R.string.curtain_how_to_open)}"
    }

    fun play() {
        if (!ValueAnimator.areAnimatorsEnabled()) return stopHaptic()
        drawn = 0f
        fallen = 0f
        val draw = DecelerateInterpolator(2f)
        val fall = AccelerateInterpolator(1.4f)
        var stopped = false
        ValueAnimator.ofFloat(0f, TOTAL_MS).apply {
            duration = TOTAL_MS.toLong()
            interpolator = LinearInterpolator()
            addUpdateListener {
                val t = it.animatedValue as Float
                drawn = draw.getInterpolation((t / DRAW_MS).coerceAtMost(1f))
                fallen = fall.getInterpolation(((t - FALL_FROM_MS) / (TOTAL_MS - FALL_FROM_MS)).coerceIn(0f, 1f))
                if (t >= TOTAL_MS && !stopped) {
                    stopped = true
                    stopHaptic()
                }
                invalidate()
            }
        }.start()
    }

    /** 공이 선에 닿는 순간 한 번. 시스템의 터치 진동 설정을 따른다. */
    private fun stopHaptic() {
        val kind = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) HapticFeedbackConstants.REJECT else HapticFeedbackConstants.LONG_PRESS
        performHapticFeedback(kind)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val top = lineView.top.toFloat()
        canvas.drawRect(0f, top, width * drawn, top + lineHeight, linePaint)
        val rest = top - ballRadius
        canvas.drawCircle(width - dp(52f), -ballRadius + (rest + ballRadius) * fallen, ballRadius, ballPaint)
    }

    private companion object {
        const val DRAW_MS = 140f
        const val FALL_FROM_MS = 60f
        const val TOTAL_MS = 320f
    }
}
