package io.github.fly2ed.foldmux.ui.screens

import io.github.fly2ed.foldmux.data.Hub
import androidx.compose.runtime.LaunchedEffect

import android.annotation.SuppressLint
import android.webkit.WebSettings
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.activity.compose.BackHandler
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.platform.LocalContext
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.components.ChipButton
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.Segmented
import io.github.fly2ed.foldmux.ui.theme.Fm
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import kotlin.math.roundToInt

/** PC 보기에서 사이트를 그리는 폭. 패널 폭에 맞춰 줄여 보여 준다. */
private const val DesktopSiteWidth = 1280f
private const val PhoneSiteWidth = 390f

/** 요소 고르기로 집을 수 있는 사이트 요소. 실제 WebView에서는 DOM과 소스 위치에서 읽는다. */
data class SiteElement(val tag: String, val cls: String, val text: String, val source: String) {
    val selector: String get() = if (cls.isEmpty()) tag else "$tag.$cls"

    /** 작성창에 넣는 한 줄. 에이전트가 바로 찾아갈 수 있게 태그·글자·파일 위치를 담는다. */
    fun toPrompt(): String = buildString {
        append('<').append(tag)
        if (cls.isNotEmpty()) append(" class=\"").append(cls).append('"')
        append('>')
        if (text.isNotEmpty()) append(" \"").append(text).append('"')
        append(" (").append(source).append(')')
    }
}

private val SiteElements = mapOf(
    "nav" to SiteElement("header", "site-nav", "", "components/SiteHeader.vue:3"),
    "logo" to SiteElement("a", "logo", "webapp", "components/SiteHeader.vue:5"),
    "menu" to SiteElement("nav", "menu", "서비스 포트폴리오 블로그 문의", "components/SiteHeader.vue:9"),
    "title" to SiteElement("h1", "hero-title", "아이디어가 이륙하는 순간", "pages/index.vue:12"),
    "sub" to SiteElement("p", "hero-sub", "기획부터 출시까지 함께 만들어요", "pages/index.vue:15"),
    "cta" to SiteElement("button", "hero-cta", "상담 신청", "pages/index.vue:18"),
    "card0" to SiteElement("article", "work-card", "", "components/WorkCard.vue:2"),
    "card1" to SiteElement("article", "work-card", "", "components/WorkCard.vue:2"),
    "card2" to SiteElement("article", "work-card", "", "components/WorkCard.vue:2"),
)

/** 사이트 요소가 화면 어디에 있는지 모은다. 요소 고르기에서 손가락 아래 요소를 찾는 데 쓴다. */
private val LocalElementBounds = compositionLocalOf<MutableMap<String, Rect>?> { null }

@Composable
private fun Modifier.element(id: String): Modifier {
    val bounds = LocalElementBounds.current ?: return this
    return onGloballyPositioned { bounds[id] = it.boundsInRoot() }
}

/**
 * S15·S16 앱 안 미리보기. 펼치면 터미널 옆 패널, 접으면 화면 전체.
 * 맨 위 한 줄에 닫기(✕)·주소·새로 고침·요소 고르기를 모은다.
 * 요소 고르기는 브라우저 개발자 도구의 그것과 같다. 고른 요소는 작성창에 한 줄로 넣는다.
 * [desktop]을 넘기지 않으면 폰·PC 선택을 패널 안에서 기억한다.
 */
