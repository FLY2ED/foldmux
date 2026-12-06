package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.layout.widthIn
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.composed
import androidx.activity.compose.BackHandler
import android.widget.Toast
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.togetherWith
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import io.github.fly2ed.foldmux.ui.components.fitFont
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.platform.LocalConfiguration
import io.github.fly2ed.foldmux.ui.components.PickedGrid
import io.github.fly2ed.foldmux.ui.components.pickedLayout
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import io.github.fly2ed.foldmux.data.Prefs
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.LinkTarget
import io.github.fly2ed.foldmux.data.LocalPrefs
import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.data.Session
import io.github.fly2ed.foldmux.data.TmuxWindow
import io.github.fly2ed.foldmux.ui.components.FakeTerminal
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.GlassTabs
import io.github.fly2ed.foldmux.ui.components.IconButton
import io.github.fly2ed.foldmux.ui.components.KeyBar
import io.github.fly2ed.foldmux.ui.components.KeyCatalog
import io.github.fly2ed.foldmux.ui.components.LiveDot
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.ModifierKeys
import io.github.fly2ed.foldmux.ui.components.Sidebar
import io.github.fly2ed.foldmux.ui.components.SidebarWindows
import io.github.fly2ed.foldmux.ui.components.StatusTab
import io.github.fly2ed.foldmux.ui.components.TmuxLayout
import io.github.fly2ed.foldmux.ui.components.PaneDividers
import io.github.fly2ed.foldmux.ui.components.TouchMin
import io.github.fly2ed.foldmux.ui.components.glass
import io.github.fly2ed.foldmux.ui.components.glassSource
import io.github.fly2ed.foldmux.ui.components.sharedSession
import io.github.fly2ed.foldmux.ui.components.rememberRouteSettled
import io.github.fly2ed.foldmux.ui.theme.Fm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import io.github.fly2ed.foldmux.ssh.ConnectError
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.currentStateAsState
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.layout.onSizeChanged
import io.github.fly2ed.foldmux.data.Attach
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.data.Net
import io.github.fly2ed.foldmux.tmux.LiveSession
import io.github.fly2ed.foldmux.tmux.LiveStatus
import io.github.fly2ed.foldmux.ui.components.LiveTerminal
import io.github.fly2ed.foldmux.ui.components.gridFor
import io.github.fly2ed.foldmux.ui.components.rememberCellSize

/** pane 사이 틈. tmux 경계선처럼 1px 남짓. */
private val PaneGap = 0.5.dp

/** pane 묶음 바깥 모서리. 폴드 화면 모서리처럼 작게. */
private val GridCorner = 8.dp

/** pane 하나하나의 모서리. 맞붙는 곳도 둥글게. */
private val PaneCorner = 6.dp

/** 떠 있는 탭·Dock에 맨 아래 줄이 가리지 않게 띄우는 높이. 접으면 탭과 Dock이 두 줄, 펼치면 한 줄. */
private val CompactInset = 104.dp
private val SidebarWidth = 208.dp
private val ExpandedInset = 60.dp

/** 창 맨 아래에 닿는 pane인지. 떠 있는 바가 그 pane 위에만 걸친다. */
private fun touchesBottom(p: Pane, win: TmuxWindow): Boolean =
    win.rows <= 0 || p.height <= 0 || p.top + p.height >= win.rows

/** 터미널 위에 겹쳐 뜨는 시트. */
private enum class TermSheet { None, Panes, Windows, Keys, Compose, NewSession }

/**
 * S8 터미널. 접으면 pane 하나씩, 펼치면 tmux가 나눈 모양 그대로. 반쯤 접어도 펼친 화면을 그대로 넓게 쓴다.
 * demo는 화면 모음에서 특정 상태로 바로 열 때 쓴다.
 */
