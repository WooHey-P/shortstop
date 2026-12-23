package fixture

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.widget.Button
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView

/**
 * 공개된 Instagram 화면 덤프의 id 구조를 흉내 낸다. 실제 Instagram에서 된다는 증거가 아니다.
 *
 * 인텐트 옵션
 * - `start`: feed(기본) / clips. clips면 릴스가 첫 화면이라 뒤로 가면 앱을 나간다.
 * - `blankMs`: 켜질 때 같은 창이 이만큼 비어 있다가 첫 화면이 그려지는 경우.
 * - `hideSelected`: 탭이 선택 여부를 알리지 않는 경우.
 * - `stubborn`: 뒤로 가기도 탭도 듣지 않는 경우.
 * - `modal`: 메시지의 릴스가 별도 창으로 열리는 경우.
 * - `loadMs`: 뷰어의 뿌리만 먼저 뜨고 영상 목록은 이만큼 뒤에 붙는 경우.
 * - `slideMs`: 뷰어가 화면 밖에서 밀려 들어오는 경우. 이동은 접근성 이벤트를 만들지 않는다.
 * - `blinkMs`: 뷰어가 잠깐 보였다가 이만큼 사라진 뒤 이벤트 없이 다시 나타나는 경우.
 * - `stay`: 앱에 돌아올 때 보던 화면을 그대로 두는 경우. 없으면 처음 화면부터 시작한다.
 *
 * 릴스가 보이는 동안 소리를 낸다.
 */
class FakeInstagram : Activity() {
    private enum class Page { FEED, CLIPS, DIRECT, STORY, THREAD, VIEWER }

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
        stack += if (intent.getStringExtra("start") == "clips") Page.CLIPS else Page.FEED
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
            return startActivity(Intent(this, FakeModal::class.java).putExtras(intent))
        }
        stack += page
        render()
    }

    private fun tab(page: Page) {
        if (stubborn) return
        stack.clear()
        stack += Page.FEED
        if (page != Page.FEED) stack += page
        render()
    }

    private fun render() {
        val page = stack.last()
        val column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }
        val body = FrameLayout(this).apply { id = R.id.swipeable_tab_view_pager }
        column.addView(body, LinearLayout.LayoutParams(MATCH_PARENT, 0, 1f))
        when (page) {
            Page.FEED -> {
                // 옆 탭의 릴스 뷰어가 화면 밖에 그대로 붙어 있다.
                body.addView(viewer(loadMs = 0).apply { translationX = resources.displayMetrics.widthPixels.toFloat() })
                body.addView(list("피드", R.id.video_container, R.id.open_feed_reel to Page.VIEWER, R.id.open_story to Page.STORY))
            }

            Page.CLIPS -> body.addView(viewer(loadMs = 0))

            Page.VIEWER -> body.addView(openingViewer(intent))

            Page.DIRECT -> body.addView(list("메시지", View.NO_ID, R.id.open_thread to Page.THREAD))

            Page.THREAD -> body.addView(list("대화", View.NO_ID, R.id.open_dm_reel to Page.VIEWER))

            Page.STORY -> body.addView(
                FrameLayout(this).apply {
                    id = R.id.reel_viewer_root
                    addView(label("스토리", Color.DKGRAY).apply { id = R.id.reel_viewer_media_container })
                },
            )
        }
        if (page in setOf(Page.FEED, Page.CLIPS, Page.DIRECT)) column.addView(tabs(page))
        column.setPadding(0, 120, 0, 120)
        setContentView(column)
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

    private fun tabs(current: Page) = LinearLayout(this).apply {
        id = R.id.tab_bar
        listOf(R.id.feed_tab to Page.FEED, R.id.clips_tab to Page.CLIPS, R.id.direct_tab to Page.DIRECT).forEach { (tabId, page) ->
            addView(
                Button(context).apply {
                    id = tabId
                    text = resources.getResourceEntryName(tabId)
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
