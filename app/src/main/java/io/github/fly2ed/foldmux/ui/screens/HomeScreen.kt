package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.ui.components.longClickable
import io.github.fly2ed.foldmux.ui.components.SessionMenu
import io.github.fly2ed.foldmux.data.LocalPrefs
import androidx.compose.runtime.collectAsState
import io.github.fly2ed.foldmux.data.Session
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.ui.components.FakeTerminal
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.GlassAction
import io.github.fly2ed.foldmux.ui.components.GlassIconButton
import io.github.fly2ed.foldmux.ui.components.Group
import io.github.fly2ed.foldmux.ui.components.IconButton
import io.github.fly2ed.foldmux.ui.components.ListRow
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.SectionLabel
import io.github.fly2ed.foldmux.ui.components.Sidebar
import io.github.fly2ed.foldmux.ui.components.StateMark
import io.github.fly2ed.foldmux.ui.components.glass
import io.github.fly2ed.foldmux.ui.components.sharedSession
import io.github.fly2ed.foldmux.ui.components.glassSource
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 할 일이 있는 세션(승인 대기 → 작업 중 → 나머지)이 위로 온다. */
fun sortedForHome(sessions: List<Session>): List<Session> =
    sessions.sortedBy { when (it.state) { SessionState.WaitingApproval -> 0; SessionState.Working -> 1; SessionState.Idle -> 2 } }

/** S5 홈. */
@Composable
fun HomeScreen(
    expanded: Boolean,
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onServer: (String) -> Unit = {},
    startNewSession: Boolean = false,
    onPort: (Int) -> Unit = {},
) {
    var newSession by rememberSaveable { mutableStateOf(startNewSession) }
    Box(Modifier.fillMaxSize()) {
        if (expanded) ExpandedHome(onOpen, onSettings, onServer, onPort, newSession, { newSession = it })
        else {
            CompactHome(onOpen, onSettings, onServer) { newSession = true }
            NewSessionSheet(newSession, { newSession = false }) { name -> newSession = false; onOpen(name) }
        }
    }
}

@Composable
private fun CompactHome(onOpen: (String) -> Unit, onSettings: () -> Unit, onServer: (String) -> Unit, onNew: () -> Unit) {
    val c = Fm.colors
    val states by Hub.states.collectAsState()
    val sessions = sortedForHome(LocalPrefs.current.ordered(Hub.sessions(states)) { it.key })
    val open = sessions.filter { it.state != SessionState.Idle }
    val recent = sessions.filter { it.state == SessionState.Idle }
    Column(Modifier.fillMaxSize()) {
        // 제목은 목록 밖에 고정한다. 목록만 스크롤되고 위 빈 공간이 끌려 내려오지 않는다.
        Row(Modifier.fillMaxWidth().padding(start = 24.dp, end = 8.dp, top = 20.dp, bottom = 8.dp), verticalAlignment = Alignment.CenterVertically) {
            FmText("세션", Fm.type.largeTitle, c.text, Modifier.weight(1f))
            IconButton(Lucide.Settings, "설정", onSettings)
        }
    Box(Modifier.weight(1f).fillMaxWidth()) {
        LazyColumn(Modifier.fillMaxSize().glassSource(), contentPadding = PaddingValues(bottom = 110.dp)) {
            item { SearchField() }
            item { SectionLabel("열린 세션", open.size.toString()) }
            item { Group { open.forEachIndexed { i, s -> SessionRow(s, i > 0, onOpen) } } }
            item { SectionLabel("서버") }
            item {
                Group {
                    Hub.servers(states).forEachIndexed { i, sv ->
                        val st = states.firstOrNull { it.server.name == sv.name }
                        val sub = when {
                            st?.error != null -> st.error.message ?: "접속하지 못했어요"
                            // 아직 한 번도 훑지 못했으면 세어 본 적이 없다. "세션 0개"가 먼저 비치지 않게 한다.
                            st != null && st.overview == null -> "접속하는 중"
                            else -> "세션 ${sv.sessionCount}개"
                        }
                        ListRow(Lucide.Server, sv.name, sub, onClick = { onServer(sv.name) }) {
                            FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp)
                        }
                    }
                }
            }
            item { SectionLabel("최근") }
            item { Group { recent.forEachIndexed { i, s -> SessionRow(s, i > 0, onOpen) } } }
        }
        BottomBar(Modifier.align(Alignment.BottomCenter).navigationBarsPadding(), showSettings = false, onSettings = onSettings, onNew = onNew)
    }
    }
}

@Composable
private fun SessionRow(s: Session, divider: Boolean, onOpen: (String) -> Unit) {
    ListRow(
        Lucide.Terminal, s.name, "${s.server}, 창 ${s.windows.size}",
        monoTitle = true, onClick = { onOpen(s.key) }, onLongClick = { SessionMenu.open(s.key) },
    ) { StateMark(s.state, s.lastSeen) }
}

