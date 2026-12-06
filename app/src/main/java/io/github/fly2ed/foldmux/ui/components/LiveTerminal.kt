package io.github.fly2ed.foldmux.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.AnimationState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateDecay
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.rememberSplineBasedDecay
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import io.github.fly2ed.foldmux.tmux.LivePane
import io.github.fly2ed.foldmux.tmux.LiveSession
import io.github.fly2ed.foldmux.ui.theme.Fm
import com.termux.terminal.WcWidth
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlin.math.floor
import kotlin.math.roundToInt

/** 글자 칸 하나의 크기(px). tmux에 알려 줄 화면 칸 수를 셀 때 쓴다. */
data class CellSize(val width: Float, val height: Float)

private object Metrics {
    /** 크기 100으로 한 번 재 두고 비율로 쓴다(렌더러를 크기마다 새로 만드는 일을 줄인다). */
    private var unitCache: CellSize? = null
    val unit: CellSize
        get() = unitCache ?: CellRenderer(100, TerminalFont.typeface).let { r ->
            CellSize(r.fontWidth / 100f, r.fontLineSpacing / 100f).also { unitCache = it }
        }
    private val cache = HashMap<Int, CellRenderer>()
    fun renderer(size: Int): CellRenderer = synchronized(cache) { cache.getOrPut(size) { CellRenderer(size, TerminalFont.typeface) } }

    /** 글꼴이 바뀌면 재 둔 칸 크기를 버린다. */
    fun reset() = synchronized(cache) { cache.clear(); unitCache = null }

    /**
     * 칸 수가 상자 안에 다 들어가는 가장 큰 글자 크기. 칸 높이는 크기마다 반올림돼서 비율로만 셈하면
     * 마지막 줄(상태 줄 등)이 상자 밖으로 밀려 안 보인다. 그래서 실제 렌더러 크기로 확인한다.
     */
    fun fitSize(w: Float, h: Float, cols: Int, rows: Int, maxPx: Float, minPx: Float = 4f): Int = fitSizeRaw(w, h, cols, rows, maxPx)
        .coerceAtLeast(floor(minPx).toInt().coerceIn(4, 200))

    private fun fitSizeRaw(w: Float, h: Float, cols: Int, rows: Int, maxPx: Float): Int {
        fun fits(size: Int) = renderer(size).let { it.fontWidth * cols <= w && it.fontLineSpacing * rows <= h }
        val limit = floor(maxPx).toInt().coerceIn(4, 200)
        var size = floor(minOf(w / (cols * unit.width), h / (rows * unit.height), maxPx)).toInt().coerceIn(4, limit)
        while (size < limit && fits(size + 1)) size++
        while (size > 4 && !fits(size)) size--
        return size
    }
}

internal fun resetMetrics() = Metrics.reset()

/** 사용자가 고른 터미널 글자 크기에서 칸 하나의 크기. */
@Composable
fun rememberCellSize(): CellSize {
    val px = with(LocalDensity.current) { Fm.type.terminal.fontSize.toPx() }
    return remember(px) {
        val size = px.roundToInt().coerceAtLeast(4)
        val r = Metrics.renderer(size)
        CellSize(r.fontWidth, r.fontLineSpacing.toFloat())
    }
}

/** 칸 수가 상자에 다 들어가는 가장 큰 글자 크기(px)와 그때 칸 하나의 크기. 여러 pane을 같은 크기로 그릴 때 쓴다. */
fun fitFont(w: Float, h: Float, cols: Int, rows: Int, maxPx: Float, minPx: Float = 4f): Pair<Int, CellSize> {
    val size = Metrics.fitSize(w, h, cols.coerceAtLeast(1), rows.coerceAtLeast(1), maxPx, minPx)
    val r = Metrics.renderer(size)
    return size to CellSize(r.fontWidth, r.fontLineSpacing.toFloat())
}

/** 상자 크기와 칸 크기로 tmux에 알려 줄 칸 수. */
fun gridFor(widthPx: Float, heightPx: Float, cell: CellSize): Pair<Int, Int> =
    floor(widthPx / cell.width).toInt().coerceAtLeast(10) to floor(heightPx / cell.height).toInt().coerceAtLeast(4)

internal val urlRegex = Regex("""(https?://|localhost:|127\.0\.0\.1:)[^\s'"<>()\[\]]+""")

