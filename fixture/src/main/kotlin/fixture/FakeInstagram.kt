package fixture

import android.annotation.SuppressLint
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.HorizontalScrollView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView

/**
 * 공개된 Instagram 화면 덤프의 id 구조를 흉내 낸다. 실제 Instagram에서 된다는 증거가 아니다.
 *
 * 인텐트 옵션
 * - `start`: feed(기본) / clips / explore. clips면 릴스가 첫 화면이라 뒤로 가면 앱을 나간다.
 * - `blankMs`: 켜질 때 같은 창이 이만큼 비어 있다가 첫 화면이 그려지는 경우.
 * - `hideSelected`: 탭이 선택 여부를 알리지 않는 경우.
 * - `stubborn`: 뒤로 가기도 탭도 듣지 않는 경우.
 * - `modal`: 메시지의 릴스가 별도 창으로 열리는 경우.
 * - `loadMs`: 뷰어의 뿌리만 먼저 뜨고 영상 목록은 이만큼 뒤에 붙는 경우.
 * - `slideMs`: 뷰어가 화면 밖에서 밀려 들어오는 경우. 이동은 접근성 이벤트를 만들지 않는다.
 * - `blinkMs`: 뷰어가 잠깐 보였다가 이만큼 사라진 뒤 이벤트 없이 다시 나타나는 경우.
 * - `floating`: 하단 메뉴가 게시물 위에 둥근 막대로 떠 있는 경우. 크기는 실기기 화면의 비율을 따랐다.
 * - `onScroll`: 내용을 넘기면 하단 메뉴가 사라지거나(hide) 좁아지는(shrink) 경우.
 * - `loose`: 탐색의 검색창이 썸네일과 함께 밀려 올라가는 경우.
 * - `edges`: 화면 양옆에 제스처용 시스템 창이 있는 경우. 세로 밀기는 앱에 넘기고, 닿는 동안 화면만큼 커진다.
 * - `deafHome`: 홈에서 홈 탭을 다시 눌러도 맨 위로 가지 않는 경우.
 * - `stay`: 앱에 돌아올 때 보던 화면을 그대로 두는 경우. 없으면 처음 화면부터 시작한다.
 *
 * 릴스가 보이는 동안 소리를 낸다.
 */
class FakeInstagram : Activity() {
    private enum class Page { FEED, CLIPS, DIRECT, SEARCH_TAB, PROFILE, STORY, THREAD, VIEWER, SEARCH, POST }

