package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.Sample
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import io.github.fly2ed.foldmux.data.AuthKind
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.data.Server
import io.github.fly2ed.foldmux.ssh.ConnectError
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import io.github.fly2ed.foldmux.ui.components.ChipButton
import io.github.fly2ed.foldmux.ui.components.FmField
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.Group
import io.github.fly2ed.foldmux.ui.components.IconBadge
import io.github.fly2ed.foldmux.ui.components.IconButton
import io.github.fly2ed.foldmux.ui.components.ListRow
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.PrimaryButton
import io.github.fly2ed.foldmux.ui.components.SecondaryButton
import io.github.fly2ed.foldmux.ui.components.SectionLabel
import io.github.fly2ed.foldmux.ui.components.Segmented
import io.github.fly2ed.foldmux.ui.components.StateMark
import io.github.fly2ed.foldmux.ui.components.SubScreen
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 서버 추가 칸 검사. 틀린 칸 이름 → 이유. 순수 함수라 테스트한다. */
object ServerForm {
    fun errors(host: String, user: String, port: String, name: String = "", taken: Set<String> = emptySet()): Map<String, String> = buildMap {
        if (host.isBlank()) put("host", "주소를 넣어 주세요")
        else if (host.trim().contains(' ')) put("host", "주소에 빈칸이 있어요")
        if (user.isBlank()) put("user", "계정을 넣어 주세요")
        val p = port.trim().toIntOrNull()
        if (p == null || p !in 1..65535) put("port", "포트는 1부터 65535 사이 숫자예요")
        val n = nameOf(name, host)
        if ('/' in n) put("name", "이름에 / 는 쓸 수 없어요")
        else if (n.isNotEmpty() && n in taken) put("name", "같은 이름의 서버가 있어요")
    }

    /** 이름을 비우면 주소를 이름으로 쓴다. */
    fun nameOf(name: String, host: String): String = name.trim().ifEmpty { host.trim() }
}

/**
 * S2 서버 추가. 저장 버튼은 늘 눌리고, 틀린 칸은 그 칸 아래에 알려 준다.
 * @param editing 고칠 서버 이름. 칸을 그 서버 값으로 채우고, 비밀번호를 비워 두면 예전 것을 쓴다.
 */
