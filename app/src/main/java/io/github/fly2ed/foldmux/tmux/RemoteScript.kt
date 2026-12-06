package io.github.fly2ed.foldmux.tmux

/**
 * 서버에서 실행할 명령줄을 만든다.
 *
 * 로그인 셸(bash·zsh·fish 무엇이든)이 인자를 해석하지 않게, 실제 일은 `/bin/sh -c '<스크립트>'`가 하고
 * 인자는 바이트마다 `\0NNN` 8진수로 바꿔 넘긴 뒤 스크립트 안에서 `printf %b`로 되돌린다.
 * 그래서 세션 이름에 따옴표·공백·한글이 있어도 그대로 간다.
 * 스크립트에는 작은따옴표와 역슬래시 두 개(`\\`)를 쓰지 않는다(fish 작은따옴표 규칙 때문).
 *
 * SSH 비대화형 접속은 PATH가 짧아서 tmux를 못 찾는 일이 많다(Homebrew, ~/.local/bin 등).
 * 흔히 설치되는 곳을 PATH 뒤에 덧붙이고 `command -v`로 찾는다. 없으면 127로 끝난다.
 */
object RemoteScript {
    const val NOT_FOUND = 127

    private val fallbackDirs = listOf(
        "\$HOME/.local/bin", "\$HOME/.local/share/mise/shims", "\$HOME/bin",
        "/opt/homebrew/bin", "/usr/local/bin", "/home/linuxbrew/.linuxbrew/bin",
        "\$HOME/.nix-profile/bin", "/nix/var/nix/profiles/default/bin", "/run/current-system/sw/bin",
        "\$HOME/.guix-profile/bin", "/snap/bin", "/usr/bin", "/bin", "/usr/sbin", "/sbin",
    )

    /** 8진수 인자를 원래대로 되돌린다. 끝나면 "$@"가 원래 인자. */
    private val decode = """
        n=${'$'}#
        while [ "${'$'}n" -gt 0 ]; do a=${'$'}(printf %b "${'$'}1"); shift; set -- "${'$'}@" "${'$'}a"; n=${'$'}((n-1)); done
    """.trimIndent()

    /** tmux 위치를 찾는 앞부분. 끝나면 "$@"는 되돌린 인자(프로그램 이름 뺀 나머지), $resolved는 tmux 경로. */
    private val prelude = decode + "\n" + """
        program=${'$'}1; shift
        PATH="${'$'}{PATH:+${'$'}PATH:}${fallbackDirs.joinToString(":")}"; export PATH
        case "${'$'}program" in
          "~/"*) program="${'$'}HOME/${'$'}{program#??}" ;;
        esac
        case "${'$'}program" in
          */*) resolved=${'$'}program ;;
          *) resolved=${'$'}(command -v "${'$'}program" 2>/dev/null) ;;
        esac
        if [ -z "${'$'}resolved" ] || [ ! -x "${'$'}resolved" ]; then echo "foldmux: tmux not found" >&2; exit $NOT_FOUND; fi
    """.trimIndent()

    /** 8진수로 바꾼 인자 하나. 작은따옴표로 감싸도 안에 따옴표가 없으니 안전하다. */
    fun octal(arg: String): String =
        arg.toByteArray(Charsets.UTF_8).joinToString("") { "\\0" + Integer.toOctalString(it.toInt() and 0xff).padStart(3, '0') }

    fun wrap(body: String, tmux: String, args: List<String> = emptyList()): String =
        build(prelude + "\n" + body.trimIndent(), listOf(tmux.ifBlank { "tmux" }) + args)

    /** tmux 없이 셸 일만 할 때(공개키 넣기 등). */
    fun shell(body: String, args: List<String> = emptyList()): String = build(decode + "\n" + body.trimIndent(), args)

    private fun build(script: String, args: List<String>): String {
        require('\'' !in script && "\\\\" !in script)
        return "exec /bin/sh -c '" + script + "' sh " + args.joinToString(" ") { "'" + octal(it) + "'" }
    }

    /** 공개키를 authorized_keys에 넣는다. 이미 있으면 그대로 둔다. */
    fun installKey(publicKey: String): String = shell(
        """
        umask 077
        mkdir -p "${'$'}HOME/.ssh" && touch "${'$'}HOME/.ssh/authorized_keys" || exit 1
        grep -qxF "${'$'}1" "${'$'}HOME/.ssh/authorized_keys" || printf "%s\n" "${'$'}1" >> "${'$'}HOME/.ssh/authorized_keys"
        """,
        listOf(publicKey.trim()),
    )

    /** 앱이 꺼진 기록을 서버의 ~/.cache/foldmux/crash.log 뒤에 덧붙인다. */
    fun appendCrash(log: String): String = shell(
        """
        mkdir -p "${'$'}HOME/.cache/foldmux" || exit 1
        printf "%s\n" "${'$'}1" >> "${'$'}HOME/.cache/foldmux/crash.log"
        """,
        listOf(log),
    )