/**
 * tmux 창 하나를 실제 에뮬레이터 화면으로 그린다.
 * 창의 칸 수는 tmux가 정하므로, 글자 크기를 상자에 맞게 줄인다(사용자 크기의 1.5배까지만 키운다).
 * [keepReadable]이면 사용자 크기보다 작게 줄이지 않는다. tmux 창이 아직 이 기기 크기로 바뀌지 않아 넓으면
 * 글자를 깨알만 하게 줄이는 대신 왼쪽 위부터 보이고 나머지는 잘린다(remux와 같다). 크기가 맞으면 꽉 찬다.
 * 누른 줄에 주소가 있으면 [onLink], 아니면 자판을 열어 친 글자를 이 pane으로 보낸다(보내기 전에 [keyFilter]를 거친다).
 * 위아래로 끌면 마우스를 켠 프로그램에는 휠을 보내고, 그 밖에는 이 기기에 남은 지나간 내용을 본다(키는 보내지 않는다).
 * 지나간 내용은 손을 떼도 밀던 속도로 조금 더 흐르고, 보는 동안 새 출력이 와도 보던 자리에 머문다.
 * 칸 수가 상자보다 좁으면 가로 가운데에 두고 위에 붙인다. [fontSize]를 주면 그 크기로 왼쪽부터 그린다.
 */
