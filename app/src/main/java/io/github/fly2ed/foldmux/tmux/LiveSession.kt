package io.github.fly2ed.foldmux.tmux

import com.termux.terminal.TerminalEmulator
import com.termux.terminal.TerminalOutput
import com.termux.terminal.TerminalSession
import com.termux.terminal.TerminalSessionClient
import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.data.TmuxWindow
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.InputStream
import java.io.OutputStream

/** pane 하나의 진짜 화면. tmux가 보내는 바이트를 Termux 에뮬레이터에 그대로 넣는다. */
class LivePane(val id: Int, cols: Int, rows: Int) {
    /** 에뮬레이터가 스스로 답하려는 바이트(커서 위치 질문 답 등)는 tmux가 이미 답하므로 버린다. 붙여넣기 때만 받는다. */
    internal var sink: ((ByteArray) -> Unit)? = null

    private val out = object : TerminalOutput() {
        override fun write(data: ByteArray, offset: Int, count: Int) { sink?.invoke(data.copyOfRange(offset, offset + count)) }
        override fun titleChanged(oldTitle: String?, newTitle: String?) {}
        override fun onCopyTextToClipboard(text: String?) {}
        override fun onPasteTextFromClipboard() {}
        override fun onBell() {}
        override fun onColorsChanged() {}
    }

    val emulator = TerminalEmulator(out, cols.coerceAtLeast(2), rows.coerceAtLeast(2), 10, 20, TRANSCRIPT_ROWS, QuietClient)

    /** 글을 넣고, 그 바람에 기록으로 밀려 올라간 줄 수를 [scrolled]에 더한다. [lock]을 잡고 부른다. */
    internal fun feed(data: ByteArray) {
        val before = emulator.screen.activeTranscriptRows
        emulator.append(data, data.size)
        val after = emulator.screen.activeTranscriptRows
        val rolled = emulator.scrollCounter
        emulator.clearScrollCounter()
        // 기록이 꽉 차면 줄 수는 그대로고 맨 위 줄이 버려진다. 그때는 넘어간 줄 수로 센다.
        scrolled += if (after > before) (after - before).toLong() else if (after == before && after >= TRANSCRIPT_ROWS - emulator.mRows) rolled.toLong() else 0L
    }

    companion object { const val TRANSCRIPT_ROWS = 5000 }

    /** 화면을 처음부터 다시 받는 동안은 false. 그 사이 오는 출력은 받은 화면에 이미 들어 있어 버린다. */
    @Volatile var ready = false
        internal set
    /** 화면을 다시 받기 시작할 때마다 오른다. 화면 쪽은 이 값이 바뀌면 기록 줄 수를 새로 센다. */
    @Volatile internal var generation = 0
    /** 안 보는 창이라 tmux에 출력을 멈춰 달라고 해 둔 상태. */
    @Volatile internal var paused = false
    /** 이 pane 화면이 바뀔 때마다 오른다. 이 pane을 그리는 화면만 다시 그린다. */
    val tick = MutableStateFlow(0L)
    /** 새 출력으로 기록에 밀려 올라간 줄 수(누적). 지나간 내용을 보는 화면이 이만큼 따라 올라가 보던 자리를 지킨다. */
    @Volatile var scrolled = 0L
        internal set
    var cols = cols; internal set
    var rows = rows; internal set

    /** 글을 넣거나 그릴 때 잡는 자물쇠. 읽는 스레드와 화면 스레드가 함께 쓴다. */
    val lock = Any()
}

private object QuietClient : TerminalSessionClient {
    override fun onTextChanged(changedSession: TerminalSession) {}
    override fun onTitleChanged(changedSession: TerminalSession) {}
    override fun onSessionFinished(finishedSession: TerminalSession) {}
    override fun onCopyTextToClipboard(session: TerminalSession, text: String?) {}
    override fun onPasteTextFromClipboard(session: TerminalSession?) {}
    override fun onBell(session: TerminalSession) {}
    override fun onColorsChanged(session: TerminalSession) {}
    override fun onTerminalCursorStateChange(state: Boolean) {}
    override fun getTerminalCursorStyle(): Int = TerminalEmulator.TERMINAL_CURSOR_STYLE_BLOCK
    override fun logError(tag: String?, message: String?) {}
    override fun logWarn(tag: String?, message: String?) {}
    override fun logInfo(tag: String?, message: String?) {}
    override fun logDebug(tag: String?, message: String?) {}
    override fun logVerbose(tag: String?, message: String?) {}
    override fun logStackTraceWithMessage(tag: String?, message: String?, e: Exception?) {}
    override fun logStackTrace(tag: String?, e: Exception?) {}
}

sealed interface LiveStatus {
    data object Connecting : LiveStatus
    data object Live : LiveStatus
    /** reason이 null이면 우리가 뗐거나 세션이 정상으로 끝난 경우. */
    data class Closed(val reason: String?, val sessionEnded: Boolean) : LiveStatus
}

