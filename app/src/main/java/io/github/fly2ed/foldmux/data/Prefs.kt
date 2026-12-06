package io.github.fly2ed.foldmux.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import io.github.fly2ed.foldmux.ui.components.KeyCatalog

/** 링크를 누르면 어디서 열지. */
enum class LinkTarget { Ask, Chrome, Preview }

/** 화면에서 바로 바뀌어야 하는 설정. 값을 바꾸면 곧바로 저장한다. */
class Prefs(context: Context) {
    private val sp = context.getSharedPreferences("prefs", Context.MODE_PRIVATE)

    private fun keys(name: String, default: List<String>): List<String> =
        sp.getString(name, null)?.split(',')?.filter { KeyCatalog.byId(it) != null }?.takeIf { it.isNotEmpty() } ?: default

    var foldedKeys by mutableStateOf(keys("keys.folded", KeyCatalog.defaultFolded))
        private set
    var unfoldedKeys by mutableStateOf(keys("keys.unfolded", KeyCatalog.defaultUnfolded))
        private set

    fun setKeys(unfolded: Boolean, ids: List<String>) {
        if (unfolded) unfoldedKeys = ids else foldedKeys = ids
        sp.edit().putString(if (unfolded) "keys.unfolded" else "keys.folded", ids.joinToString(",")).apply()
    }

    fun resetKeys(unfolded: Boolean) =
        setKeys(unfolded, if (unfolded) KeyCatalog.defaultUnfolded else KeyCatalog.defaultFolded)

    var terminalSize by mutableIntStateOf(sp.getInt("term.size", 12))
        private set
    fun updateTerminalSize(v: Int) { terminalSize = v.coerceIn(6, 18); sp.edit().putInt("term.size", terminalSize).apply() }

    var terminalFont by mutableStateOf(io.github.fly2ed.foldmux.ui.components.TermFont.of(sp.getString("term.font", null)))
        private set
    fun updateTerminalFont(v: io.github.fly2ed.foldmux.ui.components.TermFont) {
        terminalFont = v; sp.edit().putString("term.font", v.name).apply()
    }

    var linkTarget by mutableStateOf(runCatching { LinkTarget.valueOf(sp.getString("link", "Ask")!!) }.getOrDefault(LinkTarget.Ask))
        private set
    fun updateLinkTarget(v: LinkTarget) { linkTarget = v; sp.edit().putString("link", v.name).apply() }

    /** localhost가 아닌 바깥 링크. Chrome은 폰 기본 브라우저로 연다는 뜻. */
    var outsideLinkTarget by mutableStateOf(runCatching { LinkTarget.valueOf(sp.getString("link.outside", "Ask")!!) }.getOrDefault(LinkTarget.Ask))
        private set
    fun updateOutsideLinkTarget(v: LinkTarget) { outsideLinkTarget = v; sp.edit().putString("link.outside", v.name).apply() }

    private fun flag(name: String, default: Boolean) = sp.getBoolean(name, default)
    private fun saveFlag(name: String, v: Boolean) = sp.edit().putBoolean(name, v).apply()

    var keyBarOnOpen by mutableStateOf(flag("keybar.open", false)); private set
    fun updateKeyBarOnOpen(v: Boolean) { keyBarOnOpen = v; saveFlag("keybar.open", v) }

    /** 펼친 화면에서 고르지 않은 pane 글자를 흐리게. 끄면 모두 밝게 두고 고른 pane만 테두리로 표시한다. */
    var dimOtherPanes by mutableStateOf(flag("pane.dim", false)); private set
    fun updateDimOtherPanes(v: Boolean) { dimOtherPanes = v; saveFlag("pane.dim", v) }

    var zoomOnFolded by mutableStateOf(flag("zoom.folded", true)); private set
    fun updateZoomOnFolded(v: Boolean) { zoomOnFolded = v; saveFlag("zoom.folded", v) }

    var notifyApproval by mutableStateOf(flag("notify.approval", true)); private set
    fun updateNotifyApproval(v: Boolean) { notifyApproval = v; saveFlag("notify.approval", v) }

    var notifyDone by mutableStateOf(flag("notify.done", false)); private set
    fun updateNotifyDone(v: Boolean) { notifyDone = v; saveFlag("notify.done", v) }

    // 창마다 폰에서 골라 볼 pane 번호. 키는 "view.<세션>.<창>", 값은 "0,2"처럼 고른 순서.
    private val views = mutableStateMapOf<String, List<Int>>().apply {
        sp.all.forEach { (k, v) ->
            if (k.startsWith("view.") && v is String) put(k, v.split(',').mapNotNull { it.toIntOrNull() })
        }
    }

    fun paneView(session: String, window: Int): List<Int> = views["view.$session.$window"].orEmpty()

    fun setPaneView(session: String, window: Int, picks: List<Int>) {
        val k = "view.$session.$window"
        if (picks.isEmpty()) { views.remove(k); sp.edit().remove(k).apply() }
        else { views[k] = picks; sp.edit().putString(k, picks.joinToString(",")).apply() }
    }

    // 세션마다 마지막으로 보던 창, 창마다 마지막으로 보던 pane(tmux id). 다시 들어오면 그 자리에서 연다.
    fun lastWindow(session: String): Int? = sp.getInt("last.win.$session", -1).takeIf { it >= 0 }
    fun lastPane(session: String, window: Int): Int? = sp.getInt("last.pane.$session.$window", -1).takeIf { it >= 0 }
    fun saveLastView(session: String, window: Int, pane: Int) {
        if (lastWindow(session) == window && lastPane(session, window) == pane) return
        sp.edit().putInt("last.win.$session", window).putInt("last.pane.$session.$window", pane).apply()
    }

    // 사이드바·홈의 세션 순서. 키("서버/이름")를 줄바꿈으로 이어 저장한다(세션 이름에 쉼표가 올 수 있다).
    var sessionOrder by mutableStateOf(sp.getString("session.order", null)?.split('\n')?.filter { it.isNotEmpty() }.orEmpty())
        private set
    fun updateSessionOrder(keys: List<String>) {
        sessionOrder = keys.distinct()
        sp.edit().putString("session.order", sessionOrder.joinToString("\n")).apply()
    }

    /** 저장한 순서대로. 순서에 없는 세션(새로 생긴 세션)은 원래 순서 그대로 뒤에 붙는다. */
    fun <T> ordered(items: List<T>, key: (T) -> String): List<T> {
        val at = sessionOrder.withIndex().associate { it.value to it.index }
        return items.withIndex().sortedBy { (i, it) -> at[key(it)] ?: (sessionOrder.size + i) }.map { it.value }
    }

    /** 이름을 바꾼 세션의 순서 자리를 그대로 잇는다. */
    fun renameInOrder(old: String, new: String) {
        if (old in sessionOrder) updateSessionOrder(sessionOrder.map { if (it == old) new else it })
    }

    var vibrate by mutableStateOf(flag("vibrate", true)); private set
    fun updateVibrate(v: Boolean) { vibrate = v; saveFlag("vibrate", v) }
}

val LocalPrefs = staticCompositionLocalOf<Prefs> { error("Prefs가 없어요") }
