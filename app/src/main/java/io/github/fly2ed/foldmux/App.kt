package io.github.fly2ed.foldmux

import android.content.Context
import android.net.Uri
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import io.github.fly2ed.foldmux.data.LocalPrefs
import io.github.fly2ed.foldmux.data.Prefs
import io.github.fly2ed.foldmux.ui.components.LocalAnim
import io.github.fly2ed.foldmux.ui.components.LocalShared
import io.github.fly2ed.foldmux.ui.screens.KeyBarEditScreen
import io.github.fly2ed.foldmux.ui.screens.SettingsScreen
import io.github.fly2ed.foldmux.ui.screens.AddServerScreen
import io.github.fly2ed.foldmux.ui.screens.ErrorKind
import io.github.fly2ed.foldmux.ui.screens.ErrorScreen
import io.github.fly2ed.foldmux.ui.screens.GalleryScreen
import io.github.fly2ed.foldmux.ui.screens.HostKeyScreen
import io.github.fly2ed.foldmux.ui.screens.KeySetupScreen
import io.github.fly2ed.foldmux.ui.screens.PreviewPanel
import io.github.fly2ed.foldmux.ui.screens.SettingsShell
import io.github.fly2ed.foldmux.ui.screens.SettingsGroup
import io.github.fly2ed.foldmux.ui.screens.ProScreen
import io.github.fly2ed.foldmux.ui.screens.ServerScreen
import io.github.fly2ed.foldmux.ui.screens.ServersScreen
import io.github.fly2ed.foldmux.ui.screens.WidgetScreen
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.adaptive.currentWindowAdaptiveInfoV2
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.window.core.layout.WindowSizeClass
import dev.chrisbanes.haze.rememberHazeState
import androidx.compose.runtime.collectAsState
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.data.Session
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.ssh.ConnectError
import io.github.fly2ed.foldmux.data.AuthKind
import io.github.fly2ed.foldmux.ui.screens.ServerCheckScreen
import kotlinx.coroutines.delay
import io.github.fly2ed.foldmux.ui.components.Sidebar
import io.github.fly2ed.foldmux.ui.components.SessionMenuSheet
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.components.LocalOnBoard
import io.github.fly2ed.foldmux.ui.components.LocalGlass
import io.github.fly2ed.foldmux.ui.screens.HomeScreen
import io.github.fly2ed.foldmux.ui.screens.TerminalScreen
import io.github.fly2ed.foldmux.ui.screens.WelcomeScreen
import io.github.fly2ed.foldmux.ui.theme.Fm
import io.github.fly2ed.foldmux.ui.theme.FmTheme

/** 화면 이름. 연결 기능이 붙으면 Navigation으로 옮긴다. */
private const val WELCOME = "welcome"
private const val HOME = "home"
private const val TERM = "term:"
private const val SETTINGS = "settings"
private const val KEYS = "keys:"

/** 세션 키·서버 이름은 `/`, `#`가 들어갈 수 있어 화면 이름에 넣을 때 감싼다. */
private fun enc(s: String): String = Uri.encode(s)
private fun dec(s: String): String = Uri.decode(s)

/** 뒤로 가면 갈 곳. null이면 앱을 닫는다. */
private fun parentOf(route: String): String? = when {
    route == WELCOME || route == HOME -> null
    route.startsWith(KEYS) || route in listOf("servers", "pro", "widget", "gallery", "keysetup") -> SETTINGS
    route.startsWith("keysetup:") || route.startsWith("check:") -> "server:" + route.substringAfter(':')
    route.startsWith("addServer:") -> "server:" + route.substringAfter(':')
    route == "addServer" -> "servers"
    route.startsWith("hostkey:") -> "addServer"
    route.startsWith("server:") -> HOME
    route.startsWith("preview:") -> HOME
    else -> HOME
}

/** 펼친 화면에서 설정 틀(왼쪽 목록) 안에 열리는 화면. */
private fun inSettings(base: String): Boolean =
    base == SETTINGS || base.startsWith(KEYS) || base.startsWith("hostkey:") || base.startsWith("check:") ||
        base.startsWith("keysetup") || base.startsWith("addServer") ||
        base in listOf("servers", "pro", "widget", "gallery")