@Composable
fun PreviewPanel(
    url: String,
    onClose: () -> Unit,
    onToCompose: (String) -> Unit,
    modifier: Modifier = Modifier,
    startInspect: Boolean = false,
    desktop: Boolean? = null,
    onDesktop: ((Boolean) -> Unit)? = null,
) {
    val c = Fm.colors
    var ownDesktop by rememberSaveable { mutableStateOf(false) }
    val isDesktop = desktop ?: ownDesktop
    var inspecting by rememberSaveable { mutableStateOf(startInspect) }
    var picked by rememberSaveable { mutableStateOf(if (startInspect) "cta" else null as String?) }
    var reloads by rememberSaveable { mutableStateOf(0) }
    val bounds = remember { mutableStateMapOf<String, Rect>() }
    val local = isLocalLink(url)
    val port = linkPort(url) ?: 80
    // 실제 서버가 있으면 localhost는 SSH로 폰 안 포트에 이어 연다. 예시 화면이면 그림으로 보여 준다.
    val tunneled = local && !Hub.demo
    var tunnelUrl by remember(url) { mutableStateOf<String?>(null) }
    var tunnelError by remember(url) { mutableStateOf<String?>(null) }
    val tunnelScope = rememberCoroutineScope()
    if (tunneled) DisposableEffect(url) {
        val server = Hub.serverForPort(port)
        var opened: Int? = null
        val job = tunnelScope.launch {
            if (server == null) { tunnelError = "연결된 서버가 없어요"; return@launch }
            try {
                val local = Hub.forward(server, port)
                opened = local
                tunnelUrl = "http://127.0.0.1:$local/" + url.substringAfter("://").substringAfter('/', "")
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                tunnelError = e.message ?: "포트를 잇지 못했어요"
            }
        }
        // 미리보기를 닫으면 폰 안에 열어 둔 포트도 돌려준다.
        onDispose {
            job.cancel()
            val local = opened
            if (server != null && local != null) Hub.unforward(server, port, local)
        }
    }
    // 바깥 링크는 실제 WebView. 안에서 옮겨 다닌 주소를 맨 위 칸에 보여 준다.
    var shownUrl by rememberSaveable(url) { mutableStateOf(url) }
    Column(modifier.fillMaxSize().background(c.surface)) {
        Row(Modifier.fillMaxWidth().padding(6.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            BarButton(Lucide.X, "미리보기 닫기", onClick = onClose)
            Row(
                Modifier.weight(1f).height(36.dp).clip(CircleShape).background(c.surface2).padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmIcon(if (local || shownUrl.startsWith("https")) Lucide.Lock else Lucide.Globe, c.muted, null, 13.dp)
                Spacer(Modifier.width(6.dp))
                FmText(if (local) "localhost:$port" else shownUrl.substringAfter("://").trimEnd('/'), Fm.type.mono, c.text, maxLines = 1)
            }
            BarButton(Lucide.Refresh, "새로 고침") { reloads++ }
            if (local && !tunneled) BarButton(Lucide.Inspect, if (inspecting) "요소 고르기 끄기" else "요소 고르기", inspecting) { inspecting = !inspecting }
            else {
                val ctx = LocalContext.current
                BarButton(Lucide.External, "브라우저로 열기") { openInBrowser(ctx, shownUrl) }
            }
        }
        Segmented(
            listOf("폰", "PC"), if (isDesktop) 1 else 0,
            { v -> onDesktop?.invoke(v == 1) ?: run { ownDesktop = v == 1 } },
            Modifier.padding(horizontal = 6.dp).fillMaxWidth(),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(6.dp), contentAlignment = Alignment.TopCenter) {
            // PC는 1280 폭으로 그린 뒤 패널에 맞게 줄인다. 글자·간격이 함께 줄어 실제 PC 화면 비율이 된다.
            val scale = if (isDesktop) (maxWidth.value / DesktopSiteWidth).coerceAtMost(1f) else 1f
            val d = LocalDensity.current
            val siteDensity = Density(d.density * scale, d.fontScale)
            if (!local || tunneled) {
                Box(
                    Modifier.then(if (isDesktop) Modifier.fillMaxWidth() else Modifier.widthIn(max = PhoneSiteWidth.dp)).fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp)).background(Color.White),
                    contentAlignment = Alignment.Center,
                ) {
                    val target = if (local) tunnelUrl else url
                    when {
                        target != null -> RealSite(target, reloads, isDesktop) { if (!local) shownUrl = it }
                        tunnelError != null -> FmText(tunnelError!!, Fm.type.body, Color(0xFF52525B), Modifier.padding(16.dp), maxLines = 3)
                        else -> FmText("서버 포트 잇는 중", Fm.type.body, Color(0xFF52525B))
                    }
                }
            } else Box(
                Modifier.then(if (isDesktop) Modifier.fillMaxWidth() else Modifier.widthIn(max = PhoneSiteWidth.dp)).fillMaxHeight()
                    .clip(RoundedCornerShape(12.dp)).background(Color(0xFFFAFAFA)),
            ) {
                CompositionLocalProvider(LocalDensity provides siteDensity, LocalElementBounds provides bounds) { FakeSite(reloads) }
                InspectLayer(
                    bounds, inspecting, picked, siteDensity.density,
                    onPick = { picked = it; inspecting = false },
                )
            }
        }
        val el = picked?.let { SiteElements[it] }
        AnimatedVisibility(el != null) {
            if (el != null) PickedBar(el, onClear = { picked = null }, onToCompose = { onToCompose(el.toPrompt()) })
        }
    }
}

/** PC로 보기에서 쓰는 데스크톱 브라우저 이름. 이걸 보내야 사이트가 PC 화면을 준다. */
private const val DesktopAgent =
    "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/130.0.0.0 Safari/537.36"

