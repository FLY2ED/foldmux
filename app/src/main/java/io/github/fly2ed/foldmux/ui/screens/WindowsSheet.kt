package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.fly2ed.foldmux.data.Session
import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.data.TmuxWindow
import io.github.fly2ed.foldmux.tmux.LiveSession
import io.github.fly2ed.foldmux.ui.components.ChipButton
import io.github.fly2ed.foldmux.ui.components.FmSheet
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.LiveDot
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.theme.Fm

/**
 * 창 고르기. 창마다 지금 보이는 글자를 작은 카드로 보여 주고, 누르면 그 창으로 간다.
 * 접은 화면은 2열, 펼친 화면은 3열.
 */
@Composable
fun WindowsSheet(
    visible: Boolean,
    session: Session,
    selected: Int,
    onDismiss: () -> Unit,
    onPick: (Int) -> Unit,
    onNew: () -> Unit,
) {
    val c = Fm.colors
    val live = LocalLive.current
    // 안 보는 창은 출력을 받지 않는다. 시트를 열 때 그 창들의 지금 화면을 한 장씩 받아 와 카드에 보여 준다.
    LaunchedEffect(visible, live) { if (visible) live?.refreshHidden() }
    val shot = live?.snapshots?.collectAsState()?.value
    FmSheet(visible, onDismiss, "창") {
        FmText("${session.name} · 창 ${session.windows.size}개", Fm.type.caption, c.muted, Modifier.padding(start = 20.dp, bottom = 10.dp))
        PreviewGrid(session.windows.size) { i, m ->
            val w = session.windows[i]
            val p = w.panes.firstOrNull { it.active } ?: w.panes.firstOrNull()
            val waiting = w.allPanes.any { it.waiting }
            val name = w.name.ifEmpty { "창 ${w.index}" }
            PreviewCard(
                // 받아 온 화면이 도착하면([shot]) 다시 읽는다.
                p?.let { shot.let { _ -> paneLines(it, live) } }.orEmpty(), "${i + 1}",
                if (waiting) "$name · 승인 대기" else "$name · 패인 ${w.allPanes.size}개",
                waiting, i == selected, "$name 창으로", m,
            ) { onPick(i) }
        }
        Row(Modifier.padding(horizontal = 12.dp, vertical = 16.dp)) { ChipButton("새 창", Lucide.Plus, onClick = onNew) }
    }
}

/** 카드 격자. 접은 화면은 2열, 펼친 화면은 3열. 넘치면 위아래로 민다. */
@Composable
fun PreviewGrid(count: Int, card: @Composable (index: Int, modifier: Modifier) -> Unit) {
    BoxWithConstraints(Modifier.fillMaxWidth().heightIn(max = 460.dp).verticalScroll(rememberScrollState()).padding(horizontal = 12.dp)) {
        val cols = if (maxWidth >= 480.dp) 3 else 2
        val gap = 10.dp
        val cardW = (maxWidth - gap * (cols - 1)) / cols
        Column(verticalArrangement = Arrangement.spacedBy(gap)) {
            (0 until count).chunked(cols).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(gap)) {
                    row.forEach { i -> card(i, Modifier.width(cardW).height(cardW * 0.75f)) }
                }
            }
        }
    }
}

/**
 * 패인을 tmux에서 나뉜 모양 그대로 놓는다. 칸 위치·크기는 tmux가 알려 준 글자 칸 비율을 따른다.
 * 자리 정보가 없으면(예시 데이터) 바둑판으로 대신한다.
 */