/**
 * control mode로 붙은 세션 하나. 창·pane 구조를 tmux에서 받아 [windows]로 내보내고,
 * pane마다 [LivePane] 에뮬레이터를 둔다. 출력이 들어올 때마다 [tick]이 올라 화면이 다시 그려진다.
 *
 * 흐름(remux와 같은 순서):
 * 1. 붙으면 `%session-changed` → 창·pane 목록을 받는다.
 * 2. 새 pane은 커서·모드 상태와 화면(`capture-pane -e`)을 받아 에뮬레이터를 채운다. 그 사이 출력은 버린다.
 * 3. 그 뒤로는 `%output`을 그대로 넣는다. 배치가 바뀌면(`%layout-change`) 다시 목록을 받고 크기가 바뀐 pane은 2를 다시 한다.
 */
class LiveSession(
    input: InputStream,
    output: OutputStream,
    private val closer: () -> Unit = {},
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    /**
     * 크기·고정·ignore-size 명령은 이 한 줄로만 보낸다. 앱이 잠깐 멈췄다 켜질 때(접고 펼 때)
     * 놓아 주기와 다시 맞추기가 따로 달리면 순서가 뒤집혀 창이 컴퓨터 크기로 돌아가 버린다.
     */
    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    private val inOrder = Dispatchers.IO.limitedParallelism(1)
    val control = TmuxControl(input, output, ::onEvent, ::onClosed)

    private val panes = java.util.concurrent.ConcurrentHashMap<Int, LivePane>()
    val status = MutableStateFlow<LiveStatus>(LiveStatus.Connecting)
    val windows = MutableStateFlow<List<TmuxWindow>>(emptyList())
    val tick = MutableStateFlow(0L)
    /** pane 화면을 통째로 다시 받을 때마다 오른다(창 고르기 미리보기가 따라 그린다). */
    val snapshots = MutableStateFlow(0L)
    @Volatile var sessionName: String = ""
        private set
    @Volatile var version: String = ""
        private set

    private var refreshJob: Job? = null
    @Volatile private var clientSize: Pair<Int, Int>? = null
    private var exitReason: String? = null
    /** 응답이 없어 우리가 끊었을 때의 사유. 있으면 연결도 죽은 것으로 본다. */
    @Volatile var lostReason: String? = null
        private set

    fun pane(id: Int): LivePane? = panes[id]

    fun start() {
        control.start()
        scope.launch {
            while (isActive) {
                delay(4000)
                // 화면이 안 보이는 동안에는 묻지 않는다(배터리·데이터). 돌아오면 [setForeground]가 바로 한 번 받는다.
                if (status.value == LiveStatus.Live && foreground) refresh()
            }
        }
    }

    // ---- 읽는 스레드에서 불린다 ----

    private fun onEvent(ev: ControlEvent) {
        when (ev) {
            is ControlEvent.Output -> {
                val p = panes[ev.pane] ?: return
                if (!p.ready) return
                synchronized(p.lock) { p.feed(ev.data) }
                p.tick.value++
                tick.value++
            }
            is ControlEvent.SessionChanged -> {
                sessionName = ev.name
                status.value = LiveStatus.Live
                if (clientSize != null) { sizeInFlight = false; pushSize() }
                control.command("display-message -p ${TmuxControl.dq("#{version}")}") { if (!it.error) version = it.lines.firstOrNull().orEmpty() }
                // tmux 3.2부터: 받는 쪽이 이만큼 밀리면 tmux가 그 pane을 멈추고 알려 준다(밀린 출력을 끝없이 쌓아 보내지 않는다).
                // 옛 tmux는 오류로 답하고, 그때는 예전처럼 모든 pane을 그대로 받는다.
                control.command("refresh-client -f pause-after=$PAUSE_AFTER_SEC") { pausable = !it.error }
                refresh()
            }
            is ControlEvent.SessionRenamed -> { sessionName = ev.name; scheduleRefresh() }
            is ControlEvent.LayoutChange, is ControlEvent.WindowAdd, is ControlEvent.WindowClose,
            is ControlEvent.WindowRenamed, is ControlEvent.SessionWindowChanged, is ControlEvent.WindowPaneChanged,
            is ControlEvent.UnlinkedWindowClose -> scheduleRefresh()
            is ControlEvent.Exit -> exitReason = ev.reason
            is ControlEvent.Pause -> {
                val p = panes[ev.pane] ?: return
                // 우리가 멈춰 둔 pane이면 그대로 둔다. tmux가 밀려서 멈춘 pane만 다시 받는다.
                if (!p.paused) resume(p)
            }
            else -> {}
        }
    }

    private fun onClosed(error: Throwable?) {
        val lost = lostReason
        if (lost != null) {
            status.value = LiveStatus.Closed(lost, false)
            scope.cancel()
            return
        }
        val reason = exitReason
        // tmux는 세션이 없어지면 "%exit"만 보낸다. detach는 "detached"가 붙는다.
        val ended = error == null && reason == null
        status.value = LiveStatus.Closed(error?.message ?: reason?.takeUnless { it.startsWith("detached") }, ended)
        scope.cancel()
        control.shutdown(closer)
    }

    private fun scheduleRefresh() {
        if (refreshJob?.isActive == true) return
        refreshJob = scope.launch { delay(40); refresh() }
    }

    /** 창·pane 목록을 다시 받는다. 두 답이 오면(읽는 스레드) 구조를 맞추고 필요한 pane을 다시 채운다. */
    private fun refresh() {
        var wins: List<String> = emptyList()
        control.command("list-windows -F ${TmuxControl.dq("#{window_id} #{window_index} #{window_active} #{window_zoomed_flag} #{window_layout} #{window_visible_layout} #{window_name}")}") {
            if (!it.error) wins = it.lines
        }
        control.command("list-panes -s -F ${TmuxControl.dq("#{pane_id} #{window_id} #{pane_index} #{pane_active} #{pane_current_command} #{b:pane_current_path}")}") {
            if (!it.error) apply(wins, it.lines)
        }
    }

    private data class PaneInfo(val window: Int, val index: Int, val active: Boolean, val command: String, val dir: String)

    private fun apply(winLines: List<String>, paneLines: List<String>) {
        val info = paneLines.mapNotNull { l ->
            val w = l.split(' ', limit = 6)
            if (w.size < 5) return@mapNotNull null
            val id = w[0].drop(1).toIntOrNull() ?: return@mapNotNull null
            id to PaneInfo(w[1].drop(1).toIntOrNull() ?: -1, w[2].toIntOrNull() ?: 0, w[3] == "1", w[4], w.getOrElse(5) { "" })
        }.toMap()

        val result = mutableListOf<TmuxWindow>()
        val seen = mutableSetOf<Int>()
        val where = HashMap<Int, Int>()
        val fresh = mutableSetOf<Int>()
        val resized = mutableSetOf<Int>()
        for (l in winLines) {
            val w = l.split(' ', limit = 7)
            if (w.size < 6) continue
            val wid = w[0].drop(1).toIntOrNull() ?: continue
            val full = parseLayout(w[4]) ?: continue
            val visible = parseLayout(w[5]) ?: full
            // 확대(zoom) 중이면 보이는 배치에는 pane 하나만 있다. 크기는 보이는 쪽을 먼저 따른다.
            val sizes = (full.panes + visible.panes).associateBy { it.pane }
            for (rect in full.panes) {
                val r = sizes.getValue(rect.pane)
                seen += rect.pane
                where[rect.pane] = wid
                val p = panes[rect.pane]
                when {
                    p == null -> { panes[rect.pane] = LivePane(rect.pane, r.width, r.height); fresh += rect.pane }
                    p.cols != r.width || p.rows != r.height -> {
                        // 기록은 에뮬레이터가 새 폭에 맞춰 다시 접는다. 화면을 받는 일은 아래 [syncOutput]이 한다.
                        synchronized(p.lock) { p.emulator.resize(r.width, r.height, 10, 20); p.cols = r.width; p.rows = r.height }
                        p.tick.value++
                        resized += rect.pane
                    }
                }
            }
            // 자리 번호는 확대와 상관없이 전체 배치 기준으로 센다. 확대해도 같은 pane이 같은 번호를 갖게.
            val order = full.panes.sortedBy { info[it.pane]?.index ?: 0 }.mapIndexed { i, r -> r.pane to i }.toMap()
            // 화면은 0부터 센 자리 번호를 쓴다(pane-base-index와 상관없이).
            fun toPanes(rects: List<PaneRect>) = rects.map { rect ->
                val pi = info[rect.pane]
                Pane(
                    index = order[rect.pane] ?: 0,
                    title = pi?.dir?.ifEmpty { null } ?: pi?.command.orEmpty(),
                    program = pi?.command.orEmpty(),
                    lines = emptyList(),
                    left = rect.left, top = rect.top, width = rect.width, height = rect.height,
                    id = rect.pane,
                    active = pi?.active == true,
                )
            }.sortedBy { it.index }
            val shown = toPanes(visible.panes)
            result += TmuxWindow(
                index = w[1].toIntOrNull() ?: 0,
                name = w.getOrElse(6) { "" },
                panes = shown,
                cols = visible.cols, rows = visible.rows,
                id = wid,
                active = w[2] == "1",
                zoomed = w[3] == "1" && visible.panes.size == 1 && full.panes.size > 1,
                layout = toPanes(full.panes),
            )
        }
        (panes.keys - seen).forEach { panes.remove(it); historyJobs.remove(it)?.cancel() }
        paneWindow = where
        windows.value = result.sortedBy { it.index }
        syncOutput(fresh, resized)
        // 새 배치를 받았으니 크기가 아직 다르면 다시 맞출 수 있다.
        fitPendingSince = 0L
        tick.value++
        fitWindow()
    }

    /** pane id → 그 pane이 있는 창 id. [apply]가 채운다. */
    @Volatile private var paneWindow: Map<Int, Int> = emptyMap()
    /** tmux가 pane 멈추기(3.2부터)를 아는지. */
    @Volatile private var pausable = false
    /** 앱을 내려 둔 지 좀 됐으면 true. 그동안은 어떤 pane 출력도 받지 않는다. */
    @Volatile private var quiet = false
    private val outputLock = Any()
    private val historyJobs = java.util.concurrent.ConcurrentHashMap<Int, Job>()

    /** 이 기기가 지금 보여 주는 창. 없으면 -1. */
    private fun shownWindow(): Int {
        if (quiet) return -1
        val all = windows.value
        return (all.firstOrNull { it.id == viewing } ?: all.firstOrNull { it.active })?.id ?: -1
    }

    /**
     * 보는 창의 pane만 출력을 받는다. 다른 창의 pane은 tmux에 멈춰 달라고 하고(`pause`), 그 창으로 가면 화면을 새로 받는다.
     * `off`를 쓰지 않는 까닭: 붙어 있는 클라이언트가 모두 끄면 tmux가 그 pane을 아예 읽지 않아 안에서 도는 프로그램이 멈춘다.
     * 새로 생긴 pane([fresh])과 크기가 바뀐 pane([resized])의 화면도 여기서 받는다.
     */
    private fun syncOutput(fresh: Set<Int> = emptySet(), resized: Set<Int> = emptySet()) = synchronized(outputLock) {
        val shown = shownWindow()
        val where = paneWindow
        for (p in panes.values) {
            val hide = pausable && where[p.id] != shown
            when {
                hide && !p.paused -> {
                    p.paused = true
                    control.command("refresh-client -A '%${p.id}:pause'")
                    // 처음 본 pane은 지금 화면 한 장만 받아 둔다(창 고르기 미리보기, 그 창으로 갔을 때 빈 화면이 아니게).
                    if (p.id in fresh || p.id in resized) hydrate(p, history = false)
                }
                hide -> if (p.id in resized) hydrate(p, history = false)
                p.paused -> { p.paused = false; resume(p) }
                p.id in fresh -> hydrate(p)
                p.id in resized -> {
                    // 접고 펼 때는 크기가 잇달아 바뀐다. 보이는 화면만 바로 받고, 기록은 크기가 멈춘 뒤 한 번만 받는다.
                    hydrate(p, history = false)
                    historyJobs.remove(p.id)?.cancel()
                    historyJobs[p.id] = scope.launch { delay(HISTORY_SETTLE_MS); if (panes[p.id] === p && !p.paused) hydrate(p) }
                }
            }
        }
    }

    /** 멈춘 pane을 다시 받는다. 멈춘 동안의 출력은 tmux가 다시 보내 주지 않으니 화면을 새로 받는다. */
    private fun resume(p: LivePane) {
        p.ready = false
        control.command("refresh-client -A '%${p.id}:continue'")
        hydrate(p)
    }

    /** 안 보는 창의 pane 화면을 한 장씩 새로 받는다(창 고르기 미리보기). 출력은 계속 멈춰 둔다. */
    fun refreshHidden() = synchronized(outputLock) {
        panes.values.filter { it.paused }.forEach { hydrate(it, history = false) }
    }

    /**
     * pane 화면을 tmux에서 다시 받아 에뮬레이터를 채운다. 순서가 중요하다.
     * 명령들(대체 화면 뒤에 숨은 원래 화면, 기록 포함 현재 화면, 커서·모드 상태)을 잇달아 보내고
     * 마지막 답이 오는 순간 한꺼번에 넣는다. 그 전까지 온 출력은 받은 화면에 이미 들어 있으니 버린다.
     * [history]가 false면 보이는 화면만 받아 덮어쓰고 이 기기에 쌓인 기록은 그대로 둔다.
     */
    private fun hydrate(p: LivePane, history: Boolean = true) {
        p.ready = false
        val gen = synchronized(p.lock) { ++p.generation }
        if (history) historyJobs.remove(p.id)?.cancel()
        var saved: List<String>? = null
        var screen: List<String> = emptyList()
        if (history) control.command("capture-pane -p -e -N -a -q -t %${p.id}") { if (!it.error) saved = it.lines }
        control.command("capture-pane -p -e -N -q ${if (history) "-S -2000 " else ""}-t %${p.id}") { if (!it.error) screen = it.lines }
        control.command("display-message -p -t %${p.id} ${TmuxControl.dq(STATE_FORMAT)}") { r ->
            if (p.generation != gen) return@command
            val st = r.lines.firstOrNull()?.split(';').orEmpty()
            fun flag(i: Int) = st.getOrNull(i) == "1"
            val x = st.getOrNull(0)?.toIntOrNull() ?: 0
            val y = st.getOrNull(1)?.toIntOrNull() ?: 0
            val alt = flag(3)
            synchronized(p.lock) {
                val seq = StringBuilder("\u001b[0m")
                if (history) {
                    p.emulator.reset()
                    p.emulator.getScreen().clearTranscript()
                    seq.append("\u001b[H\u001b[2J")
                    if (alt) {
                        saved?.let { seq.append(it.takeLast(p.rows).joinToString("\r\n")) }
                        seq.append("\u001b[0m\u001b[?1049h\u001b[H\u001b[2J")
                        seq.append(screen.takeLast(p.rows).joinToString("\r\n"))
                    } else {
                        seq.append(screen.joinToString("\r\n"))
                    }
                } else {
                    if (alt != p.emulator.isAlternateBufferActive) seq.append(if (alt) "\u001b[?1049h" else "\u001b[?1049l")
                    // 스크롤 영역을 풀고 보이는 화면만 지운 뒤 다시 쓴다. 지운 줄은 기록으로 넘어가지 않는다.
                    seq.append("\u001b[r\u001b[H\u001b[2J")
                    seq.append(screen.takeLast(p.rows).joinToString("\r\n"))
                }
                seq.append("\u001b[0m")
                // 스크롤 영역은 커서를 맨 위로 옮기므로 커서보다 먼저 맞춘다.
                val top = st.getOrNull(11)?.toIntOrNull()
                val bottom = st.getOrNull(12)?.toIntOrNull()
                if (top != null && bottom != null && (top > 0 || bottom < p.rows - 1) && bottom > top) seq.append("\u001b[${top + 1};${bottom + 1}r")
                seq.append("\u001b[${y + 1};${x + 1}H")
                // 받는 동안 버린 출력에 모드 바꾸기가 있었을 수 있으니 켜진 것도 꺼진 것도 그대로 맞춘다.
                fun mode(code: String, on: Boolean) { seq.append("\u001b[?").append(code).append(if (on) 'h' else 'l') }
                // 마우스를 켠 프로그램(vim·htop 등)은 다시 붙어도 마우스를 계속 받게 한다.
                mode("1000", flag(9))
                mode("1002", flag(7) || flag(8))
                mode("1003", flag(7))
                mode("1006", flag(10))
                mode("1", flag(4))
                seq.append(if (flag(5)) "\u001b=" else "\u001b>")
                mode("2004", flag(6))
                mode("25", flag(2))
                val bytes = seq.toString().toByteArray(Charsets.UTF_8)
                p.emulator.append(bytes, bytes.size)
                // 다시 채우며 넘어간 줄은 새 출력이 아니다.
                p.emulator.clearScrollCounter()
            }
            p.ready = true
            p.tick.value++
            tick.value++
            snapshots.value++
        }
    }

    // ---- 화면에서 부른다 ----

    /** 바이트를 pane에 그대로 보낸다(키 입력). */
    fun sendBytes(pane: Int, bytes: ByteArray) {
        if (bytes.isEmpty()) return
        reclaimSize()
        synchronized(pendingKeys) {
            pendingKeys.getOrPut(pane) { java.io.ByteArrayOutputStream() }.write(bytes)
            if (flushScheduled) return
            flushScheduled = true
        }
        // 빠르게 친 글자는 아주 잠깐 모아 명령 하나로 보낸다(글자마다 send-keys가 하나씩 가지 않게).
        scope.launch { delay(8); flushKeys() }
    }

    private val pendingKeys = LinkedHashMap<Int, java.io.ByteArrayOutputStream>()
    private var flushScheduled = false

    private fun flushKeys() {
        val batch = synchronized(pendingKeys) {
            flushScheduled = false
            pendingKeys.mapValues { it.value.toByteArray() }.also { pendingKeys.clear() }
        }
        if (batch.isEmpty()) return
        batch.forEach { (pane, b) -> TmuxControl.sendKeysHex(pane, b).forEach { tmux(it) } }
    }

    /**
     * 키 하나. 화살표·Home·End는 프로그램이 "앱 커서 모드"를 켰으면 `ESC O` 꼴로 바꿔 보낸다(vim·less 등).
     */
    fun sendKey(pane: Int, seq: String) {
        val p = panes[pane]
        val app = p?.let { synchronized(it.lock) { it.emulator.isCursorKeysApplicationMode } } ?: false
        val s = if (app && seq.length == 3 && seq.startsWith("\u001b[") && seq[2] in "ABCDHF") "\u001bO" + seq[2] else seq
        sendBytes(pane, s.toByteArray(Charsets.UTF_8))
    }

    /** 여러 줄 글. 프로그램이 붙여넣기 표시(bracketed paste)를 켰으면 그 표시로 감싼다. */
    fun paste(pane: Int, text: String) {
        val p = panes[pane] ?: return sendBytes(pane, text.toByteArray(Charsets.UTF_8))
        val collected = java.io.ByteArrayOutputStream()
        synchronized(p.lock) {
            p.sink = { collected.write(it) }
            try { p.emulator.paste(text) } finally { p.sink = null }
        }
        sendBytes(pane, collected.toByteArray())
    }

    /**
     * 글을 붙여 넣고 tmux가 받은 걸 확인한 뒤 Enter를 따로 보낸다(remux와 같은 순서).
     * 같은 묶음으로 보내면 입력 칸이 있는 TUI 프로그램이 붙여넣기 중 Enter를 줄바꿈으로 받아 버린다.
     */
    suspend fun submit(pane: Int, text: String): Boolean {
        val p = panes[pane]
        val bytes = if (p == null) text.toByteArray(Charsets.UTF_8) else {
            val collected = java.io.ByteArrayOutputStream()
            synchronized(p.lock) {
                p.sink = { collected.write(it) }
                try { p.emulator.paste(text) } finally { p.sink = null }
            }
            collected.toByteArray()
        }
        reclaimSize()
        // 앞서 친 키와 같은 길로 보낸다. 명령은 부른 순서대로 나가므로 먼저 친 글자가 이 글 뒤로 밀리지 않는다.
        flushKeys()
        var ok = true
        for (cmd in TmuxControl.sendKeysHex(pane, bytes)) {
            ok = runCatching { !control.command(cmd).await().error }.getOrDefault(false) && ok
        }
        if (!ok) return false
        delay(150)
        sendKey(pane, "\r")
        return true
    }

    private val traceBuf = ArrayDeque<String>()

    /**
     * 개발용 빌드에서만 크기 맞추기 흐름을 서버의 `~/.cache/foldmux/size.log`에 남긴다.
     * 폰을 adb로 잇지 않아도 접고 펼 때 무엇이 오갔는지 볼 수 있게. 붙기 전 기록은 모아 뒀다가 붙으면 보낸다.
     */
    fun trace(msg: String) {
        if (!traceOn) return
        val clean = msg.replace(Regex("[^A-Za-z0-9 =:,._@%>!-]"), "_")
        val line = "${System.currentTimeMillis() % 100_000_000} $clean"
        val out = synchronized(traceBuf) {
            traceBuf.addLast(line)
            while (traceBuf.size > 200) traceBuf.removeFirst()
            if (status.value != LiveStatus.Live) return
            traceBuf.toList().also { traceBuf.clear() }
        }
        val body = out.joinToString(" ") { "\"$it\"" }
        control.command("run-shell -b 'mkdir -p ~/.cache/foldmux; printf \"%s\\n\" $body >> ~/.cache/foldmux/size.log'")
    }

    /** 이 기기에서 보이는 글자 칸 수를 tmux에 알린다. 같은 값이면 다시 보내지 않는다. */
    fun resize(cols: Int, rows: Int) {
        if (cols < 10 || rows < 4) return
        val v = cols to rows
        trace("resize ${cols}x$rows had=${clientSize?.first}x${clientSize?.second} fg=$foreground st=${status.value.javaClass.simpleName}")
        if (v == clientSize) return
        clientSize = v
        // 화면 스레드에서 불려도 네트워크 쓰기는 IO 스레드에서 한다(메인 스레드에서 쓰면 앱이 죽는다).
        if (status.value == LiveStatus.Live) scope.launch(inOrder) { pushSize() }
    }

    @Volatile private var sizeInFlight = false

    /**
     * 크기는 한 번에 하나만 보낸다. 접었다 펴는 동안 크기가 여러 번 바뀌어도 답을 받은 뒤 마지막 값만 다시 보낸다
     * (중간 크기들이 tmux에 쌓여 화면이 여러 번 다시 그려지는 일을 막는다).
     */
    @Synchronized private fun pushSize() {
        if (sizeInFlight) return
        val sent = clientSize ?: return
        sizeInFlight = true
        fitPendingSince = 0L
        control.command("refresh-client -C ${sent.first}x${sent.second}") {
            synchronized(this) { sizeInFlight = false }
            if (clientSize != sent) pushSize() else fitWindow()
        }
    }

    /** 창 크기 맞추기를 보내고 아직 새 배치를 받지 못했으면 그때 시각. 0이면 보낼 수 있다. */
    @Volatile private var fitPendingSince = 0L

    /** 이 기기 크기로 고정해 둔 창. -1이면 없다. */
    @Volatile private var pinned = -1

    /** 앱이 화면에 보이는 동안만 true. 뒤로 가면 창을 놓아 준다. */
    @Volatile private var foreground = true

    /**
     * 보고 있는 창을 이 기기 크기로 고정한다(`resize-window`). 같은 세션을 컴퓨터에서 보고 있으면
     * 그쪽은 이 크기만큼만 쓰고 나머지는 점으로 채워진다. tmux 설정(window-size)은 건드리지 않고 이 창에만 건다.
     * 서버 전체를 smallest로 바꾸지 않는 까닭은 오래 붙어 있는 다른 작은 클라이언트까지 크기에 끼어들기 때문이다.
     * 크기가 이미 같으면 보내지 않고, 보낸 뒤 새 배치를 받기 전까지는 다시 보내지 않는다.
     */
    fun fitWindow() {
        val (cols, rows) = clientSize ?: return
        if (status.value != LiveStatus.Live || !foreground) return
        val all = windows.value
        val win = all.firstOrNull { it.id == viewing } ?: all.firstOrNull { it.active } ?: return
        if (win.id < 0) return
        if (win.id == pinned && win.cols == cols && win.rows == rows) return
        val now = System.currentTimeMillis()
        val since = fitPendingSince
        // 답이 오지 않거나 배치가 바뀌지 않는 경우에 묶여 있지 않게 몇 초 뒤에는 풀어 준다.
        if (since != 0L && now - since < 3000) return
        fitPendingSince = now
        trace("fit @${win.id} ${win.cols}x${win.rows} to ${cols}x$rows pinned=$pinned")
        val old = pinned
        pinned = win.id
        scope.launch(inOrder) {
            if (old >= 0 && old != win.id) unpinWindow(old)
            control.command("resize-window -t @${win.id} -x $cols -y $rows") { scheduleRefresh() }
        }
    }

    /**
     * 글을 보내기 직전에 보고 있는 창이 이 기기 크기인지 본다. 다르면(접었다 폈거나 다른 기기가 크기를 가져갔으면) 다시 맞춘다.
     * remux가 입력 전에 화면 크기를 되찾는 것과 같다. 맞추기가 이미 진행 중이면 [fitWindow]가 알아서 건너뛴다.
     */
    private fun reclaimSize() {
        val (cols, rows) = clientSize ?: return
        if (!foreground || status.value != LiveStatus.Live) return
        val all = windows.value
        val win = all.firstOrNull { it.id == viewing } ?: all.firstOrNull { it.active } ?: return
        if (win.cols != cols || win.rows != rows) fitWindow()
    }

    /** 고정을 풀고 창을 붙어 있는 가장 큰 화면 크기로 돌린 뒤, 원래 tmux 설정을 따르게 한다. */
    private fun unpinWindow(id: Int) {
        control.command("resize-window -t @$id -A")
        control.command("set-option -wu -t @$id window-size")
    }

    private fun unpin() {
        val old = pinned
        if (old < 0) return
        pinned = -1
        unpinWindow(old)
    }

    /** 지금 이 세션을 보여 주고 있는 화면들. 하나라도 있으면 [foreground]. */
    private val viewers = mutableSetOf<Any>()
    private var idleJob: Job? = null

    /**
     * 화면 [owner]가 이 세션을 보여 주는지. 뒤로 가면 창 고정을 풀고 이 기기 크기는 tmux가 무시하게 해서(`ignore-size`)
     * 컴퓨터가 원래 크기를 되찾는다. 돌아오면 다시 이 기기 크기로 맞춘다.
     * 화면이 바뀌는 동안에는 새 화면이 먼저 켜지고 옛 화면이 나중에 닫힐 수 있다. 화면마다 따로 세어야
     * 옛 화면이 닫히면서 새 화면의 크기 맞추기까지 꺼 버리지 않는다.
     */
    fun setForeground(owner: Any, on: Boolean) {
        val now = synchronized(viewers) { if (on) viewers.add(owner) else viewers.remove(owner); viewers.isNotEmpty() }
        trace("fg owner=${owner.hashCode()} on=$on now=$now was=$foreground")
        if (foreground == now) return
        val wake = synchronized(viewers) {
            foreground = now
            idleJob?.cancel()
            // 앱을 내려 두면 잠시 뒤 출력 받기를 멈추고, 더 오래 두면 연결을 닫는다(배터리·데이터). 돌아오면 화면이 다시 붙는다.
            idleJob = if (now) null else scope.launch {
                delay(QUIET_AFTER_MS)
                synchronized(viewers) { if (foreground) return@launch; quiet = true }
                syncOutput()
                delay(CLOSE_AFTER_MS - QUIET_AFTER_MS)
                if (!foreground) drop(IDLE_CLOSED)
            }
            (now && quiet).also { if (it) quiet = false }
        }
        if (wake) syncOutput()
        if (status.value != LiveStatus.Live) return
        scope.launch(inOrder) {
            if (now) {
                control.command("refresh-client -f !ignore-size")
                fitPendingSince = 0L
                fitWindow()
                // 안 보이는 동안 묻지 않았으니 돌아오면 창·pane 목록을 바로 다시 받는다.
                scheduleRefresh()
            } else {
                control.command("refresh-client -f ignore-size")
                unpin()
            }
        }
    }

    /**
     * 명령 하나를 보낸다. 어느 스레드에서 불러도 되고(쓰기는 [TmuxControl]의 쓰기 스레드가 한다) 부른 순서대로 나간다.
     * 끊긴 뒤에 불려도 조용히 버려진다.
     */
    fun tmux(cmd: String) { runCatching { control.command(cmd) } }
    /** 이 기기가 보고 있는 창. 크기를 맞출 때 tmux의 현재 창이 아니라 이 창을 본다. */
    @Volatile private var viewing = -1
    fun selectWindow(window: Int) {
        viewing = window
        tmux("select-window -t @$window")
        // 새 배치를 기다리지 않고 바로 그 창 pane을 받기 시작한다.
        syncOutput()
    }
    fun selectPane(pane: Int) = tmux("select-pane -t %$pane")
    fun newWindow() = tmux("new-window")
    fun split(pane: Int, sideBySide: Boolean) = tmux("split-window ${if (sideBySide) "-h" else "-v"} -t %$pane")
    fun toggleZoom(pane: Int) = tmux("resize-pane -Z -t %$pane")
    /** 이 pane을 창 전체로 키운다. 이미 다른 pane이 커져 있으면 확대를 유지한 채 이 pane으로 바꾼다. */
    fun zoomTo(pane: Int) = tmux("if-shell -F -t %$pane '#{window_zoomed_flag}' 'select-pane -Z -t %$pane' 'resize-pane -Z -t %$pane'")
    /** 창이 확대돼 있으면 원래 배치로 돌린다. */
    fun unzoom(pane: Int) = tmux("if-shell -F -t %$pane '#{window_zoomed_flag}' 'resize-pane -Z -t %$pane'")
    /** pane 크기를 칸 수로 정한다. sideBySide면 너비(-x), 아니면 높이(-y). */
    fun resizePane(pane: Int, sideBySide: Boolean, size: Int) = tmux("resize-pane -t %$pane ${if (sideBySide) "-x" else "-y"} $size")

    /**
     * 위아래로 끈 만큼 프로그램에 스크롤을 보낸다. 마우스를 켠 프로그램에만 휠 신호로 보낸다(remux와 같은 순서).
     * 아니면 false를 돌려주고 화면은 이 기기에 남은 기록으로 스크롤한다. 키 입력은 보내지 않는다.
     */
    fun scrollProgram(pane: Int, up: Boolean, count: Int, col: Int, row: Int): Boolean {
        val p = panes[pane] ?: return false
        val mouse = synchronized(p.lock) { p.emulator.isMouseTrackingActive }
        when {
            mouse -> {
                val collected = java.io.ByteArrayOutputStream()
                synchronized(p.lock) {
                    p.sink = { collected.write(it) }
                    try {
                        val btn = if (up) TerminalEmulator.MOUSE_WHEELUP_BUTTON else TerminalEmulator.MOUSE_WHEELDOWN_BUTTON
                        repeat(count.coerceIn(1, 20)) { p.emulator.sendMouseEvent(btn, col + 1, row + 1, true) }
                    } finally { p.sink = null }
                }
                sendBytes(pane, collected.toByteArray())
            }
            // 대체 화면이어도 마우스를 안 켠 프로그램에는 화살표를 보내지 않는다.
            // 입력 칸이 있는 TUI 프로그램은 위 화살표를 "이전 명령 불러오기"로 받아 버린다.
            else -> return false
        }
        return true
    }

    /** 마우스를 켠 프로그램이면 누른 칸에 왼쪽 클릭(누름·뗌)을 보내고 true. 아니면 false. */
    fun click(pane: Int, col: Int, row: Int): Boolean {
        val p = panes[pane] ?: return false
        val collected = java.io.ByteArrayOutputStream()
        synchronized(p.lock) {
            if (!p.emulator.isMouseTrackingActive) return false
            p.sink = { collected.write(it) }
            try {
                p.emulator.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, col + 1, row + 1, true)
                p.emulator.sendMouseEvent(TerminalEmulator.MOUSE_LEFT_BUTTON, col + 1, row + 1, false)
            } finally { p.sink = null }
        }
        sendBytes(pane, collected.toByteArray())
        return true
    }

    /** 앱으로 돌아왔을 때 연결이 살아 있는지 짧게 묻는다. 시간 안에 답이 없으면 false. */
    suspend fun probe(timeoutMs: Long = 2000): Boolean {
        if (control.closed) return false
        // 화면 스레드에서 불려도 쓰기는 IO 스레드에서. 화면 스레드에서 쓰면 안드로이드가 막아 늘 실패로 나온다.
        return withTimeoutOrNull(timeoutMs) {
            runCatching { !withContext(Dispatchers.IO) { control.command("display-message -p x") }.await().error }.getOrDefault(false)
        } ?: false
    }

    /** 죽은 연결을 버린다. 바로 끊긴 상태로 바꾸고, 닫기는 뒤에서 한다(죽은 연결은 닫다가 멈출 수 있다). */
    fun drop(reason: String) {
        if (lostReason != null) return
        lostReason = reason
        status.value = LiveStatus.Closed(reason, false)
        Thread { control.shutdown(closer) }.start()
    }

    /** 세션은 서버에 그대로 두고 연결만 끊는다. */
    fun close() {
        if (control.closed) return
        // 떠나기 전에 창 고정을 풀어 컴퓨터가 원래 크기를 되찾게 한다. 어느 스레드에서 불려도 쓰기는 IO 스레드에서.
        scope.launch {
            runCatching { unpin(); control.detach() }
            delay(1500)
            if (!control.closed) control.shutdown(closer)
        }
    }

    companion object {
        /** 개발용 빌드에서 켠다. [trace] 참고. */
        @Volatile var traceOn = false

        /** 받는 쪽이 이만큼(초) 밀리면 tmux가 그 pane을 멈춘다. */
        const val PAUSE_AFTER_SEC = 5
        /** 크기가 이만큼 그대로면 기록까지 다시 받는다. */
        const val HISTORY_SETTLE_MS = 600L
        /** 앱을 내린 뒤 출력 받기를 멈추기까지. 접고 펴는 동안의 짧은 멈춤에는 걸리지 않게 넉넉히 둔다. */
        const val QUIET_AFTER_MS = 30_000L
        /** 앱을 내린 뒤 연결을 닫기까지. */
        const val CLOSE_AFTER_MS = 5 * 60_000L
        const val IDLE_CLOSED = "쉬는 동안 연결을 닫았어요"

        // 0 cursor_x, 1 cursor_y, 2 cursor_flag, 3 alternate_on, 4 keypad_cursor_flag, 5 keypad_flag, 6 bracketed_paste,
        // 7 mouse_all, 8 mouse_button, 9 mouse_standard, 10 mouse_sgr, 11 scroll_region_upper, 12 scroll_region_lower
        const val STATE_FORMAT = "#{cursor_x};#{cursor_y};#{cursor_flag};#{alternate_on};#{keypad_cursor_flag};#{keypad_flag};#{bracketed_paste};" +
            "#{mouse_all_flag};#{mouse_button_flag};#{mouse_standard_flag};#{mouse_sgr_flag};#{scroll_region_upper};#{scroll_region_lower}"
    }
}