/** 바깥 링크를 여는 실제 웹 화면. 뒤로 가기는 먼저 페이지 안에서 돌아간다. */
@SuppressLint("SetJavaScriptEnabled")
@Composable
private fun RealSite(url: String, reloads: Int, desktop: Boolean, onUrl: (String) -> Unit) {
    var web by remember { mutableStateOf<WebView?>(null) }
    var canBack by remember { mutableStateOf(false) }
    // 페이지를 못 열면 흰 화면만 남지 않게 이유를 보여 준다. 다시 불러오면 지운다.
    var failed by remember { mutableStateOf<String?>(null) }
    BackHandler(canBack) { web?.goBack() }
    Box(Modifier.fillMaxSize()) {
    AndroidView(
        factory = { ctx ->
            WebView(ctx).apply {
                settings.javaScriptEnabled = true
                settings.domStorageEnabled = true
                settings.loadWithOverviewMode = true
                webViewClient = object : WebViewClient() {
                    override fun doUpdateVisitedHistory(view: WebView, u: String, isReload: Boolean) {
                        canBack = view.canGoBack(); onUrl(u)
                    }
                    override fun onPageStarted(view: WebView, u: String, favicon: android.graphics.Bitmap?) { failed = null }
                    override fun onReceivedError(view: WebView, request: WebResourceRequest, error: WebResourceError) {
                        if (request.isForMainFrame) failed = "페이지를 열지 못했어요\n${error.description}"
                    }
                }
                loadUrl(url)
                web = this
            }
        },
        update = { v ->
            val agent = if (desktop) DesktopAgent else null
            if (v.settings.userAgentString != (agent ?: WebSettings.getDefaultUserAgent(v.context))) {
                v.settings.userAgentString = agent
                v.settings.useWideViewPort = desktop
                v.reload()
            }
        },
        onRelease = { it.destroy() },
        modifier = Modifier.fillMaxSize(),
    )
    failed?.let { msg ->
        Box(Modifier.fillMaxSize().background(Color.White).padding(16.dp), contentAlignment = Alignment.Center) {
            FmText(msg, Fm.type.body, Color(0xFF52525B), maxLines = 4)
        }
    }
    }
    var lastReload by remember { mutableStateOf(reloads) }
    if (reloads != lastReload) { lastReload = reloads; failed = null; web?.reload() }
}

/** 고른 요소 정보. 개발자 도구의 요소 탭을 한 줄로 줄였다. */
@Composable
private fun PickedBar(el: SiteElement, onClear: () -> Unit, onToCompose: () -> Unit) {
    val c = Fm.colors
    Column(Modifier.fillMaxWidth().background(c.surface2).padding(start = 12.dp, end = 6.dp, top = 6.dp, bottom = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FmText(el.selector, Fm.type.mono, InspectInk, Modifier.weight(1f))
            Box(
                Modifier.size(32.dp).clip(CircleShape).clickable(role = Role.Button, onClickLabel = "선택 풀기", onClick = onClear),
                contentAlignment = Alignment.Center,
            ) { FmIcon(Lucide.X, c.muted, "선택 풀기", 15.dp) }
        }
        if (el.text.isNotEmpty()) FmText("\"${el.text}\"", Fm.type.body, c.text, maxLines = 2)
        FmText(el.source, Fm.type.caption, c.muted)
        Spacer(Modifier.height(8.dp))
        ChipButton("작성창에 넣기", Lucide.Pen, on = true, onClick = onToCompose)
    }
}

private val InspectBlue = Color(0xFF3B82F6)
private val InspectInk = Color(0xFF8AB4F8)

/**
 * 요소 고르기 층. 켜져 있으면 누르거나 끌어서 손가락 아래 요소를 파란 상자로 보여 주고, 떼면 고른다.
 * 꺼져 있어도 고른 요소의 상자는 남긴다.
 */
