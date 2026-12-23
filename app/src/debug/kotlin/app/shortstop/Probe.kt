package app.shortstop

import android.accessibilityservice.AccessibilityService
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.pm.PackageManager
import android.content.res.Resources
import android.graphics.Rect
import android.os.SystemClock
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import app.shortstop.core.Target
import app.shortstop.ui.LinkRow
import app.shortstop.ui.Passage

/**
 * 사용자가 누른 뒤 3분 동안만 Instagram 화면의 구조를 메모리에 적는다. debug 빌드에만 있다.
 * 글자, 설명, 이름, 이미지는 읽지 않는다. id도 Instagram 설치 파일의 자원 목록에 있는 이름만 적는다.
 * 실행 중에 만든 글자가 id 자리에 들어올 수 있기 때문이다.
 */
object Probe {
    private const val RECORD_MS = 180_000L
    private const val SNAPSHOT_EVERY_MS = 500L
    private const val MAX_NODES = 1_500

    /** 클립보드로 한 번에 넘길 수 있는 크기보다 작게 둔다. */
    private const val MAX_CHARS = 200_000

    private val log = StringBuilder()
    private val knownIds = mutableMapOf<String, Boolean>()
    private var resources: Resources? = null
    private var startedAt = 0L
    private var snapshotAt = 0L
    private var lastTree = ""

    var isStarted by mutableStateOf(false)
        private set
    var size by mutableIntStateOf(0)
        private set

    fun start(context: Context) {
        clear()
        resources = try {
            context.packageManager.getResourcesForApplication(Target.INSTAGRAM.packageName)
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
        startedAt = SystemClock.elapsedRealtime()
        isStarted = true
    }

    fun clear() {
        log.clear()
        size = 0
        lastTree = ""
        isStarted = false
    }

    fun copy(context: Context) {
        isStarted = false
        context.getSystemService(ClipboardManager::class.java).setPrimaryClip(ClipData.newPlainText("shortstop", log.toString()))
    }

    fun onEvent(event: AccessibilityEvent) = note {
        "event ${AccessibilityEvent.eventTypeToString(event.eventType)} change=${event.contentChangeTypes}"
    }

    fun onLook(service: AccessibilityService) {
        val now = SystemClock.elapsedRealtime()
        if (!isRecording() || !service.store.saved.value.coversAgreed || now - snapshotAt < SNAPSHOT_EVERY_MS) return
        snapshotAt = now
        val tree = StringBuilder()
        service.windows.forEach { window ->
            tree.append("window ${window.id} type=${window.type} layer=${window.layer} focus=${window.isFocused} ${Rect().also(window::getBoundsInScreen).toShortString()}\n")
            val root = window.root?.takeIf { it.packageName == Target.INSTAGRAM.packageName } ?: return@forEach
            tree.add(root, depth = 1, left = intArrayOf(MAX_NODES))
        }
        if (tree.toString() == lastTree) return
        lastTree = tree.toString()
        note { "screen\n$lastTree" }
    }

    fun note(what: () -> String) {
        if (!isRecording()) return
        log.append(SystemClock.elapsedRealtime() - startedAt).append(' ').append(what()).append('\n')
        if (log.length > MAX_CHARS) log.delete(0, log.length - MAX_CHARS)
        size = log.length
    }

    private fun isRecording(): Boolean {
        if (isStarted && SystemClock.elapsedRealtime() - startedAt >= RECORD_MS) isStarted = false
        return isStarted
    }

    private fun StringBuilder.add(node: AccessibilityNodeInfo, depth: Int, left: IntArray) {
        if (left[0]-- <= 0 || !node.isVisibleToUser) return
        val id = node.viewIdResourceName?.let(::safeId)
        if (id != null || node.isScrollable) {
            append(" ".repeat(depth)).append(id ?: "-").append(' ').append(node.className?.toString()?.substringAfterLast('.'))
            append(' ').append(Rect().also(node::getBoundsInScreen).toShortString())
            if (node.isSelected) append(" selected")
            if (node.isScrollable) append(" scrollable")
            append('\n')
        }
        for (i in 0 until node.childCount) node.getChild(i)?.let { add(it, depth + 1, left) }
    }

    private fun safeId(full: String): String {
        val name = full.substringAfter(":id/", "")
        val isKnown = knownIds.getOrPut(full) { name.isNotEmpty() && resources.hasId(name) }
        return if (isKnown) name else "?"
    }

    @Suppress("DiscouragedApi") // 이름이 자원 목록에 있는지 묻는 다른 방법이 없다.
    private fun Resources?.hasId(name: String) = this != null && getIdentifier(name, "id", Target.INSTAGRAM.packageName) != 0
}

@Composable
fun ProbeEntry() {
    val context = LocalContext.current
    Passage(R.string.probe_title, R.string.probe_body)
    val saved by context.store.saved.collectAsState()
    if (!saved.coversAgreed) return
    if (Probe.isStarted) {
        LinkRow(stringResource(R.string.probe_copy), { Probe.copy(context) }, stringResource(R.string.probe_recording, Probe.size))
        return
    }
    LinkRow(stringResource(R.string.probe_start), { Probe.start(context.applicationContext) })
    if (Probe.size == 0) return
    LinkRow(stringResource(R.string.probe_copy), { Probe.copy(context) }, stringResource(R.string.probe_kept, Probe.size))
    LinkRow(stringResource(R.string.probe_clear), Probe::clear)
}