@Composable
fun LiveTerminal(
    live: LiveSession,
    pane: LivePane,
    modifier: Modifier = Modifier,
    onLink: ((String) -> Unit)? = null,
    keyFilter: (String) -> String = { it },
    fontSize: Int? = null,
    keepReadable: Boolean = false,
    onSwipe: ((Int) -> Unit)? = null,
) {
    // 이 pane에 온 출력만 따라 그린다(옆 pane이 바쁘다고 같이 다시 그리지 않는다).
    val tick by pane.tick.collectAsState()
    val filter by rememberUpdatedState(keyFilter)
    val userPx = with(LocalDensity.current) { Fm.type.terminal.fontSize.toPx() }
    var topRow by remember(pane) { mutableIntStateOf(0) }
    var dragAcc by remember(pane) { mutableFloatStateOf(0f) }
    // 길게 눌러 고른 글자 범위(기록 줄 포함 줄 번호, 칸). 앞뒤 순서는 그릴 때 맞춘다.
    var selection by remember(pane) { mutableStateOf<Sel?>(null) }
    val clipboard = LocalClipboardManager.current
    val swipe by rememberUpdatedState(onSwipe)
    val swipeMin = with(LocalDensity.current) { 72.dp.toPx() }
    val scope = rememberCoroutineScope()
    val glide = remember(pane) { Glide() }
    val decay = rememberSplineBasedDecay<Float>()
    val flingMin = with(LocalDensity.current) { 120.dp.toPx() }

    // 지나간 내용을 보는 동안 새 줄이 오면 그만큼 따라 올라가 보던 글이 제자리에 있게 한다. 고른 범위도 같이 옮긴다.
    LaunchedEffect(pane) {
        var seen = pane.scrolled
        pane.tick.collect {
            val now = pane.scrolled
            val shift = (now - seen).toInt()
            seen = now
            if (shift <= 0) return@collect
            if (topRow < 0) {
                val max = synchronized(pane.lock) { pane.emulator.screen.activeTranscriptRows }
                topRow = (topRow - shift).coerceIn(-max, 0)
            }
            selection = selection?.let { it.copy(startRow = it.startRow - shift, endRow = it.endRow - shift) }
        }
    }

    BoxWithConstraints(modifier) {
        val w = constraints.maxWidth.toFloat()
        val h = constraints.maxHeight.toFloat()
        val cols = pane.cols.coerceAtLeast(1)
        val rows = pane.rows.coerceAtLeast(1)
        // 크기를 받으면 옆 pane과 같은 글자 크기로 왼쪽부터 그린다(칸이 pane끼리 줄 맞게).
        val fitted = remember(w, h, cols, rows, userPx) { Metrics.fitSize(w, h, cols, rows, userPx * 1.5f, if (keepReadable) userPx else 4f) }
        val size = fontSize ?: fitted
        val renderer = remember(size) { Metrics.renderer(size) }
        val line = renderer.fontLineSpacing.toFloat()
        val offsetX = if (fontSize != null) 0f else ((w - cols * renderer.fontWidth) / 2f).coerceAtLeast(0f)
        var composing by remember(pane) { mutableStateOf("") }
        // pane이 바뀌어도(새 창·다른 창) 아래 입력 칸 뷰는 그대로 남는다. pane마다 새로 잡으면 null로 비어 자판이 안 뜬다.
        val input = remember { mutableStateOf<TerminalInputView?>(null) }

        // 여러 줄을 한 번에 넣으면(자판의 붙여넣기) 줄마다 실행되지 않게 붙여넣기로 보낸다.
        val typed: (String) -> Unit = { text ->
            if (text.length > 1 && '\r' in text.dropLast(1)) live.paste(pane.id, text) else live.sendKey(pane.id, filter(text))
        }
        // 보이지 않는 입력 칸. 터미널을 누르면 여기에 포커스를 주고 자판을 연다.
        AndroidView(
            factory = { ctx ->
                TerminalInputView(ctx).also { v ->
                    v.onText = { text -> topRow = 0; typed(text) }
                    v.onComposing = { composing = it }
                    input.value = v
                }
            },
            modifier = Modifier.size(1.dp),
            update = { v ->
                v.onText = { text -> topRow = 0; typed(text) }
                v.onComposing = { composing = it }
                input.value = v
            },
        )

        Canvas(
            Modifier
                .fillMaxSize()
                .pointerInput(pane, size, offsetX, cols, rows) {
                    val tracker = VelocityTracker()
                    // 프로그램에 휠을 보낸 끌기는 손을 뗀 뒤 더 흐르지 않는다(프로그램 쪽 스크롤은 우리가 멈출 수 없다).
                    var wheel = false
                    detectVerticalDragGestures(
                        onDragStart = { glide.job?.cancel(); tracker.resetTracking(); wheel = false; dragAcc = 0f },
                        onDragCancel = { dragAcc = 0f },
                        onDragEnd = {
                            dragAcc = 0f
                            val v = tracker.calculateVelocity().y
                            if (!wheel && topRow < 0 && kotlin.math.abs(v) > flingMin) {
                                glide.job = scope.launch {
                                    var last = 0f
                                    var acc = 0f
                                    // 손을 뗀 속도에서 천천히 멈춘다(목록을 넘길 때와 같은 감속).
                                    AnimationState(0f, v).animateDecay(decay) {
                                        acc += value - last
                                        last = value
                                        val steps = (acc / line).toInt()
                                        if (steps != 0) {
                                            acc -= steps * line
                                            val max = synchronized(pane.lock) { pane.emulator.screen.activeTranscriptRows }
                                            val next = (topRow - steps).coerceIn(-max, 0)
                                            if (next == topRow) cancelAnimation() else topRow = next
                                        }
                                    }
                                }
                            }
                        },
                    ) { change, dy ->
                        tracker.addPosition(change.uptimeMillis, change.position)
                        dragAcc += dy
                        val steps = (dragAcc / line).toInt()
                        if (steps != 0) {
                            dragAcc -= steps * line
                            // 아래로 끌면(steps > 0) 위쪽 내용, 곧 지나간 내용을 본다.
                            val col = ((change.position.x - offsetX) / renderer.fontWidth).toInt().coerceIn(0, cols - 1)
                            val row = (change.position.y / line).toInt().coerceIn(0, rows - 1)
                            val sent = topRow == 0 && live.scrollProgram(pane.id, steps > 0, kotlin.math.abs(steps), col, row)
                            if (sent) wheel = true
                            else {
                                val max = synchronized(pane.lock) { pane.emulator.screen.activeTranscriptRows }
                                topRow = (topRow - steps).coerceIn(-max, 0)
                            }
                        }
                    }
                }
                .pointerInput(pane, swipeMin) {
                    // 옆으로 밀면 이전·다음 창.
                    var acc = 0f
                    detectHorizontalDragGestures(
                        onDragStart = { acc = 0f },
                        onDragEnd = { if (kotlin.math.abs(acc) > swipeMin) swipe?.invoke(if (acc < 0) 1 else -1) },
                    ) { change, dx -> acc += dx; if (swipe != null) change.consume() }
                }
                .pointerInput(pane, size, onLink, offsetX, cols, rows) {
                    detectTapGestures(
                        onLongPress = {},
                        // 흐르는 중에 손을 대면 멈춘다. 그 손길은 멈추는 데만 쓰고 자판을 열거나 클릭을 보내지 않는다.
                        onPress = { glide.caught = glide.job?.isActive == true; glide.job?.cancel() },
                    ) { pos ->
                        if (glide.caught) return@detectTapGestures
                        if (selection != null) { selection = null; return@detectTapGestures }
                        val opened = onLink?.let { linkAt(pane, pos.x - offsetX, pos.y, renderer.fontWidth, line, topRow) }
                        if (opened != null) { onLink(opened); return@detectTapGestures }
                        val col = ((pos.x - offsetX) / renderer.fontWidth).toInt().coerceIn(0, cols - 1)
                        val row = (pos.y / line).toInt().coerceIn(0, rows - 1)
                        // 지나간 내용을 보는 중이 아니면, 고르기 목록(❯ 1. …)의 항목을 누른 경우 그 번호를 보낸다.
                        val pick = if (topRow == 0) menuNumberAt(pane, row) else null
                        if (pick != null) { live.sendKey(pane.id, pick); return@detectTapGestures }
                        // 마우스를 켠 프로그램(TUI 앱 등)에는 누른 자리 클릭도 보낸다. 자판은 그대로 연다.
                        if (topRow == 0) live.click(pane.id, col, row)
                        input.value?.showKeyboard()
                    }
                }
                .pointerInput(pane, size, offsetX, cols, rows) {
                    // 길게 누르면 그 낱말을 고르고, 누른 채 끌면 고르는 범위를 늘린다.
                    fun cellAt(x: Float, y: Float) =
                        ((x - offsetX) / renderer.fontWidth).toInt().coerceIn(0, cols - 1) to (y / line).toInt().coerceIn(0, rows - 1) + topRow
                    detectDragGesturesAfterLongPress(
                        onDragStart = { pos ->
                            val (col, row) = cellAt(pos.x, pos.y)
                            selection = wordAt(pane, col, row)
                        },
                    ) { change, _ ->
                        change.consume()
                        val (col, row) = cellAt(change.position.x, change.position.y)
                        selection = selection?.copy(endCol = col, endRow = row)
                    }
                },
        ) {
            @Suppress("UNUSED_EXPRESSION") tick
            drawIntoCanvas { c ->
                c.nativeCanvas.save()
                c.nativeCanvas.translate(offsetX, 0f)
                synchronized(pane.lock) {
                    val max = pane.emulator.screen.activeTranscriptRows
                    val top = topRow.coerceIn(-max, 0)
                    val sel = selection?.ordered()
                    if (sel == null) renderer.render(pane.emulator, c.nativeCanvas, top, -1, -1, -1, -1)
                    else renderer.render(pane.emulator, c.nativeCanvas, top, sel.startRow, sel.endRow, sel.startCol, sel.endCol)
                    // 한글 조합 중인 글자는 커서 자리에 미리 보여 준다(조합이 끝나면 tmux로 간다).
                    if (composing.isNotEmpty()) {
                        val x = pane.emulator.cursorCol * renderer.fontWidth
                        val y = (pane.emulator.cursorRow - top) * line
                        composePaint.typeface = TerminalFont.typeface
                        composePaint.textSize = size.toFloat()
                        val tw = composePaint.measureText(composing)
                        composePaint.color = android.graphics.Color.WHITE
                        c.nativeCanvas.drawRect(x, y, x + tw, y + line, composePaint)
                        composePaint.color = android.graphics.Color.BLACK
                        c.nativeCanvas.drawText(composing, x, y + line - composePaint.descent(), composePaint)
                    }
                }
                c.nativeCanvas.restore()
            }
        }

        // 지나간 내용을 보는 동안에만 뜬다. 누르면 맨 아래(지금 화면)로 부드럽게 내려간다.
        AnimatedVisibility(
            visible = topRow < 0,
            modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 10.dp),
            enter = fadeIn(tween(250)),
            exit = fadeOut(tween(250)),
        ) {
            Row(
                Modifier.glass().clickable {
                    glide.job?.cancel()
                    glide.job = scope.launch {
                        animate(topRow.toFloat(), 0f, animationSpec = tween(550, easing = FastOutSlowInEasing)) { v, _ -> topRow = v.roundToInt().coerceAtMost(0) }
                        topRow = 0
                    }
                }.padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmIcon(Lucide.ArrowDown, Fm.colors.text, null, 15.dp)
                Spacer(Modifier.width(6.dp))
                FmText("맨 아래로", Fm.type.bodyStrong, Fm.colors.text)
            }
        }

        selection?.let { sel ->
            Row(
                Modifier.align(Alignment.TopCenter).padding(top = 8.dp).glass(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmText(
                    "복사", Fm.type.bodyStrong, Fm.colors.text,
                    Modifier.clickable {
                        val o = sel.ordered()
                        val text = synchronized(pane.lock) {
                            runCatching { pane.emulator.screen.getSelectedText(o.startCol, o.startRow, o.endCol, o.endRow) }.getOrNull()
                        }
                        if (!text.isNullOrEmpty()) clipboard.setText(AnnotatedString(text))
                        selection = null
                    }.padding(horizontal = 16.dp, vertical = 8.dp),
                )
                FmText(
                    "취소", Fm.type.body, Fm.colors.muted,
                    Modifier.clickable { selection = null }.padding(horizontal = 16.dp, vertical = 8.dp),
                )
            }
        }
    }
}