@Composable
fun AddServerScreen(onBack: () -> Unit, onSaved: (String) -> Unit, editing: String? = null) {
    val c = Fm.colors
    val old = remember(editing) { editing?.let { Hub.server(it) } }
    var name by rememberSaveable { mutableStateOf(old?.name ?: "") }
    var host by rememberSaveable { mutableStateOf(old?.host ?: "") }
    var user by rememberSaveable { mutableStateOf(old?.user ?: "") }
    var port by rememberSaveable { mutableStateOf((old?.port ?: 22).toString()) }
    var auth by rememberSaveable { mutableStateOf(old?.auth?.ordinal ?: AuthKind.Tailscale.ordinal) }
    var password by rememberSaveable { mutableStateOf("") }
    var advanced by rememberSaveable { mutableStateOf(!old?.tmuxPath.isNullOrEmpty()) }
    var tmuxPath by rememberSaveable { mutableStateOf(old?.tmuxPath ?: "") }
    var tried by rememberSaveable { mutableStateOf(false) }
    val taken = Hub.states.collectAsState().value.map { it.server.name }.filter { it != editing }.toSet()
    val errors = if (tried) ServerForm.errors(host, user, port, name, taken) else emptyMap()
    val kind = AuthKind.entries[auth]

    SubScreen(if (old != null) "서버 고치기" else "서버 추가", onBack) {
        SectionLabel("어디로")
        FmField("이름", name, { name = it }, placeholder = host.trim().ifEmpty { "Mac mini" }, error = errors["name"])
        FmField("주소", host, { host = it }, placeholder = "macmini 또는 100.87.0.12", mono = true, error = errors["host"])
        Row {
            FmField("계정", user, { user = it }, Modifier.weight(1f), placeholder = "me", mono = true, error = errors["user"])
            // 숫자 키패드는 완료 키가 없는 기기가 많아 일반 키보드를 쓴다.
            FmField("포트", port, { port = it }, Modifier.width(120.dp), mono = true, error = errors["port"])
        }

        SectionLabel("로그인 방법")
        Segmented(AuthKind.entries.map { it.label }, auth, { auth = it }, Modifier.padding(horizontal = 12.dp).fillMaxWidth())
        Spacer(Modifier.height(6.dp))
        when (kind) {
            AuthKind.Password -> FmField(
                null, password, { password = it },
                placeholder = if (old?.auth == AuthKind.Password) "그대로 두면 예전 비밀번호" else "비밀번호",
                password = true, help = "이 폰의 안전한 저장소에만 둬요",
            )
            AuthKind.Key -> FmText(
                "이 폰의 ed25519 키로 들어가요. 서버에 키가 없으면 다음 화면에서 비밀번호로 한 번 넣어요",
                Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), maxLines = 3,
            )
            AuthKind.Tailscale -> FmText(
                "Tailscale SSH가 켜진 서버는 비밀번호 없이 들어가요",
                Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp, vertical = 6.dp), maxLines = 2,
            )
        }

        Row(
            Modifier.padding(top = 14.dp).fillMaxWidth().clickable(role = Role.Button) { advanced = !advanced }
                .padding(horizontal = 20.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FmText("고급", Fm.type.label, c.muted, Modifier.weight(1f))
            FmIcon(if (advanced) Lucide.ChevronLeft else Lucide.ChevronRight, c.muted, null, 16.dp)
        }
        AnimatedVisibility(advanced) {
            FmField("tmux 위치", tmuxPath, { tmuxPath = it }, placeholder = "비우면 알아서 찾아요", mono = true, help = "예: /opt/homebrew/bin/tmux")
        }

        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            "저장하고 연결",
            {
                tried = true
                if (ServerForm.errors(host, user, port, name, taken).isEmpty()) {
                    val n = ServerForm.nameOf(name, host)
                    val h = host.trim()
                    val u = user.trim()
                    val server = Server(
                        name = n, address = "$u@$h", sessionCount = 0, login = kind.label, tmux = null,
                        host = h, port = port.trim().toInt(), user = u, auth = kind, tmuxPath = tmuxPath.trim(),
                    )
                    Hub.saveServer(
                        server, password.takeIf { kind == AuthKind.Password }, replacing = editing,
                        keepPassword = kind == AuthKind.Password && old?.auth == AuthKind.Password,
                    )
                    onSaved(n)
                }
            },
            Modifier.padding(horizontal = 12.dp).fillMaxWidth(),
        )
    }
}

/**
 * 저장한 서버에 실제로 들어가 본다. 지문 확인이 필요하면 지문을, 키가 없으면 키 넣기로, 그 밖의 문제는 이유를 보여 준다.
 */
