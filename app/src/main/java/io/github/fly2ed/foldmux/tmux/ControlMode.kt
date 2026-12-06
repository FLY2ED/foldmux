package io.github.fly2ed.foldmux.tmux

/**
 * tmux control mode(`tmux -C`)에서 오는 한 가지 일.
 * id는 tmux가 붙이는 번호에서 기호를 뗀 값이다: 세션 `$3` → 3, 창 `@5` → 5, pane `%7` → 7.
 */
sealed interface ControlEvent {
    /** pane에 찍힐 바이트. 8진수 이스케이프를 푼 원래 바이트라 UTF-8 한글도 그대로다. */
    class Output(val pane: Int, val data: ByteArray) : ControlEvent {
        override fun toString() = "Output(%$pane, ${data.size}B)"
    }
    data class LayoutChange(val window: Int, val layout: String, val visibleLayout: String, val flags: String) : ControlEvent {
        val zoomed get() = 'Z' in flags
        val active get() = '*' in flags
    }
    data class WindowAdd(val window: Int) : ControlEvent
    data class WindowClose(val window: Int) : ControlEvent
    data class WindowRenamed(val window: Int, val name: String) : ControlEvent
    data class UnlinkedWindowAdd(val window: Int) : ControlEvent
    data class UnlinkedWindowClose(val window: Int) : ControlEvent
    data class UnlinkedWindowRenamed(val window: Int, val name: String) : ControlEvent
    data class SessionChanged(val session: Int, val name: String) : ControlEvent
    data class SessionRenamed(val session: Int, val name: String) : ControlEvent
    data class SessionWindowChanged(val session: Int, val window: Int) : ControlEvent
    data class WindowPaneChanged(val window: Int, val pane: Int) : ControlEvent
    data class PaneModeChanged(val pane: Int) : ControlEvent
    data class Pause(val pane: Int) : ControlEvent
    data class Continue(val pane: Int) : ControlEvent
    data object SessionsChanged : ControlEvent
    data object ClientDetached : ControlEvent
    data class Exit(val reason: String?) : ControlEvent

    /**
     * 보낸 명령 하나의 답. `%begin`과 `%end`/`%error` 사이 줄들. number는 tmux가 매기는 명령 번호.
     * fromClient가 false면 붙자마자 tmux가 스스로 보내는 첫 답이라 우리가 보낸 명령과 짝짓지 않는다.
     */
    data class Reply(val number: Long, val lines: List<String>, val error: Boolean, val fromClient: Boolean = true) : ControlEvent

    /** 모르는 알림. 새 tmux가 알림을 늘려도 끊기지 않게 버리지 않고 넘긴다. */
    data class Unknown(val line: String) : ControlEvent
}

/**
 * control mode 출력을 한 줄씩 받아 [ControlEvent]로 바꾼다.
 * 줄은 바이트 그대로 받는다. `%output` 안의 UTF-8이 문자열로 바뀌다 깨지지 않게 하려고.
 * `%begin`~`%end` 사이에서는 알림이 끼어들지 않으므로(tmux 규칙) 그 사이 줄은 모두 답으로 모은다.
 */
class ControlParser {
    private var replyNumber: Long? = null
    private var replyFlags = 0
    private val replyLines = mutableListOf<String>()