@Composable
fun TerminalScreen(
    overview: Session,
    expanded: Boolean,
    demo: String,
    sidebarOpen: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit,
    onOpenSession: (String) -> Unit,
    onServer: (String) -> Unit,
    onPreviewFull: (String) -> Unit,
    onPro: () -> Unit,
) {
    val c = Fm.colors
    val prefs = LocalPrefs.current
    // 예시 화면(화면 모음, 서버 없음)이 아니면 실제 세션에 control mode로 붙는다.
    val real = demo.isEmpty() && !Hub.demo
    val attachFlow = remember(overview.key, real) { if (real) Hub.attach(overview.key) else null }
    DisposableEffect(overview.key, real) { onDispose { if (real) Hub.release(overview.key) } }
    val attach = attachFlow?.collectAsState()?.value
    val live = (attach as? Attach.Ready)?.live
    val liveStatus = live?.status?.collectAsState()?.value
    val freshWindows = live?.windows?.collectAsState()?.value.orEmpty()
    // 끊기거나 다시 붙는 동안(새 세션이 아직 화면을 받기 전)에는 마지막으로 받은 화면과 배치를 그대로 둔다.
    // 안 그러면 홈 훑기 때 받은 글자로 바뀌어 글꼴·색이 달라진다.
    var heldLive by remember(overview.key) { mutableStateOf<LiveSession?>(null) }
    var heldWindows by remember(overview.key) { mutableStateOf(emptyList<TmuxWindow>()) }
    LaunchedEffect(live, freshWindows) { if (live != null && freshWindows.isNotEmpty()) { heldLive = live; heldWindows = freshWindows } }
    val liveWindows = freshWindows.ifEmpty { heldWindows }
    // 승인 대기 표시는 홈 훑기 결과에서 가져와 실제 창 모양에 얹는다.
    val waitingIds = remember(overview) { overview.windows.flatMap { w -> w.panes.filter { it.waiting }.map { it.id } }.toSet() }
    val merged = if (liveWindows.isEmpty()) overview else overview.copy(
        windows = liveWindows.map { w ->
            w.copy(panes = w.panes.map { it.copy(waiting = it.id in waitingIds) }, layout = w.layout.map { it.copy(waiting = it.id in waitingIds) })
        },
    )
    // 아직 훑지 못한 세션은 빈 창 하나로 둔다(붙으면 실제 창으로 바뀐다).
    val session = if (merged.windows.any { it.panes.isNotEmpty() }) merged.copy(windows = merged.windows.filter { it.panes.isNotEmpty() })
        else merged.copy(windows = listOf(TmuxWindow(0, merged.name, listOf(Pane(0, merged.name, "", emptyList())), active = true)))

    var showKeys by rememberSaveable { mutableStateOf(prefs.keyBarOnOpen) }
    var mods by remember { mutableStateOf(ModifierKeys()) }
    // 이 앱에서 마지막으로 보던 창. 없거나 사라졌으면 tmux에서 고른 창.
    fun windowToOpen(ws: List<TmuxWindow>): Int =
        prefs.lastWindow(overview.key)?.let { id -> ws.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
            ?: ws.indexOfFirst { it.active }.coerceAtLeast(0)
    // 그 창에서 마지막으로 보던 pane. 없으면 tmux에서 고른 pane, 그것도 없으면 승인 대기 pane.
    fun paneToOpen(w: TmuxWindow): Int =
        prefs.lastPane(overview.key, w.id)?.let { id -> w.allPanes.indexOfFirst { it.id == id } }?.takeIf { it >= 0 }
            ?: w.allPanes.indexOfFirst { it.active }.takeIf { it >= 0 }
            ?: w.allPanes.indexOfFirst { it.waiting }.coerceAtLeast(0)
    var window by rememberSaveable { mutableIntStateOf(windowToOpen(session.windows)) }
    val win = session.windows[window.coerceIn(0, session.windows.lastIndex)]
    // 고른 pane(창 전체 pane 목록 안 자리). 확대 중에는 보이는 pane이 하나뿐이라 자리는 늘 [TmuxWindow.allPanes] 기준으로 센다.
    var activePane by rememberSaveable(window) { mutableIntStateOf(paneToOpen(win)) }
    // 처음 붙었을 때 이 앱에서 보던 창·pane부터 연다(없으면 tmux에서 고른 것).
    var synced by remember(live) { mutableStateOf(false) }
    LaunchedEffect(liveWindows) {
        if (!synced && liveWindows.isNotEmpty()) {
            window = windowToOpen(liveWindows)
            liveWindows.getOrNull(window)?.let { activePane = paneToOpen(it) }
            synced = true
        }
    }
    var sheet by rememberSaveable {
        mutableStateOf(when (demo) { "panes" -> TermSheet.Panes; "keys" -> TermSheet.Keys; "compose", "failed" -> TermSheet.Compose; else -> TermSheet.None })
    }
    var linkUrl by rememberSaveable {
        mutableStateOf(when (demo) { "link" -> "https://github.com/h3nock/remux/pull/173"; "local" -> "http://localhost:3013/"; else -> null })
    }
    // 못 보낸 글은 시트를 닫아도 세션별로 남는다.
    var draft by rememberSaveable(overview.key) { mutableStateOf(if (demo == "failed") "히어로 버튼 색을 검정으로 바꿔줘" else "") }
    var failed by rememberSaveable { mutableStateOf(demo == "failed") }
    var banner by rememberSaveable { mutableStateOf(if (demo in listOf("chrome", "notify", "reconnect")) demo else "") }
    var preview by rememberSaveable { mutableStateOf(if (expanded && demo in listOf("preview", "inspect")) "http://localhost:3013/" else null as String?) }
    val target = win.allPanes.getOrElse(activePane) { win.allPanes.first() }
    // 보던 창·pane을 기억해 둔다. 붙어서 실제 창을 받은 뒤에만(그 전 값은 예전 훑기 결과일 수 있다).
    LaunchedEffect(synced, win.id, target.id) { if (synced && win.id >= 0 && target.id >= 0) prefs.saveLastView(overview.key, win.id, target.id) }
    // 고른 창·pane을 tmux에도 알려 둔다(다른 기기에서 붙어도 같은 곳을 본다).
    LaunchedEffect(live, win.id) { if (live != null && win.id >= 0) live.selectWindow(win.id) }
    // 접은 화면에서 pane이 여럿이면 보고 있는 pane을 tmux 확대로 창 전체 크기로 키운다(remux와 같다).
    // 그래야 나뉜 창의 pane도 바깥 화면 폭을 다 쓴다. 펼치거나 화면을 떠나면 우리가 건 확대만 푼다.
    // 앱을 내리면 확대를 풀어 컴퓨터에서 보던 배치를 돌려주고, 돌아오면 다시 키운다.
    val onScreen = LocalLifecycleOwner.current.lifecycle.currentStateAsState().value
        .isAtLeast(Lifecycle.State.STARTED)
    val foldZoom = live != null && liveStatus == LiveStatus.Live && onScreen && !expanded && prefs.zoomOnFolded &&
        win.allPanes.size > 1 && target.id >= 0
    var zoomedPane by remember(live) { mutableIntStateOf(-1) }
    // 보이는 pane 수까지 지켜본다. 다른 곳(컴퓨터·select-pane)에서 확대가 풀리면 접은 화면에서는 다시 키운다.
    LaunchedEffect(live, target.id, foldZoom, win.id, win.panes.size) {
        if (live == null || target.id < 0) return@LaunchedEffect
        when {
            foldZoom -> { live.zoomTo(target.id); zoomedPane = target.id }
            zoomedPane >= 0 -> { live.unzoom(zoomedPane); zoomedPane = -1; live.selectPane(target.id) }
            else -> live.selectPane(target.id)
        }
    }
    val zoomedNow by androidx.compose.runtime.rememberUpdatedState(zoomedPane)
    DisposableEffect(live) { onDispose { if (zoomedNow >= 0) live?.unzoom(zoomedNow) } }
    val send: (String) -> Boolean = { seq -> if (live != null && liveStatus == LiveStatus.Live && target.id >= 0) { live.sendKey(target.id, seq); true } else false }
    val scope = rememberCoroutineScope()
    // 붙여 넣고 tmux가 받은 뒤 Enter. 보내지 못하면 글을 남겨 둔다.
    val sendText: (String, (Boolean) -> Unit) -> Unit = { text, done ->
        if (live != null && liveStatus == LiveStatus.Live && target.id >= 0) {
            val pane = target.id
            scope.launch { done(live.submit(pane, text)) }
        } else done(false)
    }
    // ^B를 누르면 다음 글자를 tmux 단축키로 받는다. control mode에서는 tmux가 ^B를 가로채지 않아 여기서 직접 바꾼다.
    var prefixArmed by remember { mutableStateOf(false) }
    val runPrefix: (Char) -> Unit = { ch ->
        prefixArmed = false
        val digit = ch.digitToIntOrNull()
        when {
            live == null || liveStatus != LiveStatus.Live -> {}
            ch == 'c' -> live.newWindow()
            ch == '"' || ch == '-' -> if (target.id >= 0) live.split(target.id, false)
            ch == '%' || ch == '|' -> if (target.id >= 0) live.split(target.id, true)
            ch == 'z' -> if (target.id >= 0) live.toggleZoom(target.id)
            ch == 'n' -> window = (window + 1) % session.windows.size
            ch == 'p' -> window = (window - 1 + session.windows.size) % session.windows.size
            ch == 'o' -> activePane = (activePane + 1) % win.allPanes.size.coerceAtLeast(1)
            digit != null -> session.windows.indexOfFirst { it.index == digit }.takeIf { it >= 0 }?.let { window = it }
            ch == 'd' -> onBack()
            ch == '\u0002' -> send("\u0002")
            else -> send("\u0002$ch")
        }
    }
    // 터미널 자리 크기를 사용자 글자 크기로 나눠 tmux 창 크기로 알린다.
    val cell = rememberCellSize()
    val density = LocalDensity.current
    // 접은 화면 아래에 떠 있는 작성 칸(과 pane 탭)의 실제 높이. 그만큼만 비워 둬야 터미널이 아래까지 찬다.
    var compactDock by remember { mutableStateOf(CompactInset) }
    // 펼친 화면의 pane 머리는 글자 한 줄 높이다(아래 pane 머리는 tmux 경계선 줄 자리에 들어간다).
    val reserved = with(density) {
        when {
            expanded -> ExpandedInset.toPx() + cell.height
            else -> compactDock.toPx()
        }
    }
    // PaneBox가 터미널 둘레에 두는 여백(왼쪽 4dp, 위 2dp)도 빼야 마지막 칸·줄이 잘리지 않는다.
    val padW = with(density) { 4.dp.toPx() }
    val padH = with(density) { 2.dp.toPx() }
    val reportSize = Modifier.onSizeChanged { sz ->
        if (live != null) {
            val (cols, rows) = gridFor(sz.width - padW, sz.height - reserved - padH, cell)
            Hub.lastGrid = cols to rows
            live.trace("size ${sz.width}x${sz.height} exp=$expanded zoom=$foldZoom")
            live.resize(cols, rows)
        }
    }
    // 붙는 동안 이미 잰 크기가 있으면 붙자마자 알린다(크기가 그대로면 onSizeChanged가 다시 불리지 않는다).
    LaunchedEffect(live) { Hub.lastGrid?.let { (c, r) -> live?.resize(c, r) } }
    // 이 화면이 보이는 동안만 창을 이 기기 크기로 고정한다. 앱을 내리거나 화면을 떠나면 컴퓨터 크기로 돌려준다.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val viewer = remember { Any() }
    DisposableEffect(lifecycle, live) {
        live?.setForeground(viewer, lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED))
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_START -> {
                    live?.setForeground(viewer, true)
                    // 앱을 오래 내려 두면 연결이 몰래 죽어 있을 때가 있다. 짧게 물어보고 답이 없으면 다시 붙는다.
                    if (live != null && live.status.value == LiveStatus.Live) scope.launch { if (!live.probe()) live.drop("서버가 답하지 않아요") }
                }
                Lifecycle.Event.ON_STOP -> live?.setForeground(viewer, false)
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); live?.setForeground(viewer, false) }
    }
    // 키 바에서 Ctrl·Alt를 눌러 두면 자판으로 친 다음 글자에도 걸린다.
    val keyFilter: (String) -> String = { text ->
        val active = mods.active
        if (prefixArmed && text.length == 1) { runPrefix(text[0]); "" }
        else if (active.isEmpty() || !(text.length == 1 || text.startsWith("\u001b["))) text
        else keySequence(text, active).also { mods = mods.afterKeySent() }
    }

    val ctx = LocalContext.current
    val showInApp: (String) -> Unit = { url -> if (expanded) preview = url else onPreviewFull(url) }
    // localhost 링크를 바깥 브라우저로 열 때. 서버 포트를 폰 안 포트에 이은 뒤 그 주소를 연다(폰 포트, 서버 포트).
    var chromePorts by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    val openLocalInBrowser: (String) -> Unit = { url ->
        if (!real) banner = "chrome"
        else scope.launch {
            val port = linkPort(url) ?: 80
            runCatching { Hub.forward(session.server, port, keep = true) }
                .onSuccess { local ->
                    chromePorts = local to port
                    banner = "chrome"
                    openInBrowser(ctx, "http://127.0.0.1:$local/" + url.substringAfter("://").substringAfter('/', ""))
                }
                .onFailure { e ->
                    if (e !is CancellationException) Toast.makeText(ctx, e.message ?: "포트를 잇지 못했어요", Toast.LENGTH_SHORT).show()
                }
        }
    }
    // 브라우저로 넘어갔다 돌아왔을 때 띠가 그대로 남아 있지 않게 잠깐 뒤 스스로 닫는다.
    LaunchedEffect(banner) { if (real && banner == "chrome") { delay(6000); banner = "" } }
    val openLink: (String) -> Unit = { url ->
        val local = isLocalLink(url)
        when (if (local) prefs.linkTarget else prefs.outsideLinkTarget) {
            LinkTarget.Ask -> linkUrl = url
            LinkTarget.Chrome -> if (local) openLocalInBrowser(url) else openInBrowser(ctx, url)
            LinkTarget.Preview -> showInApp(url)
        }
    }
    // 키 바에서 누른 키. ^B는 다음 키를 tmux 단축키로 받게 한다.
    val keyBarSend: (String) -> Unit = { seq ->
        if (prefixArmed && seq.length == 1) runPrefix(seq[0])
        else if (seq == "\u0002") prefixArmed = true
        else send(seq)
    }
    val keyBar: @Composable () -> Unit = {
        if (showKeys) KeyBar(
            KeyCatalog.rows(if (expanded) prefs.unfoldedKeys else prefs.foldedKeys, expanded),
            mods, { mods = it }, onSend = { key, active -> keyBarSend(keySequence(key.seq, active)) },
        )
    }
    val actions = DockActions(
        onPanes = { sheet = TermSheet.Panes },
        onShortcuts = { sheet = TermSheet.Keys },
        onCompose = { sheet = TermSheet.Compose },
        keysOn = showKeys,
        onToggleKeys = { showKeys = !showKeys },
        onKey = if (expanded) ({ seq -> send(seq) }) else null,
    )

    BackHandler(sheet == TermSheet.Compose) { sheet = TermSheet.None }
    // 아래 알약: 평소엔 Dock, 작성을 누르면 그 자리에서 한 줄 입력 칸으로 바뀐다.
    val dock: @Composable (String, Modifier) -> Unit = { label, m ->
        AnimatedContent(
            sheet == TermSheet.Compose, m,
            transitionSpec = { fadeIn(tween(160)) togetherWith fadeOut(tween(100)) },
            label = "dock",
        ) { composing ->
            if (composing) ComposeBar(
                target, draft, { draft = it }, failed,
                onSend = {
                    val done: (Boolean) -> Unit = { ok -> if (!ok) failed = true else { draft = ""; failed = false; sheet = TermSheet.None } }
                    if (real) sendText(draft, done) else done(!(demo == "failed" && !failed))
                },
                onClose = { sheet = TermSheet.None },
                modifier = Modifier.fillMaxWidth(),
            ) else Dock(label, actions, Modifier.fillMaxWidth())
        }
    }

    // 사진 키우듯 두 손가락으로 벌리면 글자가 커지고, 오므리면 작아진다. 한 손가락 동작은 그대로 아래로 간다.
    var pinchSize by remember { mutableStateOf<Int?>(null) }
    // 터미널을 옆으로 밀면 이전·다음 창. 끝에서는 더 가지 않는다.
    val windowSwipe: ((Int) -> Unit)? = if (session.windows.size > 1) { dir -> window = (window + dir).coerceIn(0, session.windows.lastIndex) } else null
    CompositionLocalProvider(
        LocalLive provides live, LocalHeldLive provides heldLive, LocalExample provides !real,
        LocalKeyFilter provides keyFilter, LocalWindowSwipe provides windowSwipe,
    ) {
    Box(Modifier.fillMaxSize().pinchTextSize(prefs) { pinchSize = it }) {
        when {
            expanded -> {
                // 틀(사이드바·pane 사이 틈)은 늘 surface, pane 안은 검정이라 둘이 같은 색이 되지 않는다.
                // 사이드바는 위에 겹쳐 밀려 들어오고 나간다. 터미널 폭은 한 번에 바뀌어 tmux 창도 한 번만 다시 맞춘다
                // (폭을 매 프레임 줄이면 글자가 계속 다시 맞춰지며 흔들린다).
                Box(Modifier.fillMaxSize().background(c.surface)) {
                    Row(Modifier.fillMaxSize().padding(start = if (sidebarOpen) SidebarWidth else 0.dp)) {
                        ExpandedTerminal(
                            session, window, { window = it }, activePane, { activePane = it },
                            sidebarOpen, onToggleSidebar, onBack, dock, openLink, keyBar, Modifier.weight(1f), reportSize,
                            onWindows = { sheet = TermSheet.Windows },
                        )
                        val p = preview
                        if (p != null) PreviewSide(p, demo == "inspect", { preview = null }) { draft = it; sheet = TermSheet.Compose }
                    }
                    AnimatedVisibility(
                        sidebarOpen,
                        enter = slideInHorizontally(tween(220)) { -it } + fadeIn(tween(160)),
                        exit = slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(160)),
                    ) {
                        Sidebar(
                            session.key, onSession = onOpenSession, onServer = onServer, onPort = { openLink("http://localhost:$it/") },
                            windows = SidebarWindows(
                                session.windows.map { w -> "${w.index} ${w.name}" to w.allPanes.any { it.waiting } },
                                window.coerceIn(0, session.windows.lastIndex), { window = it }, { live?.newWindow() },
                            ),
                            onNewSession = { sheet = TermSheet.NewSession },
                        )
                    }
                }
            }
            else -> CompactTerminal(
                session, win, activePane, { activePane = it }, onBack, dock, openLink, keyBar, reportSize,
                window = window.coerceIn(0, session.windows.lastIndex), onWindows = { sheet = TermSheet.Windows },
                dockInset = compactDock, onDockInset = { compactDock = it },
            )
        }

        // 네트워크로 끊겼으면 잠깐씩 기다리며 저절로 다시 붙는다. 여러 번 실패하면 안내를 띄운다.
        // 인터넷·Tailscale이 꺼져 요청이 아예 못 나가면 재시도하지 않고 바로 알린다. 네트워크가 돌아오면 그때 붙는다.
        val unreachable = attach is Attach.Failed && (attach.error as? ConnectError.Network)?.unreachable == true
        val dropped = (liveStatus is LiveStatus.Closed && !liveStatus.sessionEnded && liveStatus.reason != null) ||
            (attach is Attach.Failed && attach.error is ConnectError.Network && !unreachable)
        var reconnectTry by remember(overview.key) { mutableIntStateOf(0) }
        // 앱이 가려진 동안(화면 끔·접음)은 안드로이드가 네트워크를 막아 다시 붙기가 다 실패한다.
        // 그동안은 시도하지 않고, 다시 보이는 순간 기다리지 않고 바로 붙는다.
        val shown by lifecycle.currentStateFlow.collectAsState()
        val foreground = shown.isAtLeast(Lifecycle.State.STARTED)
        val autoRetry = real && dropped && reconnectTry < 6 && foreground
        // 한 번이라도 붙었던 세션이면 다시 붙을 때 새로 만들지 않는다(그사이 다른 곳에서 닫았을 수 있다).
        var wasLive by remember(overview.key) { mutableStateOf(false) }
        LaunchedEffect(liveStatus) { if (liveStatus == LiveStatus.Live) { reconnectTry = 0; wasLive = true } }
        LaunchedEffect(foreground) { if (foreground) reconnectTry = 0 }
        // 지금 붙고 있는 중인지. 연결은 됐는데 tmux가 아직 답하기 전도 넣는다.
        val connecting = real && (attach is Attach.Connecting || liveStatus == LiveStatus.Connecting)
        // 끊겼다가 다시 붙는 중이면 다시 연결 띠를 그대로 둔다. 예전에는 붙는 동안 띠가 사라졌다가 실패하면 다시 떴다.
        val again = connecting && (wasLive || reconnectTry > 0)
        // 붙는 중 안내는 조금 기다렸다가 띄운다(금방 붙으면 번쩍이기만 한다). 더 오래 걸리면 다시 해 볼 버튼을 보인다.
        var waited by remember(overview.key) { mutableIntStateOf(0) }
        var forced by remember(overview.key) { mutableIntStateOf(0) }
        LaunchedEffect(connecting, forced) {
            if (!connecting) { waited = 0; return@LaunchedEffect }
            // 다시 연결을 눌러 새로 시작한 때는 띠를 내렸다 올리지 않고 버튼만 잠깐 감춘다.
            if (waited == 0) delay(700)
            waited = 1
            delay(4300)
            waited = 2
        }
        // 다시 연결 띠가 이미 떠 있었으면 붙는 동안에도 그대로 둔다. 떠 있지 않았으면(화면을 켜자마자 다시 붙을 때) 금방 붙는 경우가 많아 조금 기다린다.
        var barHeld by remember(overview.key) { mutableStateOf(false) }
        LaunchedEffect(autoRetry, connecting) { if (autoRetry) barHeld = true else if (!connecting) barHeld = false }
        val reconnectBar = autoRetry || (again && (barHeld || waited > 0))
        LaunchedEffect(autoRetry, reconnectTry) {
            if (autoRetry) {
                // 첫 시도는 바로. 그다음부터 1초, 2초, 4초…로 늘린다.
                if (reconnectTry > 0) delay(reconnectDelayMs(reconnectTry))
                reconnectTry++
                Hub.attach(overview.key, reattach = true)
            }
        }
        val netChange by Net.changes.collectAsState()
        LaunchedEffect(netChange) {
            if (real && unreachable && foreground && Net.offlineReason(overview.key.substringBefore('/').let { Hub.server(it)?.host.orEmpty() }) == null) {
                // 네트워크가 막 바뀐 직후엔 경로가 아직 안 잡혔을 수 있어 잠깐 기다린다.
                delay(800)
                reconnectTry = 0
                Hub.attach(overview.key, reattach = wasLive)
            }
        }
        // 붙지 못했거나 끊겼을 때.
        val notice: Triple<String, String?, String?>? = when {
            autoRetry -> null
            unreachable -> Triple("서버에 닿지 않아요", (attach as Attach.Failed).error.message, "다시 연결")
            attach is Attach.Failed -> Triple("세션에 붙지 못했어요", attach.error.message, "다시 연결")
            liveStatus is LiveStatus.Closed && liveStatus.sessionEnded -> Triple("세션이 끝났어요", "tmux에서 이 세션이 닫혔어요", null)
            liveStatus is LiveStatus.Closed -> Triple("연결이 끊겼어요", liveStatus.reason, "다시 연결")
            else -> null
        }
        if (notice != null) {
            var retry by remember { mutableIntStateOf(0) }
            LaunchedEffect(retry) { if (retry > 0) { reconnectTry = 0; Hub.attach(overview.key, reattach = dropped || (unreachable && wasLive)) } }
            LiveNotice(notice.first, notice.second, notice.third, { retry++ }, onBack, Modifier.align(Alignment.Center))
        }

        AnimatedVisibility(
            pinchSize != null,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            var last by remember { mutableIntStateOf(prefs.terminalSize) }
            pinchSize?.let { last = it }
            Row(Modifier.glass().padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                FmIcon(Lucide.Type, c.text, null, 15.dp)
                Spacer(Modifier.width(8.dp))
                FmText("글자 $last", Fm.type.bodyStrong, c.text)
            }
        }

        AnimatedVisibility(
            prefixArmed,
            modifier = Modifier.align(Alignment.TopCenter).padding(top = 14.dp),
            enter = fadeIn(), exit = fadeOut(),
        ) {
            Row(Modifier.glass().clickable { prefixArmed = false }.padding(horizontal = 14.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
                FmText("^B 다음 키를 눌러 주세요", Fm.type.bodyStrong, c.text)
            }
        }

        AnimatedVisibility(
            reconnectBar,
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        ) {
            // 사라지는 동안에는 마지막에 보이던 글자를 그대로 둔다.
            var busy by remember { mutableStateOf(false) }
            var retry by remember { mutableStateOf(true) }
            if (reconnectBar) { busy = again; retry = !again || waited == 2 }
            ReconnectBar(reconnectTry + 1, connecting = busy, canRetry = retry) {
                reconnectTry++
                forced++
                Hub.attach(overview.key, reattach = true, force = true)
            }
        }

        AnimatedVisibility(
            connecting && !again && waited > 0,
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
            enter = slideInVertically { -it } + fadeIn(), exit = slideOutVertically { -it } + fadeOut(),
        ) {
            var retry by remember { mutableStateOf(false) }
            if (connecting) retry = waited == 2
            AttachingBar(onRetry = if (retry) ({ forced++; Hub.attach(overview.key, reattach = wasLive, force = true) }) else null)
        }

        // 위에 뜨는 알림 띠.
        AnimatedVisibility(
            banner.isNotEmpty(),
            modifier = Modifier.align(Alignment.TopCenter).padding(10.dp),
            enter = slideInVertically { -it } + fadeIn(),
            exit = slideOutVertically { -it } + fadeOut(),
        ) {
            when (banner) {
                "chrome" -> ChromeBanner(chromePorts?.second ?: 3013, session.server, onPro, { banner = "" }, local = chromePorts?.first ?: 3013)
                "notify" -> InAppBanner("api", "1 test", "승인을 기다려요: Bash(rm -rf build)", { onOpenSession("api") }, { banner = "" })
                "reconnect" -> ReconnectBar()
                else -> Spacer(Modifier.height(1.dp))
            }
        }

        PanesSheet(
            sheet == TermSheet.Panes, win, target.index, { sheet = TermSheet.None },
            onPick = { activePane = it; sheet = TermSheet.None },
            picks = prefs.paneView(session.key, win.index),
            onPicks = { prefs.setPaneView(session.key, win.index, it) },
            onSplit = { side -> if (target.id >= 0) live?.split(target.id, side); sheet = TermSheet.None },
        )
        WindowsSheet(
            sheet == TermSheet.Windows, session, window.coerceIn(0, session.windows.lastIndex), { sheet = TermSheet.None },
            onPick = { window = it; sheet = TermSheet.None },
            onNew = { live?.newWindow(); sheet = TermSheet.None },
        )
        ShortcutSheet(sheet == TermSheet.Keys, { sheet = TermSheet.None }) {
            sheet = TermSheet.None
            if (it.key.startsWith("^B ") && it.key.length == 4) runPrefix(it.key[3]) else send(shortcutSequence(it.key))
        }
        NewSessionSheet(sheet == TermSheet.NewSession, { sheet = TermSheet.None }) { key -> sheet = TermSheet.None; onOpenSession(key) }
        LinkMenuSheet(
            linkUrl, session.server, { linkUrl = null },
            onPreview = { url -> linkUrl = null; showInApp(url) },
            onChrome = { val url = linkUrl; linkUrl = null; if (url != null) openLocalInBrowser(url) },
            onToCompose = { url -> linkUrl = null; draft = (draft + " " + url).trim(); sheet = TermSheet.Compose },
        )
    }
    }
}