@Composable
fun ServerCheckScreen(name: String, onCancel: () -> Unit, onDone: () -> Unit, onKeySetup: () -> Unit, onEdit: () -> Unit) {
    val c = Fm.colors
    var attempt by remember { mutableIntStateOf(0) }
    var checking by remember { mutableStateOf(true) }
    var error by remember { mutableStateOf<ConnectError?>(null) }
    LaunchedEffect(name, attempt) {
        checking = true
        error = Hub.check(name)
        checking = false
        if (error == null) onDone()
    }
    val e = error
    when {
        checking || e == null -> CenterPanel {
            IconBadge(Lucide.Server, c.text)
            Spacer(Modifier.height(18.dp))
            FmText("$name 에 연결하는 중", Fm.type.title, c.text, maxLines = 2)
            Spacer(Modifier.height(8.dp))
            FmText(Hub.server(name)?.address ?: "", Fm.type.mono, c.muted)
            Spacer(Modifier.height(24.dp))
            SecondaryButton("취소", onCancel, Modifier.fillMaxWidth())
        }
        e is ConnectError.HostKey -> HostKeyScreen(
            e.problem.changed, onCancel,
            onConnect = { Hub.trust(e.problem); attempt++ },
            serverName = name, keyType = e.problem.keyType,
            fingerprint = e.problem.fingerprint, previous = e.problem.previous,
        )
        else -> CenterPanel {
            IconBadge(Lucide.Alert, c.error)
            Spacer(Modifier.height(18.dp))
            FmText(
                when (e) {
                    is ConnectError.Auth -> "로그인하지 못했어요"
                    is ConnectError.Network -> "서버에 닿지 않아요"
                    is ConnectError.NoTmux -> "tmux를 찾지 못했어요"
                    else -> "연결하지 못했어요"
                },
                Fm.type.title, c.text,
            )
            Spacer(Modifier.height(8.dp))
            FmText(
                e.message + if (e is ConnectError.NoTmux) ". 고급에서 tmux 위치를 적어 주세요" else "",
                Fm.type.body, c.muted, maxLines = 4,
            )
            Spacer(Modifier.height(24.dp))
            val keyMissing = e is ConnectError.Auth && e.kind == AuthKind.Key
            if (keyMissing) {
                PrimaryButton("키 넣기", onKeySetup, Modifier.fillMaxWidth(), Lucide.Key)
                Spacer(Modifier.height(8.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("서버 고치기", onEdit, Modifier.weight(1f))
                if (keyMissing) SecondaryButton("다시 시도", { attempt++ }, Modifier.weight(1f))
                else PrimaryButton("다시 시도", { attempt++ }, Modifier.weight(1f))
            }
            Spacer(Modifier.height(8.dp))
            SecondaryButton("나중에", onCancel, Modifier.fillMaxWidth())
        }
    }
}

/** S3 서버 확인. 처음 보는 서버면 지문을 보여 주고, 지문이 바뀌었으면 기본값이 "연결 안 함"이다. */
@Composable
fun HostKeyScreen(
    changed: Boolean,
    onCancel: () -> Unit,
    onConnect: () -> Unit,
    serverName: String = "Mac mini",
    keyType: String = "ssh-ed25519",
    fingerprint: String = Sample.fingerprint,
    previous: String? = Sample.oldFingerprint,
) {
    val c = Fm.colors
    val algo = keyAlgo(keyType)
    CenterPanel {
        IconBadge(if (changed) Lucide.Alert else Lucide.Shield, if (changed) c.error else c.text)
        Spacer(Modifier.height(18.dp))
        FmText(if (changed) "서버 지문이 바뀌었어요" else "처음 연결하는 서버예요", Fm.type.title, c.text)
        Spacer(Modifier.height(8.dp))
        FmText(
            if (changed) "서버를 다시 설치했다면 괜찮아요. 아니라면 누가 중간에서 가로채고 있을 수 있어요."
            else "$serverName 의 지문이 아래와 같은지 확인해 주세요. 한 번 확인하면 다음부터 묻지 않아요.",
            Fm.type.body, c.muted, maxLines = 3,
        )
        Spacer(Modifier.height(20.dp))
        if (changed) {
            Fingerprint("전에 본 지문", previous ?: "", c.muted)
            Spacer(Modifier.height(8.dp))
            Fingerprint("지금 지문", fingerprint, c.error)
        } else {
            Fingerprint(algo.uppercase(), fingerprint, c.text)
        }
        FmText("서버에서 확인: ssh-keygen -lf /etc/ssh/ssh_host_${algo}_key.pub", Fm.type.caption, c.muted, Modifier.padding(top = 10.dp), maxLines = 2)
        Spacer(Modifier.height(24.dp))
        if (changed) {
            PrimaryButton("연결 안 함", onCancel, Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            SecondaryButton("바뀐 걸 알고 있어요, 연결", onConnect, Modifier.fillMaxWidth())
        } else {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SecondaryButton("취소", onCancel, Modifier.weight(1f))
                PrimaryButton("연결", onConnect, Modifier.weight(1f))
            }
        }
    }
}

/** `ssh-ed25519`, `ecdsa-sha2-nistp256` 같은 키 이름에서 호스트 키 파일 이름에 쓰는 부분. */
internal fun keyAlgo(keyType: String): String = when {
    "ed25519" in keyType -> "ed25519"
    keyType.startsWith("ecdsa") -> "ecdsa"
    "rsa" in keyType -> "rsa"
    else -> keyType.removePrefix("ssh-")
}

@Composable
private fun Fingerprint(label: String, value: String, color: Color) {
    val c = Fm.colors
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface).padding(14.dp)) {
        FmText(label, Fm.type.label, c.muted)
        Spacer(Modifier.height(4.dp))
        FmText(value, Fm.type.mono, color, maxLines = 2)
    }
}