    /**
     * 연결이 갑자기 끊기면(앱이 꺼짐, 망 끊김) 서버에 control mode tmux가 부모 없이 남을 때가 있다.
     * 이런 클라이언트도 창 크기 계산에 끼어들어 창이 엉뚱한 크기로 묶인다. 붙기 전에 부모가 사라진
     * control mode 클라이언트만 떼어 낸다(다른 기기의 살아 있는 연결은 부모 sshd가 있으니 건드리지 않는다).
     * 이런 클라이언트는 보낼 길이 막혀 detach만으로는 빠지지 않아서 프로세스도 끝낸다.
     */
    private val dropOrphans = """
        "${'$'}resolved" -u list-clients -F "#{client_control_mode} #{client_pid} #{client_name}" 2>/dev/null | while read -r m p n; do
          [ "${'$'}m" = 1 ] || continue
          pp=${'$'}(ps -o ppid= -p "${'$'}p" 2>/dev/null | tr -d " ")
          [ -n "${'$'}pp" ] || continue
          if [ "${'$'}pp" = 1 ] || [ "${'$'}(ps -o comm= -p "${'$'}pp" 2>/dev/null)" = systemd ]; then "${'$'}resolved" -u detach-client -t "${'$'}n" >/dev/null 2>&1; kill "${'$'}p" 2>/dev/null; fi
        done
    """.trimIndent()

    /**
     * control mode로 세션에 붙는다. 세션이 없으면 만든다(`new-session -A`).
     * 인자: 세션 이름, 가로, 세로, 시작 폴더(빈 값이면 홈).
     * @param create false면 다시 붙을 때. 그 사이 세션이 끝났으면 새로 만들지 않고 끝난다.
     */
    fun attach(tmux: String, session: String, cols: Int, rows: Int, dir: String = "", create: Boolean = true): String = wrap(
        dropOrphans + "\n" + if (create) """
        TERM=xterm-256color; export TERM
        if [ -n "${'$'}4" ]; then cd "${'$'}4" 2>/dev/null; fi
        exec "${'$'}resolved" -u -C new-session -A -s "${'$'}1" -x "${'$'}2" -y "${'$'}3"
        """ else """
        TERM=xterm-256color; export TERM
        exec "${'$'}resolved" -u -C attach-session -t "=${'$'}1"
        """,
        tmux, listOf(session, cols.toString(), rows.toString(), dir),
    )

    /** tmux 명령 하나를 그대로 실행한다. 예: run(tmux, "kill-session", "-t", "=dev"). */
    fun run(tmux: String, vararg args: String): String = wrap("""exec "${'$'}resolved" -u "${'$'}@"""", tmux, args.toList())

    /** 세션을 붙지 않고 만든다. 인자: 이름, 시작 폴더. */
    fun newSession(tmux: String, session: String, dir: String): String = wrap(
        """
        if [ -n "${'$'}2" ]; then case "${'$'}2" in "~/"*) d="${'$'}HOME/${'$'}{2#??}" ;; "~") d=${'$'}HOME ;; *) d=${'$'}2 ;; esac; else d=${'$'}HOME; fi
        exec "${'$'}resolved" -u new-session -d -s "${'$'}1" -c "${'$'}d"
        """,
        tmux, listOf(session, dir),
    )

    const val SEP = "\u001f"

    /**
     * 홈·서버 화면용 한 번에 훑기. 줄마다 맨 앞 글자로 종류를 나눈다.
     * `V` 버전, `T` 서버 시각(초), `S` 세션, `W` 창, `P` pane, `C <pane>` 다음 줄부터 그 pane 화면 끝부분.
     * 서버가 안 떠 있으면(세션 0개) V·T만 나오고 0으로 끝난다.
     */
    fun overview(tmux: String, previewLines: Int = 30): String {
        val s = SEP
        return wrap(
            """
            printf "V$s%s\n" "${'$'}("${'$'}resolved" -V 2>/dev/null)"
            printf "T$s%s\n" "${'$'}(date +%s)"
            "${'$'}resolved" -u list-sessions -F "S$s#{session_name}$s#{session_activity}$s#{session_attached}$s#{session_created}" 2>/dev/null || exit 0
            "${'$'}resolved" -u list-windows -a -F "W$s#{session_name}$s#{window_id}$s#{window_index}$s#{window_active}$s#{window_width}$s#{window_height}$s#{window_layout}$s#{window_name}"
            "${'$'}resolved" -u list-panes -a -F "P$s#{session_name}$s#{window_id}$s#{pane_id}$s#{pane_index}$s#{pane_active}$s#{pane_current_command}$s#{pane_current_path}"
            for p in ${'$'}("${'$'}resolved" -u list-panes -a -F "#{pane_id}"); do
              printf "C$s%s\n" "${'$'}p"
              "${'$'}resolved" -u capture-pane -p -J -t "${'$'}p" -S -$previewLines 2>/dev/null
            done
            """,
            tmux,
        )
    }
}
