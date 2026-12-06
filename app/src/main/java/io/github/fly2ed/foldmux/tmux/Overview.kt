package io.github.fly2ed.foldmux.tmux

import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.data.Session
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.data.TmuxWindow

/** 서버 한 대를 훑은 결과. version이 null이면 tmux 버전을 못 읽은 것. */
data class Overview(val version: String?, val serverTime: Long, val sessions: List<Session>)

/**
 * [RemoteScript.overview] 출력을 화면 모델로 바꾼다.
 * 세션 상태는 이렇게 짐작한다.
 * - 승인 대기: pane 마지막 줄들에 "진행할까요" 류의 질문이 보임(코딩 에이전트 CLI 등)
 * - 작업 중: 마지막 활동이 [workingWindowSec]초 안
 * - 그 밖: 쉬는 중. 마지막 활동을 "3분 전"처럼 보여 준다.
 */
fun parseOverview(text: String, server: String, workingWindowSec: Long = 20): Overview {
    val sep = RemoteScript.SEP
    var version: String? = null
    var now = 0L
    data class S(val name: String, val activity: Long)
    data class W(val session: String, val id: Int, val index: Int, val active: Boolean, val cols: Int, val rows: Int, val layout: String, val name: String)
    data class P(val session: String, val window: Int, val id: Int, val index: Int, val active: Boolean, val command: String, val path: String)
    val sessions = mutableListOf<S>()
    val windows = mutableListOf<W>()
    val panes = mutableListOf<P>()
    val captures = mutableMapOf<Int, MutableList<String>>()
    var capturing: MutableList<String>? = null

    for (line in text.split('\n')) {
        val l = line.removeSuffix("\r")
        val f = l.split(sep)
        if (f.size >= 2 && f[0].length == 1) {
            when (f[0]) {
                "V" -> { version = f[1].removePrefix("tmux ").trim().ifEmpty { null }; continue }
                "T" -> { now = f[1].trim().toLongOrNull() ?: 0; continue }
                "S" -> if (f.size >= 3) { sessions += S(f[1], f[2].toLongOrNull() ?: 0); continue }
                "W" -> if (f.size >= 9) {
                    windows += W(f[1], f[2].drop(1).toIntOrNull() ?: -1, f[3].toIntOrNull() ?: 0, f[4] == "1", f[5].toIntOrNull() ?: 0, f[6].toIntOrNull() ?: 0, f[7], f.drop(8).joinToString(sep))
                    continue
                }
                "P" -> if (f.size >= 8) {
                    panes += P(f[1], f[2].drop(1).toIntOrNull() ?: -1, f[3].drop(1).toIntOrNull() ?: -1, f[4].toIntOrNull() ?: 0, f[5] == "1", f[6], f.drop(7).joinToString(sep))
                    continue
                }
                "C" -> { val id = f[1].trim().drop(1).toIntOrNull() ?: -1; capturing = mutableListOf<String>().also { captures[id] = it }; continue }
            }
        }
        capturing?.add(l)
    }

    val result = sessions.map { s ->
        var waiting = false
        val ports = sortedSetOf<Int>()
        val wins = windows.filter { it.session == s.name }.sortedBy { it.index }.map { w ->
            val rects = parseLayout(w.layout)?.panes.orEmpty().associateBy { it.pane }
            val ps = panes.filter { it.session == s.name && it.window == w.id }.sortedBy { it.index }.mapIndexed { i, p ->
                val lines = captures[p.id].orEmpty().dropLastWhile { it.isBlank() }
                val wait = isWaiting(lines)
                if (wait) waiting = true
                lines.forEach { ports += findPorts(it) }
                val r = rects[p.id]
                Pane(
                    index = i,
                    title = p.path.substringAfterLast('/').ifEmpty { p.path },
                    program = p.command,
                    lines = lines,
                    waiting = wait,
                    left = r?.left ?: 0, top = r?.top ?: 0, width = r?.width ?: 0, height = r?.height ?: 0,
                    id = p.id,
                )
            }
            TmuxWindow(w.index, w.name, ps, w.cols, w.rows, id = w.id, active = w.active)
        }
        val idle = (now - s.activity).coerceAtLeast(0)
        Session(
            name = s.name,
            server = server,
            state = when {
                waiting -> SessionState.WaitingApproval
                now > 0 && idle <= workingWindowSec -> SessionState.Working
                else -> SessionState.Idle
            },
            lastSeen = if (now > 0) ago(idle) else "",
            windows = wins,
            ports = ports.toList(),
            activity = s.activity,
        )
    }
    return Overview(version, now, result)
}

private val waitingPatterns = listOf(
    Regex("""Do you want to (proceed|make this edit|create|run)""", RegexOption.IGNORE_CASE),
    Regex("""^\s*[❯>]\s*1\.\s*Yes""", RegexOption.IGNORE_CASE),
    Regex("""Allow (once|always)|Approve\?|\(y/n\)|\[y/N]|\[Y/n]""", RegexOption.IGNORE_CASE),
    Regex("""승인|허용할까요|진행할까요"""),
)

/** 화면 마지막 몇 줄에 승인을 묻는 글이 있는지. 오래전 기록에 남은 질문은 보지 않게 끝 12줄만 본다. */
fun isWaiting(lines: List<String>): Boolean =
    lines.takeLast(12).any { l -> waitingPatterns.any { it.containsMatchIn(l) } }

private val portPattern = Regex("""(?:localhost|127\.0\.0\.1|0\.0\.0\.0|\[::1?])\s*:\s*(\d{2,5})\b""")

/** 화면 글에서 띄워 둔 개발 서버 주소의 포트를 찾는다. */
fun findPorts(line: String): List<Int> =
    portPattern.findAll(line).mapNotNull { it.groupValues[1].toIntOrNull()?.takeIf { p -> p in 80..65535 } }.toList()

fun ago(sec: Long): String = when {
    sec < 60 -> "방금"
    sec < 3600 -> "${sec / 60}분 전"
    sec < 86400 -> "${sec / 3600}시간 전"
    else -> "${sec / 86400}일 전"
}