/** 가운데 좁은 칸. 확인·오류처럼 한 가지만 묻는 화면. */
@Composable
fun CenterPanel(content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().navigationBarsPadding(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 460.dp).fillMaxWidth().verticalScroll(rememberScrollState()).padding(24.dp),
            horizontalAlignment = Alignment.Start,
        ) { content() }
    }
}

/**
 * S4 키 넣기. 키를 만들고, 키로 들어가 보고, 안 되면 비밀번호로 한 번만 넣는다.
 * @param server 키를 넣을 서버. 없으면(설정에서 열었을 때) 공개키만 보여 준다.
 */
@Composable
fun KeySetupScreen(server: String?, onBack: () -> Unit, onDone: () -> Unit) {
    val c = Fm.colors
    val clip = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    var password by rememberSaveable { mutableStateOf("") }
    var copied by rememberSaveable { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var failure by remember { mutableStateOf<String?>(null) }
    val demo = Hub.demo
    val publicKey by produceState(if (demo) Sample.publicKey else "", demo) {
        if (!demo) value = withContext(Dispatchers.IO) { runCatching { Hub.identity.publicLine() }.getOrNull() } ?: ""
    }
    val states by Hub.states.collectAsState()
    val keyRejected = server != null && (states.firstOrNull { it.server.name == server }?.error as? ConnectError.Auth)?.kind == AuthKind.Key
    val label = server ?: if (demo) "Mac mini" else null

    SubScreen("SSH 키 넣기", onBack) {
        if (label != null) {
            SectionLabel("$label 에 이 폰의 키를 넣어요")
            Group {
                Step(1, "이 폰에서 키 만들기", "ed25519 키를 만들었어요. 비밀 키는 폰 밖으로 나가지 않아요", if (publicKey.isEmpty()) StepState.Now else StepState.Done)
                Step(2, "키로 연결해 보기", if (keyRejected || demo) "아직 서버에 키가 없어요" else "비밀번호로 넣은 뒤 바로 해 봐요", if (keyRejected || demo) StepState.Failed else StepState.Now)
                Step(3, "비밀번호로 한 번 넣기", "키를 넣는 데만 쓰고 저장하지 않아요", StepState.Now)
            }
            FmField(null, password, { password = it; failure = null }, Modifier.padding(top = 6.dp), placeholder = "$label 비밀번호", password = true)
            failure?.let { FmText(it, Fm.type.caption, c.error, Modifier.padding(horizontal = 20.dp, vertical = 4.dp), maxLines = 3) }
            PrimaryButton(
                if (busy) "넣는 중" else "키 넣기",
                {
                    when {
                        busy -> Unit
                        server == null -> onDone()
                        password.isEmpty() -> failure = "비밀번호를 넣어 주세요"
                        else -> {
                            busy = true
                            scope.launch {
                                val err = Hub.installKey(server, password)
                                busy = false
                                if (err == null) { password = ""; onDone() } else failure = err
                            }
                        }
                    }
                },
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp).fillMaxWidth(), Lucide.Key,
            )
        }

        SectionLabel(if (label != null) "직접 넣을래요" else "이 폰의 공개키")
        Group {
            Column(Modifier.padding(14.dp)) {
                FmText(publicKey.ifEmpty { "키를 만드는 중" }, Fm.type.mono, c.text, maxLines = 3)
                Spacer(Modifier.height(10.dp))
                FmText("서버의 ~/.ssh/authorized_keys 맨 끝에 붙여 넣으세요", Fm.type.caption, c.muted, maxLines = 2)
                Spacer(Modifier.height(10.dp))
                ChipButton(if (copied) "복사했어요" else "공개키 복사", if (copied) Lucide.Check else Lucide.Copy) {
                    if (publicKey.isNotEmpty()) { clip.setText(AnnotatedString(publicKey)); copied = true }
                }
            }
        }
    }
}