    private val stack = ArrayDeque<Page>()
    private var hideSelected = false
    private var stubborn = false
    private val sound by lazy { Sound(this) }
    private val unit get() = resources.displayMetrics.widthPixels / 1080f
    private var edges = emptyList<View>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        start(intent)
    }

    override fun onResume() {
        super.onResume()
        playIfReels()
        if (intent.getBooleanExtra("edges", false)) edges = listOf(Gravity.LEFT, Gravity.RIGHT).map(::addEdge)
    }

    override fun onPause() {
        edges.forEach(windowManager::removeView)
        edges = emptyList()
        sound.stop()
        super.onPause()
    }

    private fun playIfReels() = if (stack.last() in setOf(Page.CLIPS, Page.VIEWER)) sound.play() else sound.stop()

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra("stay", false)) return
        setIntent(intent)
        start(intent)
    }

    private fun start(intent: Intent) {
        hideSelected = intent.getBooleanExtra("hideSelected", false)
        stubborn = intent.getBooleanExtra("stubborn", false)
        stack.clear()
        stack += when (intent.getStringExtra("start")) {
            "clips" -> Page.CLIPS
            "explore" -> Page.SEARCH_TAB
            else -> Page.FEED
        }
        val blankMs = intent.getIntExtra("blankMs", 0)
        if (blankMs == 0) return render()
        setContentView(View(this))
        window.decorView.postDelayed(::render, blankMs.toLong())
    }

    @Deprecated("테스트 앱이라 단순한 쪽을 쓴다")
    override fun onBackPressed() {
        if (stubborn && stack.last() in setOf(Page.CLIPS, Page.VIEWER)) return
        if (stack.size == 1) return finish()
        stack.removeLast()
        render()
    }

    private fun open(page: Page) {
        if (page == Page.VIEWER && stack.last() == Page.THREAD && intent.getBooleanExtra("modal", false)) {
            Log.d("Shortstop", "page $page")
            return startActivity(Intent(this, FakeModal::class.java).putExtras(intent))
        }
        stack += page
        render()
    }

    private fun tab(page: Page) {
        if (stubborn) return
        if (page == Page.FEED && stack.last() == Page.FEED && intent.getBooleanExtra("deafHome", false)) return
        stack.clear()
        stack += Page.FEED
        if (page != Page.FEED) stack += page
        render()
    }

    private fun render() {
        val page = stack.last()
        // 화면이 바뀐 때와 막·덮개가 움직인 때를 logcat에서 견준다.
        Log.d("Shortstop", "page $page")
        val body = FrameLayout(this).apply { id = R.id.swipeable_tab_view_pager }
        when (page) {
            Page.FEED -> {
                // 옆 탭의 릴스 뷰어가 화면 밖에 그대로 붙어 있다.
                body.addView(viewer(loadMs = 0).apply { translationX = resources.displayMetrics.widthPixels.toFloat() })
                body.addView(feed())
            }

            Page.CLIPS -> body.addView(viewer(loadMs = 0))

            Page.VIEWER -> body.addView(openingViewer(intent))

            Page.SEARCH_TAB -> body.addView(explore())

            Page.PROFILE, Page.POST -> body.addView(titled(page))

            Page.SEARCH -> body.addView(search())

            Page.DIRECT -> body.addView(list("메시지", View.NO_ID, R.id.open_thread to Page.THREAD))

            Page.THREAD -> body.addView(list("대화", View.NO_ID, R.id.open_dm_reel to Page.VIEWER))

            Page.STORY -> body.addView(
                FrameLayout(this).apply {
                    id = R.id.reel_viewer_root
                    addView(label("스토리", Color.DKGRAY).apply { id = R.id.reel_viewer_media_container })
                },
            )
        }
        val hasTabs = page in setOf(Page.FEED, Page.CLIPS, Page.DIRECT, Page.SEARCH_TAB, Page.PROFILE)
        val isFloating = intent.getBooleanExtra("floating", false)
        val root = if (isFloating) FrameLayout(this) else LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        root.addView(body, if (isFloating) FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT) else LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        if (hasTabs) root.addView(if (isFloating) floating(tabs(page)) else tabs(page).apply { id = R.id.tab_bar })
        // 내용은 상태 막대 바로 아래에서 시작한다. 막대 밑으로 들어가면 덮개가 막대를 비켜서며 어긋난다.
        @Suppress("DEPRECATION") // minSdk 29에서도 되는 이름이다.
        root.setOnApplyWindowInsetsListener { view, insets ->
            view.setPadding(0, insets.systemWindowInsetTop, 0, if (isFloating) 0 else insets.systemWindowInsetBottom)
            insets
        }
        setContentView(root)
        playIfReels()
    }

    private fun list(title: String, videoId: Int, vararg links: Pair<Int, Page>) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        addView(label(title, Color.rgb(90, 110, 130)).apply { id = videoId }, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        links.forEach { (linkId, page) ->
            addView(Button(context).apply {
                id = linkId
                text = resources.getResourceEntryName(linkId)
                setOnClickListener { open(page) }
            })
        }
    }

    /** 위 막대와 스토리 줄이 게시물과 함께 밀려 올라간다. */
    private fun feed() = scroller().apply {
        addView(
            column(
                bar(R.id.main_feed_action_bar, R.id.open_sheet to ::openSheet, R.id.open_dialog to ::openDialog),
                HorizontalScrollView(context).apply {
                    id = R.id.reels_tray_container
                    addView(
                        LinearLayout(context).apply {
                            setPadding(0, 0, 0, 40)
                            repeat(6) { index ->
                                val name = if (index == 0) "open_story" else "스토리 $index"
                                addView(
                                    button(name) { open(Page.STORY) }.apply {
                                        if (index == 0) id = R.id.open_story
                                        background = GradientDrawable().apply {
                                            shape = GradientDrawable.OVAL
                                            setStroke(8, Color.MAGENTA)
                                        }
                                    },
                                    LinearLayout.LayoutParams(250, 250).apply { setMargins(20, 20, 20, 20) },
                                )
                            }
                        },
                    )
                },
                button("open_feed_reel") { open(Page.VIEWER) }.apply { id = R.id.open_feed_reel },
                *(1..20).flatMap { post(it) }.toTypedArray(),
            ),
        )
    }

    private fun post(index: Int): List<View> = listOf(
        label("계정 $index", Color.DKGRAY).apply {
            id = R.id.row_feed_profile_header
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 160)
        },
        label("게시물 $index", postColor(index)).apply {
            id = R.id.media_group
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1_200)
        },
    )

    private fun explore(): View {
        val isLoose = intent.getBooleanExtra("loose", false)
        val grid = scroller()
        grid.addView(column(*listOfNotNull(if (isLoose) exploreBar() else null).toTypedArray(), thumbs()))
        return if (isLoose) grid else column(exploreBar(), grid)
    }

    private fun exploreBar() = LinearLayout(this).apply {
        id = R.id.explore_action_bar
        setPadding(20, 10, 20, 10)
        addView(button("open_search") { open(Page.SEARCH) }.apply { id = R.id.open_search }, LinearLayout.LayoutParams(0, 140, 1f))
        addView(button("open_dialog") { openDialog() }.apply { id = R.id.open_dialog })
    }

    private fun thumbs() = column(*Array(30, ::thumbRow))

    private fun thumbRow(row: Int) = LinearLayout(this).apply {
        id = R.id.grid_card_layout_container
        repeat(3) { cell ->
            val index = row * 3 + cell
            val thumb = label("$index", postColor(index)).apply { setOnClickListener { open(Page.POST) } }
            addView(thumb, LinearLayout.LayoutParams(0, 420, 1f).apply { setMargins(2, 2, 2, 2) })
        }
    }

    private fun titled(page: Page) = column(
        label(if (page == Page.PROFILE) "프로필" else "게시물", Color.BLACK).apply {
            id = R.id.action_bar_title
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 168)
        },
        *post(1).toTypedArray(),
    )

    private fun search() = column(
        EditText(this).apply {
            id = R.id.search_edit_text
            requestFocus()
            postDelayed({ context.getSystemService(InputMethodManager::class.java).showSoftInput(this, 0) }, 200)
        },
        label("검색 결과", Color.DKGRAY),
    )

    private fun openSheet() {
        val body = findViewById<FrameLayout>(R.id.swipeable_tab_view_pager)
        val sheet = label("댓글", Color.rgb(40, 60, 80)).apply { id = R.id.bottom_sheet_container }
        body.addView(sheet, FrameLayout.LayoutParams(MATCH_PARENT, body.height * 2 / 3, Gravity.BOTTOM))
        sheet.setOnClickListener { body.removeView(sheet) }
    }

    private fun openDialog() {
        AlertDialog.Builder(this).setMessage("다이얼로그").setPositiveButton("닫기", null).show()
    }

    private fun bar(barId: Int, vararg actions: Pair<Int, () -> Unit>) = LinearLayout(this).apply {
        id = barId
        addView(
            label("로고", Color.BLACK).apply {
                id = R.id.title_logo
                textSize = 24f
            },
            LinearLayout.LayoutParams(0, 168, 1f),
        )
        actions.forEach { (actionId, act) -> addView(button(resources.getResourceEntryName(actionId), act).apply { id = actionId }) }
    }

    private fun column(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL
        views.forEach(::addView)
    }

    private fun button(name: String, act: () -> Unit) = Button(this).apply {
        text = name
        setOnClickListener { act() }
    }

    /** 458 버전처럼 `tab_bar`는 화면 폭 전체이고, 둥근 막대는 그 안에 떠 있다. */
    private fun floating(pill: LinearLayout) = FrameLayout(this).apply {
        id = R.id.tab_bar
        pill.background = GradientDrawable().apply {
            cornerRadius = 74 * unit
            setColor(Color.rgb(25, 25, 25))
        }
        pill.setPadding(px(14), 0, px(14), px(12))
        addView(pill, FrameLayout.LayoutParams(MATCH_PARENT, px(147)).apply { setMargins(px(42), px(23), px(42), 0) })
        layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, px(293), Gravity.BOTTOM)
    }

    private fun px(value: Int) = (value * unit).toInt()

    /** 화면 검사가 게시물을 다른 것과 헷갈리지 않게 파란색만 쓴다. */
    private fun postColor(index: Int) = Color.rgb(0, if (index % 2 == 0) 60 else 90, 220)

    private fun scroller() = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
        id = R.id.scroller
        setOnScrollChangeListener { _, _, y, _, _ -> moveMenu(isAway = y > 0) }
    }

    private fun moveMenu(isAway: Boolean) {
        val bar = findViewById<View>(R.id.tab_bar) ?: return
        when (intent.getStringExtra("onScroll")) {
            "hide" -> bar.visibility = if (isAway) View.INVISIBLE else View.VISIBLE
            "shrink" -> {
                val pill = (bar as FrameLayout).getChildAt(0)
                pill.layoutParams = (pill.layoutParams as FrameLayout.LayoutParams).apply {
                    val side = px(if (isAway) 200 else 42)
                    setMargins(side, px(23), side, 0)
                }
            }
        }
    }

    @SuppressLint("ClickableViewAccessibility", "RtlHardcoded")
    private fun addEdge(side: Int): View {
        val edge = View(this)
        val params = WindowManager.LayoutParams(
            px(60), MATCH_PARENT, WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN, PixelFormat.TRANSLUCENT,
        ).apply { gravity = side }
        var lastY = 0
        edge.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> params.width = MATCH_PARENT
                MotionEvent.ACTION_MOVE -> findViewById<View>(R.id.scroller)?.scrollBy(0, lastY - event.rawY.toInt())
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> params.width = px(60)
            }
            lastY = event.rawY.toInt()
            windowManager.updateViewLayout(edge, params)
            true
        }
        windowManager.addView(edge, params)
        return edge
    }

    private val tabPages = listOf(
        R.id.feed_tab to Page.FEED,
        R.id.clips_tab to Page.CLIPS,
        R.id.direct_tab to Page.DIRECT,
        R.id.search_tab to Page.SEARCH_TAB,
        R.id.profile_tab to Page.PROFILE,
    )

    private fun tabs(current: Page) = LinearLayout(this).apply {
        isBaselineAligned = false
        tabPages.forEach { (tabId, page) ->
            addView(
                Button(context).apply {
                    id = tabId
                    text = resources.getResourceEntryName(tabId).removeSuffix("_tab")
                    isSelected = page == current && !hideSelected
                    setOnClickListener { tab(page) }
                },
                LinearLayout.LayoutParams(0, 160, 1f),
            )
        }
    }
}