/** 고른 범위. 줄은 기록 줄을 포함한 번호(지나간 줄은 음수)라 스크롤해도 같은 글자에 붙어 있다. */
private data class Sel(val startCol: Int, val startRow: Int, val endCol: Int, val endRow: Int) {
    fun ordered(): Sel =
        if (endRow < startRow || (endRow == startRow && endCol < startCol)) Sel(endCol, endRow, startCol, startRow) else this
}

/** 손을 뗀 뒤 흐르는 스크롤. [caught]는 방금 손길이 그 흐름을 멈추는 데 쓰였는지. */
private class Glide {
    var job: Job? = null
    var caught = false
}

/** 누른 칸의 낱말(빈칸 사이). 빈칸을 눌렀으면 그 칸 하나. */
private fun wordAt(pane: LivePane, col: Int, row: Int): Sel {
    val text = synchronized(pane.lock) {
        runCatching { pane.emulator.screen.getSelectedText(0, row, pane.emulator.mColumns - 1, row) }.getOrNull()
    }.orEmpty()
    val (a, b) = wordSpan(text, col) ?: return Sel(col, row, col, row)
    return Sel(a, row, b, row)
}

/** 글자 하나가 차지하는 칸 수. 한글·한자·그림 문자는 2칸, 결합 문자는 0칸. */
private fun cellWidth(codePoint: Int): Int = WcWidth.width(codePoint).coerceAtLeast(0)