private class DockActions(
    val onPanes: () -> Unit,
    val onShortcuts: () -> Unit,
    val onCompose: () -> Unit,
    val keysOn: Boolean,
    val onToggleKeys: () -> Unit,
    /** 펼친 화면에서만. 작성 칸 오른쪽 Esc·Tab·^C를 누르면 그 키를 바로 보낸다. */
    val onKey: ((String) -> Unit)? = null,
)

/**
 * 화면 전환(카드가 커지는 것)이 끝난 뒤 아래 떠 있는 알약을 올린다.
 * 커지는 동안 유리 흐림을 같이 계산하면 끊겨 보여서 순서를 나눈다. 배치는 그대로 두고 그림만 움직인다.
 */
/** 두 손가락 벌리기·오므리기로 터미널 글자 크기를 한 단계씩 바꾼다. 손가락이 둘일 때만 이벤트를 가져간다. */
private fun Modifier.pinchTextSize(prefs: Prefs, onShow: (Int?) -> Unit): Modifier = pointerInput(prefs) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
        var acc = 1f
        var pinching = false
        do {
            val ev = awaitPointerEvent(PointerEventPass.Initial)
            if (ev.changes.count { it.pressed } >= 2) {
                if (!pinching) { pinching = true; onShow(prefs.terminalSize) }
                acc *= ev.calculateZoom()
                val step = when { acc > 1.15f -> 1; acc < 0.87f -> -1; else -> 0 }
                if (step != 0) {
                    prefs.updateTerminalSize(prefs.terminalSize + step)
                    onShow(prefs.terminalSize)
                    acc = 1f
                }
                ev.changes.forEach { it.consume() }
            }
        } while (ev.changes.any { it.pressed })
        if (pinching) onShow(null)
    }
}

