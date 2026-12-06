package io.github.fly2ed.foldmux.tmux

/** tmux 창 안 pane 하나의 자리(글자 칸 단위). */
data class PaneRect(val pane: Int, val left: Int, val top: Int, val width: Int, val height: Int)

/** 창 배치 전체. 화면에 그릴 땐 cols×rows를 기준으로 비율을 잡는다. */
data class WindowLayout(val cols: Int, val rows: Int, val panes: List<PaneRect>)

/**
 * tmux 배치 문자열을 푼다. 예: `c522,120x30,0,0{60x30,0,0,0,59x30,61,0[59x15,61,0,1,59x14,61,16,2]}`
 * 맨 앞 4자리 16진수는 검사합이라 건너뛴다. 칸 하나는 `가로x세로,x,y` 다음에
 * pane 번호(`,id`)가 오거나, 좌우 분할 `{...}` / 위아래 분할 `[...]`이 온다.
 * 형식이 틀리면 null(그리던 배치를 그대로 두고 다음 알림을 기다린다).
 */
fun parseLayout(layout: String): WindowLayout? {
    val body = layout.substringAfter(',', "")
    if (body.isEmpty()) return null
    val panes = mutableListOf<PaneRect>()
    var i = 0

    fun number(): Int? {
        val start = i
        while (i < body.length && body[i].isDigit()) i++
        return body.substring(start, i).toIntOrNull()
    }

    fun expect(c: Char): Boolean = (i < body.length && body[i] == c).also { if (it) i++ }

    fun cell(): Pair<Int, Int>? {
        val w = number() ?: return null
        if (!expect('x')) return null
        val h = number() ?: return null
        if (!expect(',')) return null
        val x = number() ?: return null
        if (!expect(',')) return null
        val y = number() ?: return null
        when {
            i < body.length && (body[i] == '{' || body[i] == '[') -> {
                val close = if (body[i] == '{') '}' else ']'
                i++
                while (true) {
                    cell() ?: return null
                    if (expect(',')) continue
                    if (expect(close)) break
                    return null
                }
            }
            expect(',') -> {
                val id = number() ?: return null
                panes += PaneRect(id, x, y, w, h)
            }
            else -> return null
        }
        return w to h
    }

    val (cols, rows) = cell() ?: return null
    if (i != body.length) return null
    return WindowLayout(cols, rows, panes)
}
