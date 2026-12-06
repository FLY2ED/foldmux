package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.Dp
import kotlin.math.roundToInt

/**
 * 키보드가 열려도 터미널 크기는 그대로 둔다. 줄어든 자리만큼 내용을 위로 밀어 보여 준다.
 * tmux 창 크기가 바뀌지 않으니 글자가 다시 맞춰지며 흔들리지 않는다.
 * [cursorBottom]은 키보드가 없을 때 높이(px)를 받아 커서 줄 아래 끝(px)을 준다.
 * 커서가 위쪽에 있으면 그만큼만 밀어 위 내용이 가려지지 않게 하고, 모르면 맨 아래를 맞춘다.
 * [keepAbove]는 커서 아래로 남겨 둘 자리(떠 있는 작성 칸 등).
 */
internal fun Modifier.holdHeightOverIme(keepAbove: Dp, cursorBottom: (Int) -> Float?): Modifier = composed {
    val density = LocalDensity.current
    val ime = WindowInsets.ime
    val tick = LocalLive.current?.tick?.collectAsState()
    // [가로, 키보드가 닫혀 있을 때 높이]. 상태로 두지 않는다(재기만 하면 된다).
    val full = remember { IntArray(2) }
    layout { m, c ->
        if (!c.hasBoundedHeight) {
            val p = m.measure(c)
            return@layout layout(p.width, p.height) { p.place(0, 0) }
        }
        tick?.value // 출력이 와서 커서가 움직이면 다시 민다.
        val open = ime.getBottom(density) > 0
        val h = c.maxHeight
        if (!open || full[0] != c.maxWidth) { full[0] = c.maxWidth; full[1] = h }
        val target = if (open) maxOf(full[1], h) else h
        val p = m.measure(c.copy(minHeight = target, maxHeight = target))
        val hidden = target - h
        val shift = if (hidden <= 0) 0 else {
            val keep = keepAbove.toPx()
            cursorBottom(target)?.let { (it + keep - h).roundToInt().coerceIn(0, hidden) } ?: hidden
        }
        layout(p.width, h) { p.place(0, -shift) }
    }
}
