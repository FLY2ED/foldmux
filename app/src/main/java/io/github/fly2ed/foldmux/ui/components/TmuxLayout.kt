package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import io.github.fly2ed.foldmux.data.Pane
import kotlin.math.roundToInt

/** 창 안에서 pane이 차지하는 비율(0~1). */
data class PaneFrac(val x0: Float, val y0: Float, val x1: Float, val y1: Float)

/**
 * tmux 글자 칸 위치를 비율로 바꾼다. pane 오른쪽·아래의 경계선 한 칸은 그 pane이 가져가고,
 * 실제 화면에서는 얇은 틈으로만 남긴다.
 */
fun paneFraction(p: Pane, cols: Int, rows: Int): PaneFrac {
    if (cols <= 0 || rows <= 0 || p.width <= 0 || p.height <= 0) return PaneFrac(0f, 0f, 1f, 1f)
    val right = minOf(cols, p.left + p.width + 1)
    val bottom = minOf(rows, p.top + p.height + 1)
    return PaneFrac(p.left / cols.toFloat(), p.top / rows.toFloat(), right / cols.toFloat(), bottom / rows.toFloat())
}

/**
 * tmux가 나눈 모양 그대로 pane을 놓는다. 사이 틈은 gap만큼.
 * [cell]을 주면 비율 대신 글자 칸 단위로 정확히 놓는다. pane 머리(제목 줄)는 글자 한 줄 높이로 보고,
 * 맨 위 pane은 창 위에 한 줄 더, 아래 pane은 tmux 경계선 줄 자리에 머리를 둔다.
 * 그래서 어느 pane이든 터미널 칸 수만큼의 자리를 딱 받는다(오른쪽·아래 끝 pane은 남는 자리까지).
 */
@Composable
fun TmuxLayout(
    panes: List<Pane>,
    cols: Int,
    rows: Int,
    gap: Dp,
    modifier: Modifier = Modifier,
    cell: CellSize? = null,
    headers: Boolean = true,
    content: @Composable (Pane) -> Unit,
) {
    Layout(content = { panes.forEach { content(it) } }, modifier = modifier) { measurables, constraints ->
        val w = constraints.maxWidth
        val h = constraints.maxHeight
        val g = gap.roundToPx().coerceAtLeast(1)
        val rects = panes.map { p ->
            if (cell != null) {
                val x0 = (p.left * cell.width).roundToInt()
                val y0 = (p.top * cell.height).roundToInt()
                val x1 = if (p.left + p.width >= cols) w else ((p.left + p.width + 1) * cell.width).roundToInt() - g
                // 머리가 없으면 tmux 경계선 줄까지 덮고 틈만 남긴다.
                val y1 = if (p.top + p.height >= rows) h else ((p.top + p.height + 1) * cell.height).roundToInt() - if (headers) 0 else g
                return@map intArrayOf(x0, y0, (x1 - x0).coerceAtLeast(0), (y1 - y0).coerceAtLeast(0))
            }
            val f = paneFraction(p, cols, rows)
            val x0 = (f.x0 * w).roundToInt()
            val y0 = (f.y0 * h).roundToInt()
            val x1 = (f.x1 * w).roundToInt() - if (f.x1 < 1f) g else 0
            val y1 = (f.y1 * h).roundToInt() - if (f.y1 < 1f) g else 0
            intArrayOf(x0, y0, (x1 - x0).coerceAtLeast(0), (y1 - y0).coerceAtLeast(0))
        }
        val placeables = measurables.mapIndexed { i, m -> m.measure(Constraints.fixed(rects[i][2], rects[i][3])) }
        layout(w, h) { placeables.forEachIndexed { i, pl -> pl.place(rects[i][0], rects[i][1]) } }
    }
}

/**
 * 경계를 끌어 옮길 수 있는 칸 수 범위(음수는 줄이기). [p]와 경계 건너편에 맞닿은 pane이
 * 모두 [minCells] 아래로 줄지 않게 막는다. 이미 그보다 작은 pane은 더 줄이지만 않는다.
 */
fun dividerRange(p: Pane, panes: List<Pane>, sideBySide: Boolean, minCells: Int): IntRange {
    val size = if (sideBySide) p.width else p.height
    val lo = minOf(0, minCells - size)
    val edge = (if (sideBySide) p.left + p.width else p.top + p.height) + 1
    val room = panes.filter { n ->
        if (sideBySide) n.left == edge && n.top <= p.top + p.height && n.top + n.height >= p.top
        else n.top == edge && n.left <= p.left + p.width && n.left + n.width >= p.left
    }.minOfOrNull { n -> (if (sideBySide) n.width else n.height) - minCells } ?: 0
    return lo..maxOf(0, room)
}

/** 끌어서 줄일 수 있는 pane 최소 크기. 손가락으로 고를 수 있을 만큼은 남긴다. */
private val MinPaneWidth = 72.dp
private val MinPaneHeight = 56.dp
private const val MinPaneCols = 6
private const val MinPaneRows = 3

/** 골라 보기 배치의 가상 칸 수. */
const val PickedGrid = 100

/**
 * 폰에서만 쓰는 배치. 고른 순서대로 1개는 전체, 2~3개는 왼쪽부터 나란히, 4개는 2×2로 놓는다.
 * tmux 쪽 배치는 건드리지 않고, 돌려준 pane은 [PickedGrid]×[PickedGrid] 칸 기준이다.
 */