/** 설정 안쪽 화면이 왼쪽 목록에서 어느 묶음에 속하는지. */
private fun settingsGroupOf(base: String): SettingsGroup? = when {
    base.startsWith(KEYS) -> SettingsGroup.Keys
    base == "servers" || base.startsWith("keysetup") || base.startsWith("addServer") ||
        base.startsWith("hostkey:") || base.startsWith("check:") -> SettingsGroup.Connect
    base in listOf("pro", "widget") -> SettingsGroup.About
    base == "gallery" -> SettingsGroup.Dev
    else -> null
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun FoldmuxApp() {
    val ctx = LocalContext.current
    val prefs = remember { Prefs(ctx.applicationContext) }
    FmTheme(terminalSize = prefs.terminalSize) {
        // 폴드 안쪽 화면(약 600dp 이상)은 펼친 배치를 쓴다.
        val adaptive = currentWindowAdaptiveInfoV2()
        val expanded = adaptive.windowSizeClass.isWidthAtLeastBreakpoint(WindowSizeClass.WIDTH_DP_MEDIUM_LOWER_BOUND)
        val debug = BuildConfig.DEV_TOOLS
        // 개발용 빌드는 다시 설치해도 보던 화면으로 돌아온다(자동 반영 때 매번 처음부터 들어가지 않게).
        val devPrefs = remember {
            if (BuildConfig.DEV_TOOLS) ctx.getSharedPreferences("dev", Context.MODE_PRIVATE) else null
        }
        // 서버를 이미 저장했으면 처음 화면을 거치지 않고 홈에서 시작한다(예전에는 처음 화면이 한 번 비쳤다).
        var route by rememberSaveable {
            mutableStateOf(devPrefs?.getString("route", null) ?: if (Hub.states.value.isNotEmpty()) HOME else WELCOME)
        }
        LaunchedEffect(route) { devPrefs?.edit()?.putString("route", route)?.apply() }
        val states by Hub.states.collectAsState()
        // 되살린 경로가 처음 화면이어도 서버가 있으면 건너뛴다.
        LaunchedEffect(Unit) { if (route == WELCOME && states.isNotEmpty()) route = HOME }
        // 앱이 보이는 동안 세션 목록을 자주 새로 받는다(상태 점, 승인 대기).
        val owner = LocalLifecycleOwner.current
        LaunchedEffect(owner) {
            owner.repeatOnLifecycle(Lifecycle.State.STARTED) {
                while (true) { Hub.refreshAll(); delay(8_000) }
            }
        }
        // 폴드에서는 터미널 사이드바를 연 채 시작한다. 접고 펼친 상태는 세션을 옮겨도 유지.
        var termSidebar by rememberSaveable { mutableStateOf(true) }
        var settingsGroup by rememberSaveable { mutableStateOf(SettingsGroup.Terminal) }
        val glass = rememberHazeState()

        BackHandler(enabled = parentOf(route) != null) { route = parentOf(route) ?: HOME }

        // 펼친 화면에서 사이드바가 보이면 상태바 자리도 사이드바 색. 위아래가 한 판으로 이어진다.
        val base = route.substringBefore('#')
        val sideVisible = expanded && (base == HOME || base.startsWith("server:") || base.startsWith("preview:") || base.startsWith("error:") || inSettings(base) || (base.startsWith(TERM) && termSidebar))
        LaunchedEffect(base) {
            settingsGroupOf(base)?.let { settingsGroup = it }
            // 화면 모음을 벗어나면 예시 데이터를 끈다.
            if (base == SETTINGS || base == "gallery") Hub.showcase = false
        }
        val top by animateColorAsState(if (sideVisible) Fm.colors.surface else Fm.colors.bg, label = "statusbar")

        CompositionLocalProvider(LocalGlass provides glass, LocalPrefs provides prefs) {
        Box(Modifier.fillMaxSize().background(top)
            // 아래 시스템 막대 자리는 각 화면이 직접 비운다. 사이드바 배경이 맨 아래까지 닿게.
            .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
            .imePadding()) {
        SharedTransitionLayout {
        AnimatedContent(
            route,
            transitionSpec = { fadeIn(tween(240)) togetherWith fadeOut(tween(200)) },
            label = "route",
            // 펼친 설정 안에서 오갈 때는 틀을 그대로 두고 오른쪽만 바꾼다.
            contentKey = { r -> r.substringBefore('#').let { b -> if (expanded && inSettings(b)) SETTINGS else r } },
        ) { r ->
        CompositionLocalProvider(LocalShared provides this@SharedTransitionLayout, LocalAnim provides this) {
        Box(Modifier.fillMaxSize().background(Fm.colors.bg)) {
            val demo = r.substringAfter('#', "")
            val base = r.substringBefore('#')
            // 펼친 화면에서 터미널·설정 밖의 화면(서버, 미리보기, 오류)은 홈과 같은 판에 둔다.
            // 왼쪽 사이드바는 그대로, 오른쪽만 둥근 판으로 바뀐다.
            val withSide: @Composable (String?, @Composable () -> Unit) -> Unit = { server, content ->
                if (expanded) Row(Modifier.fillMaxSize().background(Fm.colors.surface)) {
                    Sidebar(
                        "", onSession = { route = TERM + enc(it) }, onServer = { route = "server:" + enc(it) },
                        onPort = { route = "preview:" + Uri.encode("http://localhost:$it/") }, selectedServer = server,
                        onNewSession = { route = "$HOME#new" },
                    )
                    Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)).background(Fm.colors.bg)) {
                        CompositionLocalProvider(LocalOnBoard provides true) { content() }
                    }
                } else content()
            }
            val page: @Composable (String) -> Unit = { base -> when {
                // 서버가 없으면 홈 대신 첫 화면(서버 추가)을 보여 준다.
                base == WELCOME || (base == HOME && states.isEmpty() && !Hub.showcase) -> Box(Modifier.navigationBarsPadding()) {
                    WelcomeScreen(expanded, onAddServer = { route = "addServer" }, onImport = if (Hub.showcase) ({ route = HOME }) else null)
                }
                base == HOME -> HomeScreen(
                    expanded, onOpen = { route = TERM + enc(it) }, onSettings = { route = SETTINGS },
                    onServer = { route = "server:" + enc(it) }, startNewSession = demo == "new",
                    onPort = { route = "preview:" + Uri.encode("http://localhost:$it/") },
                )
                base == SETTINGS || base.startsWith("$SETTINGS:") -> SettingsScreen(
                    onBack = { route = HOME },
                    onEditKeys = { unfolded -> route = KEYS + if (unfolded) "unfolded" else "folded" },
                    onServers = { route = "servers" }, onPro = { route = "pro" },
                    onKeys = { route = "keysetup" }, onWidget = { route = "widget" },
                    onGallery = if (debug) ({ route = "gallery" }) else null,
                    expanded = expanded,
                    group = SettingsGroup.entries.firstOrNull { "$SETTINGS:${it.name}" == base } ?: settingsGroup,
                )
                base.startsWith(KEYS) -> KeyBarEditScreen(base == KEYS + "unfolded", onBack = { route = SETTINGS })
                base == "addServer" || base.startsWith("addServer:") -> AddServerScreen(
                    onBack = { route = parentOf(base) ?: HOME },
                    onSaved = { route = "check:" + enc(it) },
                    editing = base.substringAfter(':', "").ifEmpty { null }?.let(::dec),
                )
                base.startsWith("check:") -> {
                    val name = dec(base.removePrefix("check:"))
                    ServerCheckScreen(
                        name, onCancel = { route = "server:" + enc(name) }, onDone = { route = "server:" + enc(name) },
                        onKeySetup = { route = "keysetup:" + enc(name) }, onEdit = { route = "addServer:" + enc(name) },
                    )
                }
                base.startsWith("hostkey:") -> HostKeyScreen(base == "hostkey:changed", onCancel = { route = HOME }, onConnect = { route = HOME })
                base == "keysetup" || base.startsWith("keysetup:") -> {
                    val name = base.substringAfter(':', "").ifEmpty { null }?.let(::dec)
                    KeySetupScreen(
                        name,
                        onBack = { route = if (name != null) "server:" + enc(name) else SETTINGS },
                        onDone = { route = if (name != null) "server:" + enc(name) else SETTINGS },
                    )
                }
                base == "servers" -> ServersScreen(
                    onBack = { route = SETTINGS }, onServer = { route = "server:" + enc(it) },
                    onAdd = { route = "addServer" }, onKeys = { route = "keysetup" },
                )
                base.startsWith("server:") -> {
                    val name = dec(base.removePrefix("server:"))
                    val e = enc(name)
                    withSide(name) {
                        ServerScreen(
                            name, demo == "notmux",
                            onBack = { route = HOME }, onOpen = { route = TERM + enc(it) },
                            onNewSession = { route = "$HOME#new" },
                            onFix = { err ->
                                route = when (err) {
                                    null -> "error:NoTmux"
                                    is ConnectError.HostKey, is ConnectError.Network -> "check:$e"
                                    is ConnectError.Auth -> if (err.kind == AuthKind.Key) "keysetup:$e" else "addServer:$e"
                                    else -> "addServer:$e"
                                }
                            },
                            onEdit = { route = "addServer:$e" },
                        )
                    }
                }
                base == "pro" -> ProScreen(onBack = { route = SETTINGS })
                base == "widget" -> WidgetScreen(onBack = { route = SETTINGS })
                base == "gallery" -> GalleryScreen(onBack = { route = SETTINGS }, onOpen = { Hub.showcase = true; route = it })
                base.startsWith("error:") -> {
                    val kind = ErrorKind.entries.firstOrNull { it.name == base.removePrefix("error:") } ?: ErrorKind.Ended
                    withSide(null) { ErrorScreen(kind, onPrimary = { route = HOME }, onSecondary = { route = HOME }) }
                }
                base.startsWith("preview:") -> withSide(null) {
                    Box(Modifier.navigationBarsPadding()) {
                        PreviewPanel(
                            Uri.decode(base.removePrefix("preview:")),
                            onClose = { route = HOME }, onToCompose = { route = TERM + enc(Hub.lastSession ?: "webapp") + "#compose" },
                            startInspect = demo == "inspect",
                        )
                    }
                }
                base.startsWith(TERM) -> {
                    val key = dec(base.removePrefix(TERM))
                    // 아직 목록에 없는 세션(방금 만든 세션 등)도 이름으로 붙어 본다.
                    val s = Hub.sessions(states).firstOrNull { it.key == key } ?: Hub.session(key)
                        ?: Session(key.substringAfter('/'), key.substringBefore('/'), SessionState.Idle, "", emptyList())
                    // 접은 화면에서 미리보기 데모는 화면 전체로 연다.
                    if (!expanded && demo in listOf("preview", "inspect")) {
                        Box(Modifier.navigationBarsPadding()) {
                            PreviewPanel("http://localhost:3013/", onClose = { route = TERM + enc(s.key) }, onToCompose = { route = TERM + enc(s.key) + "#compose" }, startInspect = demo == "inspect")
                        }
                    } else TerminalScreen(
                        s, expanded, demo,
                        sidebarOpen = termSidebar, onToggleSidebar = { termSidebar = !termSidebar },
                        onBack = { route = HOME }, onOpenSession = { route = TERM + enc(it) },
                        onServer = { route = "server:" + enc(it) },
                        onPreviewFull = { route = "preview:" + Uri.encode(it) },
                        onPro = { route = "pro" },
                    )
                }
                else -> HomeScreen(expanded, onOpen = { route = TERM + enc(it) }, onSettings = { route = SETTINGS })
            } }
            if (expanded && inSettings(base)) SettingsShell(
                selected = settingsGroup,
                onSelect = { settingsGroup = it; route = SETTINGS },
                onBack = { route = HOME },
                showDev = debug,
                page = if (base == SETTINGS) "$SETTINGS:${settingsGroup.name}" else base,
            ) { key -> page(key) }
            else page(base)
        }
        }
        }
        }
        SessionMenuSheet(
            onRenamed = { old, new -> if (route.substringBefore('#') == TERM + enc(old)) route = TERM + enc(new) },
            onKilled = { key -> if (route.substringBefore('#') == TERM + enc(key)) route = HOME },
        )
        }
        }
    }
}
