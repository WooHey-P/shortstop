package fixture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.app.AlertDialog
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.util.Log
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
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
 * - `floating`: 하단 메뉴가 게시물 위에 둥근 막대로 떠 있는 경우.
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

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        start(intent)
    }

    override fun onResume() {
        super.onResume()
        playIfReels()
    }

    override fun onPause() {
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
    private fun feed() = ScrollView(this).apply {
        isVerticalScrollBarEnabled = false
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
        label("게시물 $index", Color.HSVToColor(floatArrayOf(index * 47f % 360, 0.6f, 0.7f))).apply {
            id = R.id.media_group
            layoutParams = LinearLayout.LayoutParams(MATCH_PARENT, 1_200)
        },
    )

    private fun explore() = column(
        LinearLayout(this).apply {
            id = R.id.explore_action_bar
            setPadding(20, 10, 20, 10)
            addView(button("open_search") { open(Page.SEARCH) }.apply { id = R.id.open_search }, LinearLayout.LayoutParams(0, 140, 1f))
            addView(button("open_dialog") { openDialog() }.apply { id = R.id.open_dialog })
        },
        ScrollView(this).apply {
            addView(
                column(
                    *List(30) { row ->
                        LinearLayout(context).apply {
                            repeat(3) { cell ->
                                val color = Color.HSVToColor(floatArrayOf((row * 3 + cell) * 31f % 360, 0.5f, 0.8f))
                                val thumb = label("${row * 3 + cell}", color).apply { setOnClickListener { open(Page.POST) } }
                                addView(thumb, LinearLayout.LayoutParams(0, 420, 1f).apply { setMargins(2, 2, 2, 2) })
                            }
                        }
                    }.toTypedArray(),
                ),
            )
        },
    )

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
            cornerRadius = 100f
            setColor(Color.argb(230, 25, 25, 25))
        }
        addView(pill, FrameLayout.LayoutParams(MATCH_PARENT, 180).apply { setMargins(40, 10, 40, 140) })
        layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, 330, Gravity.BOTTOM)
    }

    private val tabPages = listOf(
        R.id.feed_tab to Page.FEED,
        R.id.clips_tab to Page.CLIPS,
        R.id.direct_tab to Page.DIRECT,
        R.id.search_tab to Page.SEARCH_TAB,
        R.id.profile_tab to Page.PROFILE,
    )

    private fun tabs(current: Page) = LinearLayout(this).apply {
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