@Composable
private fun RiseIn(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val settled = rememberRouteSettled()
    val shown = remember { mutableStateOf(settled) }
    val progress = remember { Animatable(if (settled) 1f else 0f) }
    LaunchedEffect(settled) {
        if (settled && progress.value < 1f) {
            shown.value = true
            progress.animateTo(1f, spring(dampingRatio = 0.9f, stiffness = 380f))
        }
    }
    if (!shown.value) return
    Box(
        modifier.graphicsLayer {
            alpha = progress.value
            translationY = (1f - progress.value) * 24.dp.toPx()
        },
    ) { content() }
}

@Composable
private fun CompactTerminal(
    session: Session,
    win: TmuxWindow,
    activePane: Int,
    onActive: (Int) -> Unit,
    onBack: () -> Unit,
    dock: @Composable (String, Modifier) -> Unit,
    onLink: (String) -> Unit,
    keyBar: @Composable () -> Unit,
    sizeReport: Modifier,
    window: Int = 0,
    onWindows: () -> Unit = {},
    dockInset: Dp = CompactInset,
    onDockInset: (Dp) -> Unit = {},
) {
    // 넘기기와 탭은 창의 pane 전부로 센다. 접은 화면은 보고 있는 pane을 tmux로 확대해 두므로
    // 보이는 pane(win.panes)은 늘 하나뿐이다. 그걸 세면 탭이 사라지고 옆으로 넘길 수도 없다.
    // 넘기면 고른 pane이 바뀌고, 그 pane이 새로 확대된다.
    val panes = win.allPanes
    val pager = rememberPagerState(activePane.coerceIn(0, (panes.size - 1).coerceAtLeast(0))) { panes.size }
    val scope = rememberCoroutineScope()
    LaunchedEffect(activePane, panes.size) { if (activePane in panes.indices && pager.currentPage != activePane) pager.animateScrollToPage(activePane) }
    LaunchedEffect(pager.currentPage) { if (pager.currentPage in panes.indices) onActive(pager.currentPage) }
    Column(Modifier.fillMaxSize().navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            BackTitle(session.name, onBack)
            WindowsButton(window, session.windows.size, onWindows)
            Spacer(Modifier.weight(1f))
            session.ports.forEach { port -> PortChip(port) { onLink("http://localhost:$port/") } }
        }
        val live = LocalLive.current
        val d = LocalDensity.current
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            // 키보드가 올라와도 크기는 그대로, 커서 줄이 보이도록 위로만 민다.
            Box(Modifier.fillMaxSize().holdHeightOverIme(dockInset) { full ->
                val lp = panes.getOrNull(pager.currentPage)?.let { live?.pane(it.id) } ?: return@holdHeightOverIme null
                val top = with(d) { 2.dp.toPx() }
                val area = full - with(d) { dockInset.toPx() } - top
                top + (lp.emulator.cursorRow + 1) * area / lp.rows.coerceAtLeast(1)
            }.then(sizeReport)) {
                HorizontalPager(pager, Modifier.fillMaxSize().sharedSession(session.key).glassSource(), pageSpacing = PaneGap) { i ->
                    PaneBox(
                        panes[i], active = true, showHeader = false, bottomInset = dockInset, onLink = onLink, keepReadable = true,
                        modifier = Modifier.clip(RoundedCornerShape(GridCorner)),
                    )
                }
            }
            RiseIn(Modifier.align(Alignment.BottomCenter)) {
                Column(
                    // 잰 높이에 위쪽 숨 쉴 틈 4dp를 더해 터미널 마지막 줄이 작성 칸에 붙지 않게 한다.
                    Modifier.onSizeChanged { sz -> with(d) { onDockInset(sz.height.toDp() + 4.dp) } }
                        .padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    if (panes.size > 1) GlassTabs(
                        panes.map { StatusTab("${it.index + 1} ${it.title}", it.waiting) },
                        pager.currentPage,
                        { scope.launch { pager.animateScrollToPage(it) } },
                    )
                    dock("${panes.getOrElse(pager.currentPage) { panes.first() }.title}에 작성", Modifier.fillMaxWidth())
                }
            }
        }
        keyBar()
    }
}