@Composable
fun LayoutPreview(window: TmuxWindow, card: @Composable (pane: Pane, modifier: Modifier) -> Unit) {
    val panes = window.allPanes
    if (window.cols <= 0 || window.rows <= 0 || panes.any { it.width <= 0 || it.height <= 0 }) {
        PreviewGrid(panes.size) { i, m -> card(panes[i], m) }
        return
    }
    BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 12.dp), contentAlignment = Alignment.TopCenter) {
        // 글자 한 칸은 세로가 가로보다 길다(폭 0.6em, 줄 높이 1.5em 정도).
        val ratio = window.cols * 0.4f / window.rows
        val maxH = 460.dp
        val w = if (maxWidth / ratio > maxH) maxH * ratio else maxWidth
        val h = w / ratio
        val gap = 3.dp
        Box(Modifier.width(w).height(h)) {
            panes.forEach { p ->
                val x = w * (p.left.toFloat() / window.cols)
                val y = h * (p.top.toFloat() / window.rows)
                // tmux는 패인 사이 경계선에 한 칸을 쓴다. 오른쪽·아래 끝 패인은 그 한 칸이 없다.
                val pw = w * ((p.width + if (p.left + p.width < window.cols) 1 else 0).toFloat() / window.cols)
                val ph = h * ((p.height + if (p.top + p.height < window.rows) 1 else 0).toFloat() / window.rows)
                card(p, Modifier.offset(x, y).width(pw - gap).height(ph - gap))
            }
        }
    }
}

/** 지금 보이는 글자를 작게 담은 카드. 왼쪽 위 번호, 왼쪽 아래 이름표. 고른 카드는 강조색 테두리. */
@Composable
fun PreviewCard(
    lines: List<String>,
    number: String,
    label: String,
    waiting: Boolean,
    on: Boolean,
    clickLabel: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    val c = Fm.colors
    val shape = RoundedCornerShape(12.dp)
    BoxWithConstraints(
        modifier.clip(shape).background(c.surface2)
            .then(if (on) Modifier.border(1.5.dp, c.accent, shape) else Modifier)
            .clickable(role = Role.Button, onClickLabel = clickLabel, onClick = onClick),
    ) {
        // 아주 낮은 칸(나뉜 모양 그대로 놓은 작은 패인)은 번호만 남긴다. 이름표가 번호와 겹친다.
        val roomy = maxHeight >= 76.dp
        if (roomy) FmText(
            lines.joinToString("\n"),
            Fm.type.caption.copy(fontFamily = Fm.type.mono.fontFamily, fontSize = 8.sp, lineHeight = 10.sp),
            c.muted, Modifier.padding(start = 8.dp, end = 8.dp, top = 36.dp), maxLines = 10,
        )
        Box(
            Modifier.padding(8.dp).size(26.dp).clip(RoundedCornerShape(8.dp)).background(if (on) c.accent else c.surface3),
            contentAlignment = Alignment.Center,
        ) { FmText(number, Fm.type.label.copy(fontFamily = Fm.type.mono.fontFamily), if (on) c.onAccent else c.text) }
        if (roomy && label.isNotEmpty()) Row(
            Modifier.align(Alignment.BottomStart).padding(8.dp).clip(RoundedCornerShape(7.dp))
                .background(Color.Black.copy(alpha = 0.78f)).padding(horizontal = 8.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (waiting) { LiveDot(c.wait); Spacer(Modifier.width(5.dp)) }
            FmText(label, Fm.type.caption, if (waiting) c.wait else Color.White.copy(alpha = 0.94f), maxLines = 1)
        }
    }
}

/** 패인 화면 중 글자가 있는 마지막 몇 줄. 연결 전이면 예시 줄. */
fun paneLines(p: Pane, live: LiveSession?): List<String> {
    val lp = live?.pane(p.id) ?: return p.lines.filter { it.isNotBlank() }.takeLast(8)
    return synchronized(lp.lock) {
        runCatching {
            val e = lp.emulator
            (0 until e.mRows).map { e.screen.getSelectedText(0, it, e.mColumns - 1, it).trimEnd() }
                .dropLastWhile { it.isBlank() }.takeLast(8).map { it.take(60) }
        }.getOrDefault(emptyList())
    }
}
