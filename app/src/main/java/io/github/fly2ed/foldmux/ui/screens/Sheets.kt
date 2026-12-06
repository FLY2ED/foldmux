package io.github.fly2ed.foldmux.ui.screens

import io.github.fly2ed.foldmux.ui.components.glass
import androidx.compose.runtime.remember
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.ui.platform.LocalContext
import androidx.activity.compose.BackHandler
import androidx.compose.runtime.Stable
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.verticalScroll
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.data.Hub
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.launch
import io.github.fly2ed.foldmux.data.Session
import io.github.fly2ed.foldmux.data.TmuxWindow
import io.github.fly2ed.foldmux.ui.components.ChipButton
import io.github.fly2ed.foldmux.ui.components.FakeTerminal
import io.github.fly2ed.foldmux.ui.components.FmField
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmSheet
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.Group
import io.github.fly2ed.foldmux.ui.components.ListRow
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.Pill
import io.github.fly2ed.foldmux.ui.components.PrimaryButton
import io.github.fly2ed.foldmux.ui.components.SectionLabel
import io.github.fly2ed.foldmux.ui.components.Segmented
import io.github.fly2ed.foldmux.ui.components.TmuxLayout
import io.github.fly2ed.foldmux.ui.components.pickedPlace
import io.github.fly2ed.foldmux.ui.theme.Fm

/** tmux는 세션 이름의 점과 콜론을 밑줄로 바꿔 저장한다. 미리 같은 이름을 보여 준다. */
fun tmuxSessionName(raw: String): String = raw.trim().replace('.', '_').replace(':', '_')

/** S7 새 세션. 이름 칸에 바로 커서가 가 있어 키보드가 같이 올라온다. 접은 화면은 바텀 시트. */
@Composable
fun NewSessionSheet(visible: Boolean, onDismiss: () -> Unit, onCreate: (String) -> Unit) {
    val form = rememberNewSessionForm()
    // 열 때마다 빈 칸에서 시작한다(터미널 화면처럼 시트가 계속 붙어 있는 곳에서도).
    LaunchedEffect(visible) { if (visible && !form.busy) { form.name = ""; form.dir = ""; form.tried = false; form.failure = null } }
    val submit = rememberSubmit(form, onCreate)
    FmSheet(visible, onDismiss, "새 세션") {
        NewSessionFields(form)
        Spacer(Modifier.height(14.dp))
        PrimaryButton(
            if (form.busy) "만드는 중" else "만들기", submit,
            Modifier.padding(horizontal = 12.dp).fillMaxWidth(), Lucide.Plus,
        )
    }
}

/**
 * 펼친 화면의 새 세션. 오른쪽에 위아래 꽉 찬 패널로 연다(웹 미리보기와 같은 자리).
 * 만들기 버튼을 머리에 두어 키보드가 아래를 덮어도 가려지지 않는다.
 */