private enum class StepState { Done, Failed, Now }

@Composable
private fun Step(n: Int, title: String, desc: String, state: StepState) {
    val c = Fm.colors
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
        val (bg, fg) = when (state) {
            StepState.Done -> c.accent to c.onAccent
            StepState.Failed -> c.error.copy(alpha = 0.16f) to c.error
            StepState.Now -> c.surface3 to c.text
        }
        Box(Modifier.size(28.dp).clip(CircleShape).background(bg), contentAlignment = Alignment.Center) {
            when (state) {
                StepState.Done -> FmIcon(Lucide.Check, fg, null, 15.dp)
                StepState.Failed -> FmIcon(Lucide.X, fg, null, 15.dp)
                StepState.Now -> FmText("$n", Fm.type.bodyStrong, fg)
            }
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            FmText(title, Fm.type.bodyStrong, c.text)
            FmText(desc, Fm.type.caption, if (state == StepState.Failed) c.error else c.muted, maxLines = 2)
        }
    }
}

/**
 * S6 서버 화면. 세션 목록과 새 세션. 연결에 문제가 있으면 맨 위에 한 줄로 알리고 고칠 곳으로 보낸다.
 * @param noTmux 예시 화면에서 tmux 없음 안내를 보일 때
 */
@Composable
fun ServerScreen(
    name: String,
    noTmux: Boolean,
    onBack: () -> Unit,
    onOpen: (String) -> Unit,
    onNewSession: () -> Unit,
    onFix: (ConnectError?) -> Unit,
    onEdit: () -> Unit = {},
) {
    val c = Fm.colors
    val states by Hub.states.collectAsState()
    // 예시 화면(화면 모음)에서만 예시 값을 쓴다. 마지막 서버를 지우는 순간에 예시 서버가 비치지 않게 한다.
    val demo = states.isEmpty() && Hub.showcase
    val st = states.firstOrNull { it.server.name == name }
    val server = if (demo) Sample.server(name) else Hub.servers(states).firstOrNull { it.name == name }
    if (server == null) {
        CenterPanel {
            FmText("서버를 찾지 못했어요", Fm.type.title, c.text)
            Spacer(Modifier.height(16.dp))
            SecondaryButton("돌아가기", onBack, Modifier.fillMaxWidth())
        }
        return
    }
    val sessions = Hub.sessions(states).filter { it.server == server.name }
    val error = st?.error
    val loading = st?.loading == true
    var confirmRemove by remember { mutableStateOf(false) }
    SubScreen(
        server.name, onBack,
        action = { IconButton(Lucide.Refresh, "새로 고침", { if (!demo) Hub.refresh(name) }) },
    ) {
        FmText(
            "${server.address}, ${server.login}" + (server.tmux?.let { ", tmux $it" } ?: "") + if (loading) ", 훑는 중" else "",
            Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp),
        )
        val problem = when {
            error != null -> error.message ?: "연결하지 못했어요"
            noTmux -> "이 서버에서 tmux를 못 찾았어요"
            else -> null
        }
        if (problem != null) {
            Row(
                Modifier.padding(horizontal = 12.dp, vertical = 12.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp))
                    .background(c.waitSurface).padding(start = 14.dp, end = 8.dp, top = 8.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmIcon(Lucide.Alert, c.wait, null, 18.dp)
                Spacer(Modifier.width(10.dp))
                FmText(problem, Fm.type.body, c.text, Modifier.weight(1f), maxLines = 3)
                ChipButton(
                    when (error) {
                        is ConnectError.HostKey -> "지문 확인"
                        is ConnectError.Auth -> if (error.kind == AuthKind.Key) "키 넣기" else "서버 고치기"
                        is ConnectError.Network -> "다시 연결"
                        else -> "서버 고치기"
                    },
                    onClick = { onFix(error) },
                )
            }
        }
        SectionLabel("세션", sessions.size.toString())
        Group {
            if (sessions.isEmpty()) {
                FmText(
                    if (loading) "세션을 불러오는 중" else "아직 세션이 없어요",
                    Fm.type.body, c.muted, Modifier.padding(horizontal = 16.dp, vertical = 14.dp),
                )
            }
            sessions.forEach { s ->
                ListRow(Lucide.Terminal, s.name, "창 ${s.windows.size}", monoTitle = true, onClick = { onOpen(s.key) }) {
                    StateMark(s.state, s.lastSeen)
                }
            }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton("새 세션", onNewSession, Modifier.padding(horizontal = 12.dp).fillMaxWidth(), Lucide.Plus)
        if (!demo) {
            SectionLabel("서버")
            Group {
                ListRow(Lucide.Server, "서버 고치기", "주소, 계정, 로그인 방법, tmux 위치", onClick = onEdit) {
                    FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp)
                }
                ListRow(
                    Lucide.X, if (confirmRemove) "한 번 더 누르면 지워요" else "서버 지우기", "이 폰에서만 지워요. 서버의 세션은 그대로예요",
                    onClick = { if (confirmRemove) { Hub.removeServer(name); onBack() } else confirmRemove = true },
                ) {}
            }
        }
    }
}

