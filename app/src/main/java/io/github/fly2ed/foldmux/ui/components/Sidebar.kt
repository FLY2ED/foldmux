package io.github.fly2ed.foldmux.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import io.github.fly2ed.foldmux.data.LocalPrefs
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.ui.theme.Fm

/**
 * 펼친 화면의 왼쪽 목록. selected는 세션 키(서버/이름, 홈이면 "all").
 * 터미널에서 세션을 빨리 옮기는 용도. 로고·설정 없이 세션·서버·포트만 위에서부터 채운다.
 */
@Composable
fun Sidebar(
    selected: String,
    onSession: (String) -> Unit,
    modifier: Modifier = Modifier,
    onServer: (String) -> Unit = {},
    onPort: (Int) -> Unit = {},
    selectedServer: String? = null,
    windows: SidebarWindows? = null,
    onNewSession: (() -> Unit)? = null,
) {
    val c = Fm.colors
    val states by Hub.states.collectAsState()
    val sessions = LocalPrefs.current.ordered(Hub.sessions(states)) { it.key }
    val servers = Hub.servers(states)
    // 미리보기는 지금 세션이 있는 서버에서 열린 포트만.
    val here = sessions.firstOrNull { it.key == selected }?.server
    val ports = sessions.filter { here == null || it.server == here }.flatMap { it.ports }.distinct().sorted()
    Column(
        modifier
            .width(208.dp)
            .fillMaxHeight()
            .background(c.surface)
            .navigationBarsPadding()
            .padding(horizontal = 8.dp, vertical = 6.dp),
    ) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            NavLabel("세션", first = true)
            val multi = servers.size > 1
            sessions.forEach { s ->
                // 길게 누르면 메뉴(이름·순서·끝내기), 왼쪽으로 밀면 끝내기 버튼.
                androidx.compose.runtime.key(s.key) {
                    SwipeToKill(onKill = { SessionMenu.open(s.key, kill = true) }) { closeOr ->
                        NavItem(
                            Lucide.Terminal, if (multi) "${s.server}/${s.name}" else s.name, selected == s.key,
                            closeOr { onSession(s.key) }, mono = true, onLongClick = { SessionMenu.open(s.key) },
                        ) {
                            when (s.state) {
                                SessionState.WaitingApproval -> LiveDot(c.wait)
                                SessionState.Working -> LiveDot(c.accent)
                                SessionState.Idle -> {}
                            }
                        }
                    }
                    // 지금 보는 세션 아래에 창 목록. 사이드바를 닫으면 터미널 아래 알약에 같은 목록이 나온다.
                    if (windows != null && selected == s.key) WindowList(windows)
                }
            }
            if (onNewSession != null) NavItem(Lucide.Plus, "새 세션", false, onNewSession, muted = true)
            NavLabel("서버")
            servers.forEach { NavItem(Lucide.Server, it.name, it.name == selectedServer, { onServer(it.name) }, count = it.sessionCount.toString()) }
            if (ports.isNotEmpty()) {
                NavLabel("미리보기")
                ports.forEach { port -> NavItem(Lucide.Globe, "localhost:$port", false, { onPort(port) }, mono = true) }
            }
        }
    }
}

/** 사이드바에 보여 줄 지금 세션의 창 목록. selected는 목록 안 위치. */
class SidebarWindows(
    val names: List<Pair<String, Boolean>>,
    val selected: Int,
    val onSelect: (Int) -> Unit,
    val onNew: () -> Unit,
)

@Composable
private fun WindowList(w: SidebarWindows) {
    val c = Fm.colors
    Column(Modifier.padding(start = 20.dp, top = 2.dp, bottom = 4.dp)) {
        w.names.forEachIndexed { i, (name, waiting) ->
            val on = i == w.selected
            Row(
                Modifier.fillMaxWidth().defaultMinSize(minHeight = 34.dp).clip(RoundedCornerShape(percent = 50))
                    .background(if (on) c.surface2 else c.surface)
                    .clickable(role = Role.Tab, onClick = { w.onSelect(i) })
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmText(name, Fm.type.mono, if (on) c.text else c.muted, Modifier.weight(1f))
                if (waiting) LiveDot(c.wait)
            }
        }
        Row(
            Modifier.fillMaxWidth().defaultMinSize(minHeight = 34.dp).clip(RoundedCornerShape(percent = 50))
                .clickable(role = Role.Button, onClick = w.onNew).padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FmIcon(Lucide.Plus, c.muted, null, 14.dp)
            Spacer(Modifier.width(8.dp))
            FmText("새 창", Fm.type.body, c.muted)
        }
    }
}