@Composable
private fun InspectLayer(bounds: Map<String, Rect>, active: Boolean, picked: String?, siteDensity: Float, onPick: (String?) -> Unit) {
    var origin by remember { mutableStateOf(Offset.Zero) }
    var hover by remember { mutableStateOf<String?>(null) }
    fun hit(p: Offset): String? = bounds.entries
        .filter { it.value.translate(-origin).contains(p) }
        .minByOrNull { it.value.width * it.value.height }?.key
    Box(
        Modifier.fillMaxSize()
            .onGloballyPositioned { origin = it.boundsInRoot().topLeft }
            .then(
                if (active) Modifier.pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        hover = hit(down.position)
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull() ?: break
                            ch.consume()
                            if (!ch.pressed) break
                            hover = hit(ch.position)
                        }
                        onPick(hover)
                        hover = null
                    }
                } else Modifier,
            ),
    ) {
        val target = hover ?: picked
        val r = target?.let { bounds[it] }?.translate(-origin)
        if (r != null) {
            Canvas(Modifier.fillMaxSize()) {
                drawRect(InspectBlue.copy(alpha = 0.18f), r.topLeft, r.size)
                drawRect(InspectBlue, r.topLeft, r.size, style = Stroke(1.5.dp.toPx()))
            }
            val el = SiteElements[target]
            if (el != null) {
                val px = with(LocalDensity.current) { 22.dp.toPx() }
                val y = if (r.top >= px) r.top - px else r.bottom + 2f
                Row(
                    Modifier.offset { IntOffset(r.left.roundToInt().coerceAtLeast(0), y.roundToInt()) }
                        .clip(RoundedCornerShape(4.dp)).background(Color(0xFF202124)).padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    FmText(el.selector, Fm.type.caption, InspectInk)
                    Spacer(Modifier.width(6.dp))
                    FmText("${(r.width / siteDensity).roundToInt()}×${(r.height / siteDensity).roundToInt()}", Fm.type.caption, Color(0xFFBDC1C6))
                }
            }
        }
        if (active && hover == null) {
            FmText(
                "누르거나 끌어서 요소를 골라요", Fm.type.caption, Color.White,
                Modifier.align(Alignment.TopCenter).padding(top = 8.dp).clip(CircleShape).background(Color(0xCC202124))
                    .padding(horizontal = 12.dp, vertical = 5.dp),
            )
        }
    }
}

@Composable
private fun BarButton(icon: ImageVector, label: String, on: Boolean = false, onClick: () -> Unit) {
    val c = Fm.colors
    Box(
        Modifier.size(36.dp).clip(CircleShape).background(if (on) c.accent else c.surface2)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { FmIcon(icon, if (on) c.onAccent else c.text, label, 16.dp) }
}

/** 실제 WebView가 붙기 전 자리 표시. 날다데브 첫 화면 비슷하게, 넓으면 PC 배치로. */
@Composable
private fun FakeSite(reloads: Int) {
    val ink = Color(0xFF111113)
    val gray = Color(0xFFE4E4E7)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth > 700.dp
        Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = if (wide) 64.dp else 18.dp, vertical = 18.dp)) {
            Row(Modifier.fillMaxWidth().element("nav"), verticalAlignment = Alignment.CenterVertically) {
                FmText("webapp", Fm.type.heading, ink, Modifier.element("logo"))
                Spacer(Modifier.weight(1f))
                if (wide) {
                    Row(Modifier.element("menu"), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                        listOf("서비스", "포트폴리오", "블로그", "문의").forEach { FmText(it, Fm.type.body, Color(0xFF3F3F46)) }
                    }
                } else Box(Modifier.width(40.dp).height(8.dp).clip(CircleShape).background(gray).element("menu"))
            }
            Spacer(Modifier.height(if (wide) 96.dp else 28.dp))
            FmText(
                "아이디어가 이륙하는 순간", if (wide) Fm.type.title.copy(fontSize = Fm.type.title.fontSize * 2) else Fm.type.title, ink,
                Modifier.element("title"), maxLines = 2,
            )
            Spacer(Modifier.height(8.dp))
            FmText("기획부터 출시까지 함께 만들어요", Fm.type.body, Color(0xFF71717A), Modifier.element("sub"))
            Spacer(Modifier.height(16.dp))
            Box(Modifier.element("cta").clip(CircleShape).background(ink).padding(horizontal = 18.dp, vertical = 10.dp)) {
                FmText("상담 신청", Fm.type.bodyStrong, Color.White)
            }
            Spacer(Modifier.height(if (wide) 72.dp else 24.dp))
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    repeat(3) { Card(Modifier.weight(1f).height(180.dp).element("card$it")) }
                }
            } else repeat(3) {
                Card(Modifier.fillMaxWidth().height(90.dp).element("card$it"))
                Spacer(Modifier.height(10.dp))
            }
            if (reloads > 0) FmText("새로 고침 $reloads", Fm.type.caption, Color(0xFFA1A1AA))
        }
    }
}

@Composable
private fun Card(modifier: Modifier) {
    Box(modifier.clip(RoundedCornerShape(14.dp)).background(Color(0xFFF1F1F3)))
}