/** 메시지의 릴스가 별도 창으로 열리는 경우. */
class FakeModal : Activity() {
    private val sound by lazy { Sound(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(openingViewer(intent))
    }

    override fun onResume() {
        super.onResume()
        sound.play()
    }

    override fun onPause() {
        sound.stop()
        super.onPause()
    }
}

private fun Context.openingViewer(options: Intent): View {
    val slideMs = options.getIntExtra("slideMs", 0)
    val blinkMs = options.getIntExtra("blinkMs", 0)
    val aside = resources.displayMetrics.widthPixels.toFloat()
    return viewer(options.getIntExtra("loadMs", 0)).apply {
        if (blinkMs > 0) {
            postDelayed({ translationX = aside }, 250)
            postDelayed({ translationX = 0f }, 250L + blinkMs)
        }
        if (slideMs == 0) return@apply
        translationX = aside
        animate().translationX(0f).setDuration(slideMs.toLong())
    }
}

private fun Context.viewer(loadMs: Int) = FrameLayout(this).apply {
    id = R.id.root_clips_layout
    val pager = FrameLayout(context).apply {
        id = R.id.clips_viewer_view_pager
        addView(label("릴스", Color.BLACK).apply { id = R.id.clips_video_container })
    }
    if (loadMs == 0) addView(pager) else postDelayed({ addView(pager) }, loadMs.toLong())
}

private fun Context.label(content: String, background: Int) = TextView(this).apply {
    text = content
    textSize = 40f
    gravity = Gravity.CENTER
    setTextColor(Color.WHITE)
    setBackgroundColor(background)
    layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
}