/** 글 전체가 차지하는 칸 수. */
internal fun colsOf(text: String): Int {
    var cols = 0
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        cols += cellWidth(cp)
        i += Character.charCount(cp)
    }
    return cols
}

/** [col]칸에 그려진 글자가 [text]의 몇 번째 글자인지. 줄 글자보다 오른쪽이면 `text.length`. */
internal fun charIndexAt(text: String, col: Int): Int {
    var at = 0
    var i = 0
    while (i < text.length) {
        val cp = text.codePointAt(i)
        val w = cellWidth(cp)
        if (w > 0 && col < at + w) return i
        at += w
        i += Character.charCount(cp)
    }
    return text.length
}

/** [col]칸을 눌렀을 때 그 낱말(빈칸 사이)의 첫 칸과 끝 칸. 빈칸이나 줄 밖을 눌렀으면 null. 2칸 글자의 끝 칸은 뒤쪽 칸이다. */
internal fun wordSpan(text: String, col: Int): Pair<Int, Int>? {
    val i = charIndexAt(text, col)
    if (col < 0 || i >= text.length || text[i].isWhitespace()) return null
    var a = i
    var b = i
    while (a > 0 && !text[a - 1].isWhitespace()) a--
    while (b < text.length - 1 && !text[b + 1].isWhitespace()) b++
    return colsOf(text.substring(0, a)) to colsOf(text.substring(0, b + 1)) - 1
}

private val composePaint = android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG)

private val menuItem = Regex("""^[\s│]*(?:[❯›>]\s*)?(\d{1,2})[.)]\s+\S""")
private val menuCursor = Regex("""^[\s│]*[❯›]\s*\d{1,2}[.)]\s""")

/**
 * 누른 줄이 고르기 목록의 항목이면 그 번호. 번호 키로 고르는 TUI 프로그램은 바로 고른다.
 * 답변 속 그냥 번호 목록을 잘못 누르지 않게, 가까이(위아래 15줄 안)에 고르는 표시(❯ 숫자.)가 있을 때만 본다.
 */