/** 설정 › 서버 관리. */
@Composable
fun ServersScreen(onBack: () -> Unit, onServer: (String) -> Unit, onAdd: () -> Unit, onKeys: () -> Unit) {
    val c = Fm.colors
    val states by Hub.states.collectAsState()
    // 예시 화면(화면 모음)에서만 예시 값을 쓴다. 마지막 서버를 지우는 순간에 예시 서버가 비치지 않게 한다.
    val demo = states.isEmpty() && Hub.showcase
    val keyName by produceState(if (demo) "foldmux@z-fold8" else "", demo) {
        if (!demo) value = withContext(Dispatchers.IO) {
            runCatching { Hub.identity.publicLine(create = false) }.getOrNull()?.substringAfterLast(' ')
        } ?: "아직 만들지 않았어요"
    }
    SubScreen("서버 관리", onBack, action = { IconButton(Lucide.Plus, "서버 추가", onAdd) }) {
        SectionLabel("서버")
        Group {
            Hub.servers(states).forEach { sv ->
                val err = states.firstOrNull { it.server.name == sv.name }?.error
                ListRow(
                    Lucide.Server, sv.name,
                    err?.message ?: "${sv.address}, ${sv.login}, tmux ${sv.tmux ?: "확인 전"}",
                    onClick = { onServer(sv.name) },
                ) {
                    FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp)
                }
            }
        }
        SectionLabel("이 폰")
        Group {
            ListRow(Lucide.Key, "SSH 키", "ed25519, $keyName", onClick = onKeys) { FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp) }
        }
    }
}
