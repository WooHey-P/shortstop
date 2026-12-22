package fixture

import android.app.Activity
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
 * - `hideSelected`: 탭이 선택 여부를 알리지 않는 경우.
 * - `stubborn`: 뒤로 가기도 탭도 듣지 않는 경우.
 */
class FakeInstagram : Activity() {
    private enum class Page { FEED, CLIPS, DIRECT, STORY, THREAD, VIEWER }

    private val stack = ArrayDeque<Page>()
    private var hideSelected = false
    private var stubborn = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        start(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        start(intent)
    }

    private fun start(intent: Intent) {
        hideSelected = intent.getBooleanExtra("hideSelected", false)
        stubborn = intent.getBooleanExtra("stubborn", false)
        stack.clear()
        stack += if (intent.getStringExtra("start") == "clips") Page.CLIPS else Page.FEED
        render()
    }

    @Deprecated("테스트 앱이라 단순한 쪽을 쓴다")
    override fun onBackPressed() {
        if (stubborn && stack.last() in setOf(Page.CLIPS, Page.VIEWER)) return
        if (stack.size == 1) return finish()
        stack.removeLast()
        render()
    }

    private fun open(page: Page) {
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
                body.addView(viewer().apply { translationX = resources.displayMetrics.widthPixels.toFloat() })
                body.addView(list("피드", R.id.video_container, R.id.open_feed_reel to Page.VIEWER, R.id.open_story to Page.STORY))
            }

            Page.CLIPS, Page.VIEWER -> body.addView(viewer())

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
    }

    private fun viewer() = FrameLayout(this).apply {
        id = R.id.root_clips_layout
        addView(FrameLayout(context).apply {
            id = R.id.clips_viewer_view_pager
            addView(label("릴스", Color.BLACK).apply { id = R.id.clips_video_container })
        })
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

    private fun label(content: String, background: Int) = TextView(this).apply {
        text = content
        textSize = 40f
        gravity = Gravity.CENTER
        setTextColor(Color.WHITE)
        setBackgroundColor(background)
        layoutParams = FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT)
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