@Composable
fun NewSessionPanel(onDismiss: () -> Unit, onCreate: (String) -> Unit, modifier: Modifier = Modifier) {
    val c = Fm.colors
    val form = rememberNewSessionForm()
    val submit = rememberSubmit(form, onCreate)
    BackHandler(onBack = onDismiss)
    Column(modifier.fillMaxHeight().clip(RoundedCornerShape(8.dp)).background(c.bg).navigationBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "새 세션 닫기", onClick = onDismiss),
                contentAlignment = Alignment.Center,
            ) { FmIcon(Lucide.X, c.text, null, 18.dp) }
            FmText("새 세션", Fm.type.heading, c.text, Modifier.weight(1f).padding(start = 4.dp))
            ChipButton(if (form.busy) "만드는 중" else "만들기", Lucide.Plus, on = true, onClick = submit)
        }
        Column(Modifier.weight(1f).verticalScroll(rememberScrollState()).imePadding()) {
            NewSessionFields(form)
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Stable
class NewSessionForm {
    var name by mutableStateOf("")
    var dir by mutableStateOf("")
    var server by mutableStateOf(0)
    var tried by mutableStateOf(false)
    var busy by mutableStateOf(false)
    var failure by mutableStateOf<String?>(null)
    val saved get() = tmuxSessionName(name)
}

@Composable
private fun rememberNewSessionForm(): NewSessionForm = remember { NewSessionForm() }

/**
 * 만들기 누름. 실제 서버가 있으면 서버에 세션을 만든 뒤 "서버/이름" 키로 연다.
 * 예시 화면이면 이름만 넘긴다.
 */
@Composable
private fun rememberSubmit(f: NewSessionForm, onCreate: (String) -> Unit): () -> Unit {
    val scope = rememberCoroutineScope()
    val states = Hub.states.collectAsState().value
    return {
        f.tried = true
        val name = f.saved
        if (name.isNotEmpty() && !f.busy) {
            if (states.isEmpty()) onCreate(name)
            else {
                val server = Hub.servers(states).getOrNull(f.server)?.name ?: Hub.servers(states).first().name
                f.busy = true
                f.failure = null
                scope.launch {
                    val err = Hub.createSession(server, name, f.dir.trim())
                    f.busy = false
                    if (err == null) onCreate("$server/$name") else f.failure = err
                }
            }
        }
    }
}

@Composable
private fun NewSessionFields(f: NewSessionForm) {
    val saved = f.saved
    FmField(
        "이름", f.name, { f.name = it }, placeholder = "dev", mono = true, autoFocus = true,
        error = if (f.tried && saved.isEmpty()) "이름을 넣어 주세요" else null,
        help = if (saved != f.name.trim() && saved.isNotEmpty()) "점(.)과 콜론(:)은 _로 바뀌어 저장돼요: $saved" else null,
    )
    FmField("시작 폴더", f.dir, { f.dir = it }, placeholder = "~ (홈)", mono = true)
    if (Hub.demo) Row(Modifier.padding(horizontal = 12.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("~/webapp", "~/api", "~/foldmux").forEach { ChipButton(it, Lucide.Folder, f.dir == it) { f.dir = it } }
    }
    val servers = Hub.servers(Hub.states.collectAsState().value)
    if (servers.size > 1) {
        SectionLabel("서버")
        Segmented(servers.map { it.name }, f.server.coerceIn(0, servers.lastIndex), { f.server = it }, Modifier.padding(horizontal = 12.dp).fillMaxWidth())
    }
    f.failure?.let { FmText(it, Fm.type.caption, Fm.colors.error, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp), maxLines = 3) }
}

/**
 * S9 패인. 지금 창의 패인을 미리보기 카드로 보여 주고, 누르면 그 패인으로 간다. 나누기도 여기서 한다.
 * 패인이 여럿이면 펼친 화면에서 볼 패인만 골라 앱 안 배치를 따로 정할 수 있다. tmux 쪽은 그대로다.
 */
@Composable
fun PanesSheet(
    visible: Boolean,
    window: TmuxWindow,
    selected: Int,
    onDismiss: () -> Unit,
    onPick: (pane: Int) -> Unit,
    picks: List<Int> = emptyList(),
    onPicks: (List<Int>) -> Unit = {},
    onSplit: (sideBySide: Boolean) -> Unit = {},
) {
    val c = Fm.colors
    val live = LocalLive.current
    FmSheet(visible, onDismiss, "패인") {
        FmText(
            "${window.index} ${window.name} · 패인 ${window.allPanes.size}개", Fm.type.caption, c.muted,
            Modifier.padding(start = 20.dp, bottom = 10.dp),
        )
        LayoutPreview(window) { p, m ->
            PreviewCard(
                paneLines(p, live), "${p.index + 1}",
                if (p.waiting) "${p.title} · 승인 대기" else listOf(p.title, p.program).filter { it.isNotEmpty() }.distinct().joinToString(" · "),
                p.waiting, p.index == selected, "${p.index + 1}번 패인으로", m,
            ) { onPick(p.index) }
        }
        if (window.allPanes.size > 1) {
            Row(
                Modifier.padding(start = 20.dp, end = 12.dp, top = 16.dp).fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmText("펼친 화면에서 볼 패인", Fm.type.label, c.muted, Modifier.weight(1f))
                if (picks.isNotEmpty()) ChipButton("tmux 그대로", Lucide.Undo) { onPicks(emptyList()) }
            }
            Row(
                Modifier.padding(top = 8.dp).fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                window.allPanes.forEach { p ->
                    val at = picks.indexOf(p.index)
                    ChipButton(
                        if (at >= 0) "${p.index + 1} ${p.title} · ${pickedPlace(at, picks.size)}" else "${p.index + 1} ${p.title}",
                        on = at >= 0,
                    ) {
                        onPicks(if (at >= 0) picks - p.index else if (picks.size < 4) picks + p.index else picks)
                    }
                }
            }
            FmText(
                "고른 순서대로 왼쪽부터 놓여요. 최대 4개, tmux 배치는 바뀌지 않아요.",
                Fm.type.caption, c.muted, Modifier.padding(start = 20.dp, end = 20.dp, top = 10.dp), maxLines = 2,
            )
        }
        Row(
            Modifier.padding(horizontal = 12.dp, vertical = 16.dp).fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            ChipButton("좌우로 나누기", Lucide.SplitH) { onSplit(true) }
            ChipButton("위아래로 나누기", Lucide.SplitV) { onSplit(false) }
        }
    }
}

/** 단축키 한 줄: 보내는 키와 뜻. */
data class Shortcut(val key: String, val desc: String)

object Shortcuts {
    val groups = listOf(
        "Claude Code" to listOf(
            Shortcut("/resume", "이어 하기"), Shortcut("/model", "모델 바꾸기"), Shortcut("/compact", "대화 줄이기"),
            Shortcut("/clear", "새로 시작"), Shortcut("/usage", "사용량"), Shortcut("/status", "상태"),
        ),
        "tmux" to listOf(
            Shortcut("^B c", "새 창"), Shortcut("^B \"", "위아래 나누기"), Shortcut("^B %", "좌우 나누기"),
            Shortcut("^B z", "크게 보기"), Shortcut("^B n", "다음 창"), Shortcut("^B d", "떠나기"),
        ),
        "셸" to listOf(
            Shortcut("^C", "멈추기"), Shortcut("^D", "끝내기"), Shortcut("^L", "화면 지우기"),
            Shortcut("^R", "기록 찾기"), Shortcut("^Z", "잠시 멈춤"),
        ),
    )
}

/** S11 단축키. 누르면 지금 pane에 바로 보낸다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun ShortcutSheet(visible: Boolean, onDismiss: () -> Unit, onSend: (Shortcut) -> Unit) {
    FmSheet(visible, onDismiss, "단축키") {
        Shortcuts.groups.forEach { (name, list) ->
            SectionLabel(name)
            FlowRow(
                Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                list.forEach { s -> ShortcutChip(s) { onSend(s) } }
                if (name == "셸") ChipButton("추가", Lucide.Plus) {}
            }
        }
    }
}

@Composable
fun ShortcutChip(s: Shortcut, onClick: () -> Unit) {
    val c = Fm.colors
    Row(
        Modifier.height(36.dp).clip(CircleShape).background(c.surface2).clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmText(s.key, Fm.type.mono, c.text)
        Spacer(Modifier.width(7.dp))
        FmText(s.desc, Fm.type.caption, c.muted)
    }
}

/**
 * S12 작성창. 시트 대신 아래 알약이 그대로 한 줄 입력 칸이 된다.
 * 받는 pane은 지금 보고 있는 pane. 못 보냈으면 글을 그대로 두고 다시 보내기로 바뀐다.
 */
@Composable
fun ComposeBar(
    target: Pane,
    text: String,
    onText: (String) -> Unit,
    failed: Boolean,
    onSend: () -> Unit,
    onClose: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Fm.colors
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    val canSend = text.isNotBlank()
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        AnimatedVisibility(failed) {
            FmText("연결이 끊겨 못 보냈어요. 글은 그대로 있어요", Fm.type.caption, c.error, Modifier.padding(bottom = 4.dp))
        }
        Row(Modifier.fillMaxWidth().glass().padding(3.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(38.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "작성 닫기", onClick = onClose),
                contentAlignment = Alignment.Center,
            ) { FmIcon(Lucide.X, c.muted, "작성 닫기", 18.dp) }
            val style = Fm.type.body.copy(color = c.text)
            BasicTextField(
                text, onText,
                maxLines = 4,
                textStyle = style,
                cursorBrush = SolidColor(c.text),
                modifier = Modifier.weight(1f).focusRequester(focus).padding(horizontal = 6.dp, vertical = 9.dp),
                decorationBox = { inner ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (text.isEmpty()) FmText("${target.title}에 작성", style, c.muted)
                        inner()
                    }
                },
            )
            Box(
                Modifier.size(38.dp).clip(CircleShape)
                    .background(if (failed) c.error else if (canSend) c.accent else Color.Transparent)
                    .clickable(enabled = canSend, role = Role.Button, onClickLabel = if (failed) "다시 보내기" else "보내기", onClick = onSend),
                contentAlignment = Alignment.Center,
            ) {
                FmIcon(
                    if (failed) Lucide.Refresh else Lucide.ArrowUp,
                    if (failed || canSend) c.onAccent else c.muted,
                    if (failed) "다시 보내기" else "보내기", 17.dp,
                )
            }
        }
    }
}

