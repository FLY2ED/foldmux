package io.github.fly2ed.foldmux.data

enum class SessionState { Idle, Working, WaitingApproval }

/** left·top·width·height는 tmux가 알려 주는 글자 칸 단위 위치. width가 0이면 창 전체. */
data class Pane(
    val index: Int,
    val title: String,
    val program: String,
    val lines: List<String>,
    val waiting: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val width: Int = 0,
    val height: Int = 0,
    /** tmux pane 번호(`%7`이면 7). 예시 데이터는 -1. */
    val id: Int = -1,
    /** tmux에서 지금 고른 pane인지(`pane_active`). */
    val active: Boolean = false,
)

/** cols·rows는 창 전체 글자 칸 크기. pane 사이 경계선 한 칸을 포함한다. */
data class TmuxWindow(
    val index: Int,
    val name: String,
    val panes: List<Pane>,
    val cols: Int = 0,
    val rows: Int = 0,
    /** tmux 창 번호(`@5`면 5). 예시 데이터는 -1. */
    val id: Int = -1,
    val active: Boolean = false,
    /** tmux에서 pane 하나를 창 전체로 키운 상태(resize-pane -Z). 이때 panes에는 그 pane만 있다. */
    val zoomed: Boolean = false,
    /** 확대와 상관없이 창에 있는 pane 전부(자리 번호 순). 비어 있으면 [panes]와 같다. */
    val layout: List<Pane> = emptyList(),
) {
    /** 창에 있는 pane 전부. 확대 중이어도 가려진 pane까지 들어 있다. 고르기·자리 번호는 이것을 기준으로 한다. */
    val allPanes: List<Pane> get() = layout.ifEmpty { panes }
}
data class Session(
    val name: String,
    val server: String,
    val state: SessionState,
    val lastSeen: String,
    val windows: List<TmuxWindow>,
    val ports: List<Int> = emptyList(),
    /** 마지막 활동 시각(tmux session_activity, 초). 모르면 0. 목록을 최신순으로 세울 때 쓴다. */
    val activity: Long = 0,
) {
    /** 서버가 달라도 이름이 같은 세션이 있을 수 있어 화면 이동·목록 키는 이것으로 잡는다. */
    val key get() = "$server/$name"
}

/** 접속 방법. Tailscale은 Tailscale SSH가 인증을 맡아 따로 비밀번호·키를 보내지 않는다. */
enum class AuthKind(val label: String) { Password("비밀번호"), Key("SSH 키"), Tailscale("Tailscale") }

data class Server(
    val name: String,
    val address: String,
    val sessionCount: Int,
    val login: String = "Tailscale",
    val tmux: String? = "3.5a",
    val host: String = "",
    val port: Int = 22,
    val user: String = "",
    val auth: AuthKind = AuthKind.Tailscale,
    /** 비워 두면 PATH와 흔한 설치 위치에서 찾는다. */
    val tmuxPath: String = "",
)

/** 연결 기능이 붙기 전 화면을 그리기 위한 예시 값. */
object Sample {
    val servers = listOf(
        Server("Mac mini", "macbook@macmini", 5),
        Server("devbox", "me@devbox", 3, login = "SSH 키"),
    )

    const val fingerprint = "SHA256:3f9KxQ2m7Lw0bVd8RfT1nZpA6cYeHs4uJ5kGq9XoM2E"
    const val oldFingerprint = "SHA256:Yb7Tq1Lm0WcN3pZ8sVdK2rFh5JxA9uEg4oQi6MnB1tC"
    const val publicKey = "ssh-ed25519 AAAAC3NzaC1lZDI1NTE5AAAAIK7v2Lh9Qm3pX0sWbT8rYcN4dFj6aEu1oGzK5iHnR2Mq foldmux@z-fold8"

    fun server(name: String) = servers.firstOrNull { it.name == name } ?: servers.first()

    private val devPane = Pane(
        0, "dev", "npm",
        listOf(
            "~/webapp",
            "$ npm run dev",
            "",
            "Nuxt 3.17",
            " ➜ Local:",
            " http://localhost:3013/",
            "",
            "✔ Vite client 812ms",
            "✔ Nitro server 1.2s",
        ),
        left = 0, top = 0, width = 100, height = 25,
    )
    private val gitPane = Pane(1, "git", "zsh", listOf("$ git status", " M pages/index.vue", "$ gh pr view 173 --web", "https://github.com/h3nock/remux/pull/173", "$ "), left = 101, top = 0, width = 60, height = 25)
    private val claudePane = Pane(
        2, "claude", "Claude Code",
        listOf(
            "● Claude Code",
            "> 히어로 버튼 색 바꿔줘",
            "",
            "● Bash(npm run build)",
            "  Do you want to proceed?",
            "  ❯ 1. Yes",
            "    2. No",
        ),
        waiting = true,
        left = 0, top = 26, width = 161, height = 30,
    )

    // PC에서 4×2로 띄워 둔 창. 폰에서는 몇 개만 골라 보는 예시로 쓴다.
    private val agentPanes = listOf("api", "web", "worker", "db", "claude-1", "claude-2", "test", "logs").mapIndexed { i, name ->
        val col = i % 4
        val row = i / 4
        Pane(
            i, name, if (name.startsWith("claude")) "Claude Code" else "zsh",
            listOf("~/webapp", "$ $name", if (name == "claude-2") "● 승인을 기다려요" else "✔ 실행 중"),
            waiting = name == "claude-2",
            left = col * 40, top = row * 28, width = if (col == 3) 41 else 39, height = if (row == 0) 27 else 28,
        )
    }

    val sessions = listOf(
        Session(
            "webapp", "Mac mini", SessionState.WaitingApproval, "지금",
            listOf(
                TmuxWindow(1, "dev", listOf(devPane, gitPane, claudePane), cols = 161, rows = 56),
                TmuxWindow(2, "logs", listOf(Pane(0, "logs", "tail", listOf("$ tail -f logs/app.log")))),
                TmuxWindow(3, "agents", agentPanes, cols = 161, rows = 56),
            ),
            ports = listOf(3013),
        ),
        Session(
            "api", "devbox", SessionState.Working, "지금",
            listOf(TmuxWindow(1, "test", listOf(Pane(0, "test", "pytest", listOf("$ pytest -q", "........ 42 passed"))))),
        ),
        Session(
            "base", "Mac mini", SessionState.Idle, "2시간 전",
            listOf(TmuxWindow(1, "zsh", listOf(Pane(0, "zsh", "zsh", listOf("$ "))))),
        ),
        Session(
            "kbolt", "Mac mini", SessionState.Idle, "어제",
            listOf(TmuxWindow(1, "main", listOf(Pane(0, "main", "claude", listOf("● 작업을 마쳤어요"))))),
        ),
    )
}