fun pickedLayout(panes: List<Pane>, picks: List<Int>): List<Pane> {
    val chosen = picks.distinct().mapNotNull { i -> panes.firstOrNull { it.index == i } }.take(4)
    val n = chosen.size
    if (n == 0) return panes
    val g = PickedGrid
    return chosen.mapIndexed { i, p ->
        if (n == 4) {
            val half = g / 2
            p.copy(left = (i % 2) * half, top = (i / 2) * half, width = half - 1, height = half - 1)
        } else {
            val l = i * g / n
            val r = (i + 1) * g / n
            p.copy(left = l, top = 0, width = r - l - 1, height = g - 1)
        }
    }
}

/** 골라 보기에서 i번째로 고른 pane이 놓이는 자리 이름. */
fun pickedPlace(i: Int, n: Int): String = when (n) {
    1 -> "전체"
    2 -> listOf("왼쪽", "오른쪽")[i]
    3 -> listOf("왼쪽", "가운데", "오른쪽")[i]
    else -> listOf("왼쪽 위", "오른쪽 위", "왼쪽 아래", "오른쪽 아래").getOrElse(i) { "" }
}

/**
 * pane 사이 경계를 끌어 크기를 바꾸는 손잡이. [TmuxLayout]과 같은 자리에 겹쳐 둔다.
 * 끄는 동안은 선만 따라 움직이고, 손을 떼면 움직인 만큼을 글자 칸 수로 바꿔 [onResize]로 알린다
 * (sideBySide가 true면 새 가로 칸 수, false면 새 세로 줄 수).
 */
@Composable
fun PaneDividers(
    panes: List<Pane>,
    cols: Int,
    rows: Int,
    color: Color,
    cell: CellSize? = null,
    headers: Boolean = true,
    onResize: (pane: Pane, sideBySide: Boolean, size: Int) -> Unit,
) {
    if (panes.size < 2 || cols <= 0 || rows <= 0) return
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        // [TmuxLayout]과 같은 자로 잰다. 칸 단위 배치면 아래 경계는 다음 pane 머리 줄 가운데에 둔다.
        val cw = cell?.width ?: (w / cols)
        val ch = cell?.height ?: (h / rows)
        val headerRow = if (cell != null && headers) 1f else 0f
        val density = LocalDensity.current
        val touch = with(density) { 20.dp.toPx() }
        val minCols = maxOf(MinPaneCols, kotlin.math.ceil(with(density) { MinPaneWidth.toPx() } / cw).toInt())
        val minRows = maxOf(MinPaneRows, kotlin.math.ceil(with(density) { MinPaneHeight.toPx() } / ch).toInt())
        for (p in panes) {
            if (p.left + p.width < cols) key(p.id, true) {
                val x = (p.left + p.width + 0.5f) * cw
                DividerHandle(
                    x - touch / 2, p.top * ch, touch, (p.height + headerRow) * ch,
                    sideBySide = true, cell = cw, color = color, range = dividerRange(p, panes, true, minCols),
                ) { cells -> onResize(p, true, (p.width + cells).coerceAtLeast(2)) }
            }
            if (p.top + p.height < rows) key(p.id, false) {
                val y = (p.top + p.height + 0.5f + headerRow) * ch
                DividerHandle(
                    p.left * cw, y - touch / 2, p.width * cw, touch,
                    sideBySide = false, cell = ch, color = color, range = dividerRange(p, panes, false, minRows),
                ) { cells -> onResize(p, false, (p.height + cells).coerceAtLeast(2)) }
            }
        }
    }
}

@Composable
private fun DividerHandle(
    x: Float, y: Float, width: Float, height: Float,
    sideBySide: Boolean, cell: Float, color: Color, range: IntRange,
    onDone: (cells: Int) -> Unit,
) {
    var delta by remember { mutableFloatStateOf(0f) }
    var dragging by remember { mutableStateOf(false) }
    val done by rememberUpdatedState(onDone)
    val limit by rememberUpdatedState(range)
    val d = LocalDensity.current
    Box(
        Modifier
            .offset { IntOffset(x.roundToInt(), y.roundToInt()) }
            .size(with(d) { width.toDp() }, with(d) { height.toDp() })
            .graphicsLayer { if (sideBySide) translationX = delta else translationY = delta }
            .pointerInput(sideBySide, cell) {
                val end = {
                    val cells = (delta / cell).roundToInt().coerceIn(limit.first, limit.last)
                    dragging = false
                    delta = 0f
                    if (cells != 0) done(cells)
                }
                if (sideBySide) detectHorizontalDragGestures(
                    onDragStart = { dragging = true }, onDragEnd = end, onDragCancel = { dragging = false; delta = 0f },
                ) { _, dx -> delta = (delta + dx).coerceIn(limit.first * cell, limit.last * cell) }
                else detectVerticalDragGestures(
                    onDragStart = { dragging = true }, onDragEnd = end, onDragCancel = { dragging = false; delta = 0f },
                ) { _, dy -> delta = (delta + dy).coerceIn(limit.first * cell, limit.last * cell) }
            }
            .semantics { contentDescription = if (sideBySide) "pane 너비 조절" else "pane 높이 조절" },
        contentAlignment = Alignment.Center,
    ) {
        // 평소에는 작은 손잡이만, 끄는 동안에는 경계 전체에 선을 그린다.
        Box(
            when {
                dragging && sideBySide -> Modifier.fillMaxHeight().width(2.dp)
                dragging -> Modifier.fillMaxWidth().height(2.dp)
                sideBySide -> Modifier.size(4.dp, 32.dp)
                else -> Modifier.size(32.dp, 4.dp)
            }
                .clip(RoundedCornerShape(2.dp))
                .background(color.copy(alpha = if (dragging) 0.9f else 0.35f)),
        )
    }
}