/** localhost·127.0.0.1 주소인지. 이런 링크는 서버 쪽 포트라 폰에서 그냥 열면 안 열린다. */
fun isLocalLink(url: String): Boolean {
    val host = linkHost(url)
    return host == "localhost" || host == "127.0.0.1" || host == "0.0.0.0"
}

/** 폰 기본 브라우저로 연다. 열 앱이 없으면 조용히 넘어간다. */
fun openInBrowser(ctx: Context, url: String) {
    runCatching { ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
}

/** 링크의 실제 host. 메뉴에 그대로 보여 줘서 어디로 가는지 알게 한다. */
fun linkHost(url: String): String = url.substringAfter("://").substringBefore('/').substringBefore(':')

fun linkPort(url: String): Int? = url.substringAfter("://").substringBefore('/').substringAfter(':', "").toIntOrNull()

/** S14 링크를 길게 누르면. 바깥 링크와 localhost 링크의 메뉴가 다르다. */
@Composable
fun LinkMenuSheet(
    url: String?,
    serverName: String,
    onDismiss: () -> Unit,
    onPreview: (String) -> Unit,
    onChrome: (Int) -> Unit,
    onToCompose: (String) -> Unit,
) {
    val c = Fm.colors
    val clip = LocalClipboardManager.current
    val ctx = LocalContext.current
    val u = url ?: ""
    val local = isLocalLink(u)
    val port = linkPort(u) ?: 80
    FmSheet(url != null, onDismiss) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) {
            FmText(if (local) "localhost:$port" else linkHost(u), Fm.type.heading, c.text)
            FmText(if (local) "${serverName}의 ${port} 포트" else u, Fm.type.caption, c.muted, maxLines = 2)
        }
        Group(Modifier.padding(top = 8.dp)) {
            if (local) {
                ListRow(Lucide.Monitor, "옆에 열기", "앱 안 미리보기", onClick = { onPreview(u) }) { Pill("PRO", c.onAccent, c.accent) }
                ListRow(Lucide.Globe, "Chrome으로 열기", "폰 ${port} 포트를 $serverName ${port}에 이어요", onClick = { onChrome(port) })
            } else {
                ListRow(Lucide.Monitor, "앱 안에서 열기", "터미널을 보면서 같이 봐요", onClick = { onPreview(u) })
                ListRow(Lucide.External, "브라우저로 열기", onClick = { openInBrowser(ctx, u); onDismiss() })
            }
            ListRow(Lucide.Copy, "링크 복사", onClick = { clip.setText(AnnotatedString(u)); onDismiss() })
            if (!local) ListRow(Lucide.Pen, "작성창에 넣기", onClick = { onToCompose(u) })
        }
        Spacer(Modifier.heightIn(min = 8.dp))
    }
}