@Composable
private fun NavLabel(text: String, first: Boolean = false) {
    FmText(text, Fm.type.label, Fm.colors.muted, Modifier.padding(start = 12.dp, top = if (first) 6.dp else 12.dp, bottom = 3.dp))
}

/**
 * 왼쪽으로 밀면 뒤에 깔린 끝내기 버튼이 드러난다. 드러난 채로 항목을 누르면 먼저 닫는다.
 * content에는 "열려 있으면 닫고, 아니면 이 동작"으로 감싸 주는 함수를 넘긴다.
 */
@Composable
private fun SwipeToKill(onKill: () -> Unit, content: @Composable ((() -> Unit) -> () -> Unit) -> Unit) {
    val c = Fm.colors
    val reveal = with(LocalDensity.current) { 76.dp.toPx() }
    val x = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    fun close() { scope.launch { x.animateTo(0f) } }
    Box(Modifier.fillMaxWidth()) {
        if (x.value < 0f) Row(
            Modifier.matchParentSize().clip(RoundedCornerShape(percent = 50)).background(c.error)
                .clickable(role = Role.Button) { close(); onKill() },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = androidx.compose.foundation.layout.Arrangement.End,
        ) {
            FmIcon(Lucide.Trash, androidx.compose.ui.graphics.Color.White, null, 14.dp)
            Spacer(Modifier.width(5.dp))
            FmText("끝내기", Fm.type.label, androidx.compose.ui.graphics.Color.White, Modifier.padding(end = 14.dp))
        }
        Box(
            Modifier
                .offset { IntOffset(x.value.roundToInt(), 0) }
                .draggable(
                    rememberDraggableState { d -> scope.launch { x.snapTo((x.value + d).coerceIn(-reveal, 0f)) } },
                    Orientation.Horizontal,
                    onDragStopped = { v -> x.animateTo(if (x.value < -reveal / 2 || v < -800f) -reveal else 0f) },
                ),
        ) {
            content { action -> { if (x.value < 0f) close() else action() } }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun NavItem(
    icon: ImageVector,
    text: String,
    active: Boolean,
    onClick: () -> Unit,
    count: String? = null,
    mono: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    muted: Boolean = false,
    trailing: @Composable () -> Unit = {},
) {
    val c = Fm.colors
    val haptic = LocalHapticFeedback.current
    Row(
        Modifier
            .fillMaxWidth()
            .defaultMinSize(minHeight = 34.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(if (active) c.surface3 else c.surface)
            .combinedClickable(
                role = Role.Tab, onClick = onClick,
                onLongClick = onLongClick?.let { f -> { haptic.performHapticFeedback(HapticFeedbackType.LongPress); f() } },
            )
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(icon, if (active) c.text else c.muted, null, 16.dp)
        Spacer(Modifier.width(12.dp))
        val tint = when { active -> c.text; muted -> c.muted; else -> c.text.copy(alpha = 0.8f) }
        FmText(text, if (mono) Fm.type.mono else Fm.type.body, tint, Modifier.weight(1f))
        trailing()
        if (count != null) FmText(count, Fm.type.caption, c.muted)
    }
}

/** 로고: 런처 아이콘과 같은 그림(네모 터미널 + >_)을 어두운 판 위에 올린다. */
@Composable
fun AppMark(size: androidx.compose.ui.unit.Dp) {
    val c = Fm.colors
    Box(Modifier.size(size).clip(RoundedCornerShape(size / 4)).background(c.surface3), contentAlignment = Alignment.Center) {
        // 108 캔버스 중 가운데 72가 런처에서 보이는 부분이라 1.5배로 키워 같은 비율로 맞춘다.
        androidx.compose.foundation.Image(
            androidx.compose.ui.res.painterResource(io.github.fly2ed.foldmux.R.drawable.ic_launcher_foreground),
            null, Modifier.requiredSize(size * 1.5f),
        )
    }
}