private fun menuNumberAt(pane: LivePane, row: Int): String? {
    val lines = synchronized(pane.lock) {
        val e = pane.emulator
        (0 until e.mRows).map { r -> runCatching { e.getSelectedText(0, r, e.mColumns - 1, r) }.getOrNull().orEmpty() }
    }
    val n = menuItem.find(lines.getOrNull(row) ?: return null)?.groupValues?.get(1) ?: return null
    val near = (row - 15).coerceAtLeast(0)..(row + 15).coerceAtMost(lines.lastIndex)
    return if (near.any { menuCursor.containsMatchIn(lines[it]) }) n else null
}

/** 누른 자리 줄에 있는 주소. 없으면 null. */
private fun linkAt(pane: LivePane, x: Float, y: Float, cellW: Float, line: Float, topRow: Int): String? {
    val row = (y / line).toInt() + topRow
    val col = (x / cellW).toInt()
    // 긴 주소는 여러 줄로 넘어간다. 앞뒤 몇 줄을 읽어 이어 붙인 뒤 누른 자리의 주소를 찾는다.
    val (rows, hard, at) = synchronized(pane.lock) {
        runCatching {
            val e = pane.emulator
            val sc = e.screen
            val cols = e.mColumns
            val from = maxOf(-sc.activeTranscriptRows, row - LinkReach)
            val to = minOf(e.mRows - 1, row + LinkReach)
            val texts = (from..to).map { sc.getSelectedText(0, it, cols - 1, it) }
            val wraps = (from..to).map { sc.getLineWrap(it) }
            Triple(texts, wraps, row - from)
        }.getOrNull()
    } ?: return null
    return linkInRows(rows, hard, at, col, pane.emulator.mColumns)
}

private const val LinkReach = 6

/**
 * 화면 줄 [rows] 중 [row]번 줄 [col]칸을 눌렀을 때 열 주소. [hard]는 터미널이 직접 줄을 넘긴 줄인지.
 * TUI 프로그램이 스스로 줄을 나누면 다음 줄이 들여쓰기로 시작하고 오른쪽 끝도 몇 칸 비어 있다.
 * 그래서 주소가 줄 끝까지 닿아 있고(끝에서 [SoftMargin]칸 안) 다음 줄 첫 낱말이 주소 글자로만 되어 있으면 이어 붙인다.
 */
internal fun linkInRows(rows: List<String>, hard: List<Boolean>, row: Int, col: Int, cols: Int): String? {
    if (row !in rows.indices) return null
    fun joins(r: Int): Boolean {
        if (r !in 0 until rows.lastIndex) return false
        if (hard.getOrElse(r) { false }) return true
        val cur = rows[r].trimEnd()
        val next = rows[r + 1].trim()
        if (cur.isEmpty() || next.isEmpty() || colsOf(cur) < cols - SoftMargin) return false
        val tail = cur.substringAfterLast(' ')
        val head = next.substringBefore(' ')
        return urlRegex.findAll(cur).any { it.range.last == cur.lastIndex } && tail.isNotEmpty() && head.all { it !in UrlStops }
    }
    var first = row
    while (joins(first - 1)) first--
    var last = row
    while (joins(last)) last++
    val joined = StringBuilder()
    var at = 0
    for (r in first..last) {
        val raw = rows[r]
        // 넘어온 줄은 들여쓰기를 떼고 붙인다. 터미널이 넘긴 줄은 그대로.
        val lead = if (r > first && !hard[r - 1]) raw.length - raw.trimStart().length else 0
        val t = if (r < last && !hard[r]) raw.trimEnd() else raw
        // 누른 칸을 글자 자리로 바꾼다(한글 같은 2칸 글자가 앞에 있으면 칸 번호와 글자 번호가 다르다).
        if (r == row) at = joined.length + (charIndexAt(raw, col) - lead).coerceAtLeast(0)
        joined.append(if (r < last && hard[r]) t + " ".repeat((cols - colsOf(t)).coerceAtLeast(0)) else t.drop(lead))
    }
    val text = joined.toString()
    val hits = urlRegex.findAll(text).toList()
    val hit = hits.firstOrNull { at in it.range } ?: hits.singleOrNull() ?: return null
    val url = hit.value.trimEnd('.', ',', ';', ':')
    return if (url.startsWith("http")) url else "http://$url"
}

private const val SoftMargin = 8
private val UrlStops = "'\"<>()[]│".toSet()