@Composable
private fun SearchField() {
    val c = Fm.colors
    Row(
        Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            .fillMaxWidth()
            .height(44.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(c.surface)
            .clickable(role = Role.Button) {}
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(Lucide.Search, c.muted, null, 18.dp)
        Spacer(Modifier.width(10.dp))
        FmText("세션, 서버 찾기", Fm.type.body, c.muted)
    }
}

/** 자주 누르는 동작은 엄지가 닿는 아래에. */
@Composable
private fun BottomBar(modifier: Modifier, showSettings: Boolean, onSettings: () -> Unit, onNew: () -> Unit) {
    val c = Fm.colors
    Row(
        modifier
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .fillMaxWidth()
            .glass()
            .padding(5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            Modifier.weight(1f).height(44.dp).clickable(role = Role.Button) {}.padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FmIcon(Lucide.Command, c.muted, null, 18.dp)
            Spacer(Modifier.width(10.dp))
            FmText("명령 실행", Fm.type.body, c.muted)
        }
        GlassIconButton(Lucide.Settings, "설정", onSettings)
        GlassAction("새 세션", Lucide.Plus, onNew)
    }
}

@Composable
private fun ExpandedHome(
    onOpen: (String) -> Unit,
    onSettings: () -> Unit,
    onServer: (String) -> Unit,
    onPort: (Int) -> Unit,
    newSession: Boolean,
    onNewSession: (Boolean) -> Unit,
) {
    val onNew = { onNewSession(true) }
    val c = Fm.colors
    val states by Hub.states.collectAsState()
    val prefs = LocalPrefs.current
    // 터미널과 같은 판: 왼쪽 사이드바(세션·서버·포트), 오른쪽은 둥근 카드 판. 서버는 사이드바에서 고른다.
    Row(Modifier.fillMaxSize().background(c.surface)) {
        Sidebar("", onSession = onOpen, onServer = onServer, onPort = onPort)
        Box(Modifier.weight(1f).fillMaxSize().clip(RoundedCornerShape(8.dp)).background(c.bg)) {
            LazyVerticalGrid(
                GridCells.Adaptive(240.dp),
                modifier = Modifier.fillMaxSize().glassSource(),
                contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = 10.dp, bottom = 80.dp),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                items(sortedForHome(prefs.ordered(Hub.sessions(states)) { it.key }), key = { it.key }) { s -> SessionCard(s) { onOpen(s.key) } }
            }
            BottomBar(Modifier.align(Alignment.BottomCenter).navigationBarsPadding().widthIn(max = 520.dp), showSettings = true, onSettings = onSettings, onNew = onNew)
        }
        // 새 세션은 오른쪽에 위아래 꽉 찬 패널. 카드 판은 옆으로만 좁아진다.
        AnimatedVisibility(newSession, enter = expandHorizontally() + fadeIn(), exit = shrinkHorizontally() + fadeOut()) {
            NewSessionPanel(
                onDismiss = { onNewSession(false) },
                onCreate = { name -> onNewSession(false); onOpen(name) },
                modifier = Modifier.padding(start = 6.dp).width(320.dp),
            )
        }
    }
}

@Composable
private fun SessionCard(s: Session, onClick: () -> Unit) {
    val c = Fm.colors
    // 판은 검정이라 카드는 한 단계 위(surface)로 띄우고, 머리는 그보다 한 단계 더 밝게.
    val bg = if (s.state == SessionState.WaitingApproval) c.waitSurface else c.surface2
    // 이름 한 줄 아래로 터미널이 카드 끝까지 꽉 찬다.
    Column(
        Modifier
            .clip(RoundedCornerShape(8.dp))
            .background(bg)
            .longClickable(onClick) { SessionMenu.open(s.key) },
    ) {
        Row(Modifier.fillMaxWidth().height(26.dp).padding(horizontal = 10.dp), verticalAlignment = Alignment.CenterVertically) {
            FmText(s.name, Fm.type.mono, c.text)
            FmText("  ${s.server}, 창 ${s.windows.size}", Fm.type.caption, c.muted, Modifier.weight(1f))
            StateMark(s.state, s.lastSeen)
        }
        val preview = s.windows.firstOrNull { w -> w.active }?.panes.orEmpty().let { ps -> ps.firstOrNull { it.waiting } ?: ps.firstOrNull() }
            ?: s.windows.firstOrNull()?.panes?.firstOrNull()
        Box(Modifier.fillMaxWidth().height(160.dp).sharedSession(s.key).background(c.surface)) { FakeTerminal(preview?.lines.orEmpty().takeLast(8)) }
    }
}