/** 뒤로 화살표와 세션 이름을 한 버튼으로. 이름을 눌러도 뒤로 간다. */
@Composable
private fun BackTitle(name: String, onBack: () -> Unit) {
    val c = Fm.colors
    Row(
        Modifier.height(TouchMin).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "세션 목록으로", onClick = onBack)
            .padding(start = 8.dp, end = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(c.surface2), contentAlignment = Alignment.Center) {
            FmIcon(Lucide.Back, c.text, null, 17.dp)
        }
        Spacer(Modifier.width(8.dp))
        FmText(name, Fm.type.mono, c.text)
    }
}

@Composable
private fun ExpandedTerminal(
    session: Session,
    window: Int,
    onWindow: (Int) -> Unit,
    activePane: Int,
    onActive: (Int) -> Unit,
    sidebarOpen: Boolean,
    onToggleSidebar: () -> Unit,
    onBack: () -> Unit,
    dock: @Composable (String, Modifier) -> Unit,
    onLink: (String) -> Unit,
    keyBar: @Composable () -> Unit,
    modifier: Modifier,
    sizeReport: Modifier,
    onWindows: () -> Unit,
) {
    val c = Fm.colors
    val tmuxWin = session.windows[window.coerceIn(0, session.windows.lastIndex)]
    // 폰에서 골라 둔 pane이 있으면 앱 안 배치로 보여 준다. 알약 버튼으로 tmux 배치와 오간다.
    val picks = LocalPrefs.current.paneView(session.key, tmuxWin.index)
    var usePicks by rememberSaveable(window) { mutableStateOf(true) }
    // 확대 중에는 tmux가 pane 하나를 창 전체 크기로 바꿔 둔다. 골라 둔 배치보다 그걸 먼저 보여 준다.
    val zoomed = tmuxWin.zoomed
    val picked = usePicks && picks.isNotEmpty() && !zoomed
    val win = if (picked) tmuxWin.copy(panes = pickedLayout(tmuxWin.panes, picks), cols = PickedGrid, rows = PickedGrid) else tmuxWin
    val panes = win.panes
    LaunchedEffect(picked, picks) {
        if (picked && panes.none { it.index == activePane }) onActive(panes.first().index)
    }
    // 확대는 tmux의 resize-pane -Z 그대로. pane 크기가 창 전체로 바뀌어 글자가 그 넓이를 다 채운다.
    val zoomable = zoomed || panes.size > 1

    // 윗줄을 따로 두지 않는다. 세션 이름·사이드바·포트까지 아래 떠 있는 알약에 모아 터미널을 위까지 쓴다.
    val live = LocalLive.current
    val d = LocalDensity.current
    Column(modifier.fillMaxSize().navigationBarsPadding()) {
        Box(Modifier.weight(1f).fillMaxWidth().clipToBounds()) {
            // 키보드가 올라와도 크기는 그대로, 고른 pane의 커서 줄이 보이도록 위로만 민다.
            val holdIme = Modifier.holdHeightOverIme(ExpandedInset) { full ->
                if (picked) return@holdHeightOverIme null
                val p = panes.firstOrNull { it.index == activePane } ?: return@holdHeightOverIme null
                val lp = live?.pane(p.id) ?: return@holdHeightOverIme null
                val cellH = (full - with(d) { ExpandedInset.toPx() }) / win.rows.coerceAtLeast(1)
                (p.top + lp.emulator.cursorRow + 1) * cellH
            }
            BoxWithConstraints(Modifier.fillMaxSize().then(holdIme).then(sizeReport).sharedSession(session.key).glassSource().clip(RoundedCornerShape(GridCorner)).background(c.bg)) {
                // tmux 배치는 모든 pane을 같은 글자 크기로, 글자 칸 단위로 놓는다. pane 머리 줄은 없다(이름표만 위에 띄운다).
                val d = LocalDensity.current
                val userPx = with(d) { Fm.type.terminal.fontSize.toPx() }
                val w = constraints.maxWidth.toFloat()
                val h = constraints.maxHeight.toFloat()
                val (font, grid) = remember(w, h, win.cols, win.rows, userPx) {
                    // 사용자 글자 크기보다 작게 줄이지 않는다. pane이 많아도 tmux 창이 이 화면 크기라 그 크기로 꽉 찬다.
                    with(d) { fitFont(w - 4.dp.toPx(), h - ExpandedInset.toPx(), win.cols, win.rows, userPx * 1.5f, if (picked) 4f else userPx) }
                }
                val exact = if (picked) null else grid
                TmuxLayout(panes, win.cols, win.rows, PaneGap, Modifier.fillMaxSize(), cell = exact, headers = false) { p ->
                    PaneBox(
                        p, p.index == activePane, false, tag = true, many = panes.size > 1,
                        bottomInset = if (touchesBottom(p, win)) ExpandedInset else 0.dp,
                        zoomedNow = zoomed,
                        onZoom = if (zoomable && live != null && p.id >= 0) ({ onActive(p.index); live.toggleZoom(p.id) }) else null,
                        onLink = onLink,
                        modifier = Modifier.clip(RoundedCornerShape(PaneCorner)).onTouch { onActive(p.index) },
                        fontSize = if (exact != null) font else null,
                    )
                }
                // 폰에서 골라 둔 배치가 아니라 tmux 배치일 때만 경계를 끌어 크기를 바꾼다.
                val live = LocalLive.current
                if (!picked && live != null) PaneDividers(panes, win.cols, win.rows, c.accent, cell = grid, headers = false) { p, sideBySide, size ->
                    live.resizePane(p.id, sideBySide, size)
                }
            }
            RiseIn(Modifier.align(Alignment.BottomCenter)) {
                Row(
                    Modifier.fillMaxWidth().padding(start = 8.dp, end = 8.dp, bottom = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Row(Modifier.glass().padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
                        DockButton(Lucide.PanelLeft, if (sidebarOpen) "사이드바 숨기기" else "사이드바 보이기", sidebarOpen, onToggleSidebar)
                        if (picks.isNotEmpty()) DockButton(Lucide.Columns, if (picked) "tmux 배치로 보기" else "골라 둔 배치로 보기", picked) { usePicks = !usePicks }
                        // 뒤로와 세션 이름은 한 덩어리. 어디를 눌러도 세션 목록으로 간다.
                        Row(
                            Modifier.height(38.dp).clip(CircleShape)
                                .clickable(role = Role.Button, onClickLabel = "세션 목록으로", onClick = onBack)
                                .padding(start = 8.dp, end = 12.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            FmIcon(Lucide.Back, c.text, null, 18.dp)
                            Spacer(Modifier.width(6.dp))
                            FmText(session.name, Fm.type.mono, c.text)
                        }
                    }
                    // 창은 번호 버튼을 눌러 미리보기 카드에서 고른다. 옆으로 밀어도 바뀐다.
                    Row(Modifier.glass().padding(3.dp)) { WindowsButton(window, session.windows.size, onWindows) }
                    dock("${panes.getOrElse(activePane) { panes.first() }.title}에 작성", Modifier.weight(1f))
                    session.ports.forEach { port -> PortPill(port) { onLink("http://localhost:$port/") } }
                }
            }
        }
        keyBar()
    }
}

private const val PhoneWidth = 400f
private const val DesktopFrom = 600f
private const val MinWidth = 300f
private const val CloseBelow = 250f

/**
 * 펼친 화면 오른쪽 미리보기. 손잡이를 끌어 폭을 바꾸고, 아주 좁게 끌어 놓으면 닫힌다.
 * 폰·PC를 고르면 폭이 그에 맞게 바뀌고, 끌어서 넓히면 PC로 넘어간다.
 */
@Composable
private fun PreviewSide(url: String, inspect: Boolean, onClose: () -> Unit, onToCompose: (String) -> Unit) {
    val c = Fm.colors
    val density = LocalDensity.current
    val screen = LocalConfiguration.current.screenWidthDp.toFloat()
    val maxWidth = (screen - 240f).coerceAtLeast(PhoneWidth)
    val pcWidth = (screen * 0.62f).coerceIn(DesktopFrom, maxWidth.coerceAtLeast(DesktopFrom))
    var width by rememberSaveable { mutableFloatStateOf(PhoneWidth) }
    var dragging by remember { mutableStateOf(false) }
    val shown by animateFloatAsState(width, if (dragging) snap() else spring(stiffness = Spring.StiffnessMediumLow), label = "previewWidth")
    val closing = width < CloseBelow
    Row(Modifier.fillMaxHeight().navigationBarsPadding()) {
        Box(
            Modifier.width(8.dp).fillMaxHeight().draggable(
                rememberDraggableState { delta -> width = (width - with(density) { delta.toDp().value }).coerceIn(180f, maxWidth) },
                Orientation.Horizontal,
                onDragStarted = { dragging = true },
                onDragStopped = {
                    dragging = false
                    if (width < CloseBelow) onClose() else width = width.coerceAtLeast(MinWidth)
                },
            ),
            contentAlignment = Alignment.Center,
        ) { Box(Modifier.width(3.dp).height(32.dp).clip(CircleShape).background(if (closing) c.text else c.surface3)) }
        PreviewPanel(
            url, onClose, onToCompose,
            Modifier.width(shown.dp).graphicsLayer { alpha = if (closing) 0.45f else 1f }.clip(RoundedCornerShape(GridCorner)),
            startInspect = inspect,
            desktop = width >= DesktopFrom,
            onDesktop = { width = if (it) pcWidth else PhoneWidth },
        )
    }
}

@Composable
private fun PaneBox(
    pane: Pane,
    active: Boolean,
    showHeader: Boolean,
    modifier: Modifier = Modifier,
    bottomInset: Dp = 0.dp,
    zoomedNow: Boolean = false,
    onZoom: (() -> Unit)? = null,
    onLink: ((String) -> Unit)? = null,
    headerHeight: Dp = 26.dp,
    fontSize: Int? = null,
    keepReadable: Boolean = false,
    tag: Boolean = false,
    many: Boolean = false,
) {
    val c = Fm.colors
    // 테두리 없이 배경 단계로. pane 안은 터미널처럼 검정이고, 입력이 가는 pane만 아주 살짝 밝다.
    // 사이드바·틀(surface)과는 늘 한 단계 이상 떨어져 있어 서로 섞이지 않는다.
    val selected = active && (showHeader || tag)
    val body = if (selected) c.paneActive else c.bg
    val head = when {
        pane.waiting -> c.waitSurface
        selected -> c.surface3
        else -> c.surface2
    }
    // 이름표 방식(머리 줄 없음)에서 pane이 여럿이면 고른 pane은 테두리. 설정에서 켜면 나머지 글자도 흐리게.
    val dimOthers = LocalPrefs.current.dimOtherPanes
    val dim = tag && many && !active && dimOthers
    Box(modifier.fillMaxSize().background(body)) {
        Column(Modifier.fillMaxSize()) {
            if (showHeader) {
                // 머리는 얇게 한 줄. 터미널 칸을 최대한 남긴다.
                Row(Modifier.fillMaxWidth().height(headerHeight).background(head).padding(start = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                    if (pane.waiting) { LiveDot(c.wait); Spacer(Modifier.width(6.dp)) }
                    FmText(pane.title, Fm.type.caption.copy(fontFamily = Fm.type.mono.fontFamily), c.text)
                    Spacer(Modifier.width(6.dp))
                    FmText(
                        if (pane.waiting) "승인 대기" else pane.program,
                        Fm.type.caption, if (pane.waiting) c.wait else c.muted, Modifier.weight(1f),
                    )
                    if (onZoom != null) {
                        val label = if (zoomedNow) "원래 배치로" else "이 패인 크게"
                        Box(
                            Modifier.width(36.dp).height(headerHeight).clickable(role = Role.Button, onClickLabel = label, onClick = onZoom),
                            contentAlignment = Alignment.Center,
                        ) { FmIcon(if (zoomedNow) Lucide.Minimize else Lucide.Maximize, c.muted, label, 13.dp) }
                    }
                }
            }
            // 지금 세션에 이 pane 화면이 아직 없으면(다시 붙는 중) 마지막으로 받은 화면을 그대로 보여 준다.
            val now = LocalLive.current
            val held = LocalHeldLive.current
            val live = if (now?.pane(pane.id) != null) now else held?.takeIf { it.pane(pane.id) != null } ?: now
            val lp = live?.pane(pane.id)
            val term = Modifier.fillMaxSize().padding(start = 4.dp, top = if (fontSize != null) 0.dp else 2.dp, bottom = bottomInset)
                .graphicsLayer { alpha = if (dim) 0.55f else 1f }
            if (live != null && lp != null) LiveTerminal(
                live, lp, term, onLink, LocalKeyFilter.current, fontSize, keepReadable, LocalWindowSwipe.current,
            )
            // 실제 세션은 붙기 전까지 비워 둔다. 예전에는 홈에서 훑은 글자를 먼저 그려, 붙는 순간 글꼴·색이 바뀌며 번쩍였다.
            else if (LocalExample.current) FakeTerminal(pane.lines, term, onLink)
        }
        // 나머지를 흐리게 하지 않을 땐 테두리만으로 구분해야 하니 더 또렷하게.
        if (tag && active && many) Box(Modifier.matchParentSize().border(if (dimOthers) 1.5.dp else 2.dp, c.accent.copy(alpha = if (dimOthers) 0.55f else 0.9f), RoundedCornerShape(PaneCorner)))
        if (tag && (many || zoomedNow)) PaneTag(pane, zoomedNow, onZoom, Modifier.align(Alignment.TopEnd).padding(top = 4.dp, end = 4.dp))
    }
}

/** pane 오른쪽 위에 띄우는 작은 이름표. 누르면 그 pane을 크게(tmux 확대), 다시 누르면 원래대로. */
@Composable
private fun PaneTag(pane: Pane, zoomedNow: Boolean, onZoom: (() -> Unit)?, modifier: Modifier) {
    val c = Fm.colors
    val label = if (zoomedNow) "원래 배치로" else "이 패인 크게"
    Row(
        modifier.clip(CircleShape).background(if (pane.waiting) c.waitSurface else c.surface2.copy(alpha = 0.88f))
            .then(if (onZoom != null) Modifier.clickable(role = Role.Button, onClickLabel = label, onClick = onZoom) else Modifier)
            .padding(start = 8.dp, end = if (onZoom != null) 6.dp else 8.dp, top = 3.dp, bottom = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val name = if (pane.waiting) "승인 대기" else pane.program.ifEmpty { pane.title }
        FmText("${pane.index + 1} $name", Fm.type.caption.copy(fontFamily = Fm.type.mono.fontFamily), if (pane.waiting) c.wait else c.muted)
        if (onZoom != null) {
            Spacer(Modifier.width(4.dp))
            FmIcon(if (zoomedNow) Lucide.Minimize else Lucide.Maximize, c.muted, label, 11.dp)
        }
    }
}

/** 창 고르기 시트를 여는 버튼. 창이 둘 이상이면 지금 창 번호를 작게 붙인다. */
@Composable
private fun WindowsButton(window: Int, count: Int, onClick: () -> Unit) {
    val c = Fm.colors
    Box(
        Modifier.size(38.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "창 고르기", onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        FmIcon(Lucide.Grid, c.text, "창 고르기", 18.dp)
        if (count > 1) Box(
            Modifier.align(Alignment.TopEnd).padding(top = 3.dp, end = 3.dp).size(15.dp).clip(CircleShape).background(c.accent),
            contentAlignment = Alignment.Center,
        ) { FmText("${window + 1}", Fm.type.caption.copy(fontSize = 9.sp, lineHeight = 9.sp), c.onAccent) }
    }
}

@Composable
private fun PortChip(port: Int, onClick: () -> Unit) {
    val c = Fm.colors
    Row(
        Modifier
            .height(TouchMin)
            .clickable(role = Role.Button, onClickLabel = "localhost:$port 열기", onClick = onClick)
            .padding(horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.clip(CircleShape).background(c.surface2).padding(horizontal = 10.dp, vertical = 5.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FmIcon(Lucide.Globe, c.text, null, 13.dp)
            Spacer(Modifier.width(5.dp))
            FmText(port.toString(), Fm.type.mono, c.text)
        }
    }
}

/** 떠 있는 포트 알약. 누르면 localhost 화면을 연다. */
@Composable
private fun PortPill(port: Int, onClick: () -> Unit) {
    val c = Fm.colors
    Row(
        Modifier
            .glass()
            .height(44.dp)
            .clickable(role = Role.Button, onClickLabel = "localhost:$port 열기", onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(Lucide.Globe, c.text, null, 15.dp)
        Spacer(Modifier.width(6.dp))
        FmText(port.toString(), Fm.type.mono, c.text)
    }
}

/** 터미널 위에 떠 있는 유리 알약. 뒤로 지나가는 글자가 흐리게 비친다. */
@Composable
private fun Dock(composeLabel: String, a: DockActions, modifier: Modifier = Modifier) {
    val c = Fm.colors
    Row(modifier.glass().padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
        DockButton(Lucide.Columns, "패인 고르기", false, a.onPanes)
        DockButton(Lucide.Command, "단축키", false, a.onShortcuts)
        Row(
            Modifier
                .weight(1f)
                .height(38.dp)
                .clip(CircleShape)
                .clickable(role = Role.Button, onClick = a.onCompose)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FmIcon(Lucide.Pen, c.muted, null, 16.dp)
            Spacer(Modifier.width(8.dp))
            FmText(composeLabel, Fm.type.body, c.muted, maxLines = 1)
        }
        a.onKey?.let { key ->
            DockKey("Esc", "Esc 보내기") { key("\u001b") }
            DockKey("Tab", "Tab 보내기") { key("\t") }
            DockKey("^C", "Ctrl+C 보내기") { key("\u0003") }
        }
        DockButton(Lucide.Keyboard, if (a.keysOn) "키 바 숨기기" else "키 바 보이기", a.keysOn, a.onToggleKeys)
    }
}

/** 알약 안에 놓는 글자 키 하나. 누르면 그 키를 바로 보낸다. */
@Composable
private fun DockKey(text: String, label: String, onClick: () -> Unit) {
    val c = Fm.colors
    Box(
        Modifier.height(38.dp).widthIn(min = 44.dp).clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick).padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center,
    ) { FmText(text, Fm.type.mono, c.text) }
}

@Composable
private fun DockButton(icon: ImageVector, label: String, on: Boolean, onClick: () -> Unit) {
    val c = Fm.colors
    Box(
        Modifier
            .size(38.dp)
            .clip(CircleShape)
            .background(if (on) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { FmIcon(icon, c.text, label, 18.dp) }
}

/**
 * 손가락이 닿기만 해도 알린다. 터미널이 누르기·끌기를 먼저 가져가도(자판 열기·스크롤) 함께 불린다.
 * pane을 눌러 글을 쓰기 시작하면 키 바·단축키도 그 pane으로 가야 해서 쓴다.
 */
private fun Modifier.onTouch(onDown: () -> Unit): Modifier = composed {
    // 같은 자리에 다른 pane이 들어와도(확대 풀림·배치 바뀜) 지금 pane을 고르도록 늘 최신 동작을 부른다.
    val latest by rememberUpdatedState(onDown)
    pointerInput(Unit) {
        awaitEachGesture {
            awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
            latest()
        }
    }
}