    fun feed(line: ByteArray): ControlEvent? {
        val open = replyNumber
        if (open != null) {
            if (startsWith(line, "%end ") || startsWith(line, "%error ")) {
                val parts = text(line).split(' ')
                if (parts.getOrNull(2)?.toLongOrNull() == open) {
                    val reply = ControlEvent.Reply(open, replyLines.toList(), parts[0] == "%error", replyFlags and 1 == 1)
                    replyNumber = null
                    replyLines.clear()
                    return reply
                }
            }
            replyLines += text(line)
            return null
        }
        if (startsWith(line, "%output ")) return output(line, "%output %".length, extended = false)
        if (startsWith(line, "%extended-output ")) return output(line, "%extended-output %".length, extended = true)
        val s = text(line)
        val words = s.split(' ')
        return when (words[0]) {
            "%begin" -> {
                replyNumber = words.getOrNull(2)?.toLongOrNull() ?: -1
                replyFlags = words.getOrNull(3)?.toIntOrNull() ?: 1
                null
            }
            "%layout-change" -> ControlEvent.LayoutChange(id(words, 1), words.getOrElse(2) { "" }, words.getOrElse(3) { "" }, words.getOrElse(4) { "" })
            "%window-add" -> ControlEvent.WindowAdd(id(words, 1))
            "%window-close" -> ControlEvent.WindowClose(id(words, 1))
            "%window-renamed" -> ControlEvent.WindowRenamed(id(words, 1), rest(s, 2))
            "%unlinked-window-add" -> ControlEvent.UnlinkedWindowAdd(id(words, 1))
            "%unlinked-window-close" -> ControlEvent.UnlinkedWindowClose(id(words, 1))
            "%unlinked-window-renamed" -> ControlEvent.UnlinkedWindowRenamed(id(words, 1), rest(s, 2))
            "%session-changed" -> ControlEvent.SessionChanged(id(words, 1), rest(s, 2))
            "%session-renamed" -> ControlEvent.SessionRenamed(id(words, 1), rest(s, 2))
            "%session-window-changed" -> ControlEvent.SessionWindowChanged(id(words, 1), id(words, 2))
            "%window-pane-changed" -> ControlEvent.WindowPaneChanged(id(words, 1), id(words, 2))
            "%pane-mode-changed" -> ControlEvent.PaneModeChanged(id(words, 1))
            "%pause" -> ControlEvent.Pause(id(words, 1))
            "%continue" -> ControlEvent.Continue(id(words, 1))
            "%sessions-changed" -> ControlEvent.SessionsChanged
            "%client-detached" -> ControlEvent.ClientDetached
            "%exit" -> ControlEvent.Exit(rest(s, 1).ifEmpty { null })
            else -> ControlEvent.Unknown(s)
        }
    }

    /**
     * `%output %<id> <data>` 또는 `%extended-output %<id> <밀린 ms> ... : <data>`.
     * 뒤의 꼴은 `pause-after`를 켠 클라이언트에 온다. " : " 앞에는 나중에 값이 더 붙을 수 있어 건너뛴다.
     */
    private fun output(line: ByteArray, from: Int, extended: Boolean): ControlEvent {
        var i = from
        var pane = 0
        while (i < line.size && line[i] in '0'.code.toByte()..'9'.code.toByte()) {
            pane = pane * 10 + (line[i] - '0'.code.toByte()); i++
        }
        if (!extended) return ControlEvent.Output(pane, unescape(line, i + 1))
        val space = ' '.code.toByte()
        val colon = ':'.code.toByte()
        while (i + 2 < line.size && !(line[i] == space && line[i + 1] == colon && line[i + 2] == space)) i++
        return ControlEvent.Output(pane, unescape(line, minOf(i + 3, line.size)))
    }

    companion object {
        /** tmux는 0x20 미만 바이트와 역슬래시를 `\ooo` 8진수로 보낸다. 그 밖의 바이트(UTF-8 포함)는 그대로. */
        fun unescape(line: ByteArray, from: Int = 0): ByteArray {
            val out = java.io.ByteArrayOutputStream(maxOf(0, line.size - from))
            var i = from
            while (i < line.size) {
                val b = line[i]
                if (b == '\\'.code.toByte() && isOctal(line, i + 1)) {
                    out.write(((line[i + 1] - 48) shl 6) or ((line[i + 2] - 48) shl 3) or (line[i + 3] - 48))
                    i += 4
                } else {
                    out.write(b.toInt()); i++
                }
            }
            return out.toByteArray()
        }

        private fun isOctal(b: ByteArray, at: Int): Boolean =
            at + 2 < b.size && (0..2).all { b[at + it] in '0'.code.toByte()..'7'.code.toByte() }

        private fun startsWith(line: ByteArray, prefix: String): Boolean =
            line.size >= prefix.length && prefix.indices.all { line[it] == prefix[it].code.toByte() }

        private fun text(line: ByteArray) = String(line, Charsets.UTF_8)

        /** "$3", "@5", "%7" → 3, 5, 7. 없으면 -1. */
        private fun id(words: List<String>, at: Int): Int = words.getOrNull(at)?.drop(1)?.toIntOrNull() ?: -1

        /** at번째 단어부터 끝까지(이름에 띄어쓰기가 있어도 그대로). */
        private fun rest(s: String, at: Int): String {
            var i = 0
            repeat(at) { i = s.indexOf(' ', i).let { if (it < 0) return "" else it + 1 } }
            return s.substring(i)
        }
    }
}

/** 명령 인자를 tmux 명령줄에 안전하게 넣는다. 작은따옴표로 감싸고 안의 작은따옴표는 끊어서 이스케이프. */
fun tmuxQuote(arg: String): String =
    if (arg.isNotEmpty() && arg.all { it.isLetterOrDigit() || it in "-_./:@%#" }) arg
    else "'" + arg.replace("'", "'\\''") + "'"
