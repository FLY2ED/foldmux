package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.CompositionLocalProvider
import io.github.fly2ed.foldmux.BuildConfig
import io.github.fly2ed.foldmux.ui.components.LocalOnBoard
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import io.github.fly2ed.foldmux.ui.components.IconButton
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.LinkTarget
import io.github.fly2ed.foldmux.data.LocalPrefs
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.Group
import io.github.fly2ed.foldmux.ui.components.ListRow
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.Pill
import io.github.fly2ed.foldmux.ui.components.SectionLabel
import io.github.fly2ed.foldmux.ui.components.Segmented
import io.github.fly2ed.foldmux.ui.components.Stepper
import io.github.fly2ed.foldmux.ui.components.SubScreen
import io.github.fly2ed.foldmux.ui.components.SwitchRow
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 설정에서 다른 화면으로 가는 길. */
class SettingsActions(
    val onEditKeys: (unfolded: Boolean) -> Unit,
    val onServers: () -> Unit,
    val onPro: () -> Unit,
    val onKeys: () -> Unit,
    val onWidget: () -> Unit,
    val onGallery: (() -> Unit)?,
)

enum class SettingsGroup(val title: String, val icon: ImageVector) {
    Terminal("터미널", Lucide.Terminal),
    Keys("키 바", Lucide.Keyboard),
    Links("링크 열기", Lucide.Globe),
    Notify("알림", Lucide.Bell),
    Connect("연결", Lucide.Server),
    About("foldmux", Lucide.Sparkles),
    Dev("개발", Lucide.List),
}

@Composable
private fun SectionBody(g: SettingsGroup, a: SettingsActions) {
    when (g) {
        SettingsGroup.Terminal -> TerminalSection(a)
        SettingsGroup.Keys -> KeysSection(a)
        SettingsGroup.Links -> LinksSection(a)
        SettingsGroup.Notify -> NotifySection(a)
        SettingsGroup.Connect -> ConnectSection(a)
        SettingsGroup.About -> AboutSection(a)
        SettingsGroup.Dev -> DevSection(a)
    }
}

/** S21 설정. 바꾸면 바로 저장되고 바로 보인다. 펼치면 왼쪽 목록, 오른쪽 내용. */
@Composable
fun SettingsScreen(
    onBack: () -> Unit,
    onEditKeys: (unfolded: Boolean) -> Unit,
    onServers: () -> Unit,
    onPro: () -> Unit,
    onKeys: () -> Unit = {},
    onWidget: () -> Unit = {},
    onGallery: (() -> Unit)? = null,
    expanded: Boolean = false,
    group: SettingsGroup = SettingsGroup.Terminal,
) {
    val a = SettingsActions(onEditKeys, onServers, onPro, onKeys, onWidget, onGallery)
    val groups = SettingsGroup.entries.filter { it != SettingsGroup.Dev || onGallery != null }
    // 펼친 화면은 왼쪽 목록을 SettingsShell이 그리고, 여기서는 고른 묶음만.
    if (expanded) Box(Modifier.fillMaxSize(), contentAlignment = Alignment.TopStart) {
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState())
                .navigationBarsPadding().padding(top = 12.dp, bottom = 24.dp),
        ) {
            FmText(group.title, Fm.type.title, Fm.colors.text, Modifier.padding(start = 20.dp, top = 8.dp, bottom = 12.dp))
            SectionBody(group, a)
        }
    }
    else SubScreen("설정", onBack) {
        groups.forEach { g ->
            SectionLabel(g.title)
            SectionBody(g, a)
        }
    }
}

/**
 * 펼친 화면 설정의 틀. 왼쪽 목록은 늘 남고, 오른쪽만 바뀐다.
 * 서버 관리·키 바 편집 같은 안쪽 화면도 오른쪽에 열려서 어디 있는지 잃지 않는다.
 */
@Composable
fun SettingsShell(
    selected: SettingsGroup,
    onSelect: (SettingsGroup) -> Unit,
    onBack: () -> Unit,
    showDev: Boolean,
    page: String,
    content: @Composable (String) -> Unit,
) {
    val c = Fm.colors
    val groups = SettingsGroup.entries.filter { it != SettingsGroup.Dev || showDev }
    Row(Modifier.fillMaxSize().background(c.surface)) {
        Column(Modifier.width(240.dp).fillMaxHeight().navigationBarsPadding().padding(horizontal = 8.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                IconButton(Lucide.Back, "뒤로", onBack)
                FmText("설정", Fm.type.heading, c.text, Modifier.padding(start = 2.dp))
            }
            Spacer(Modifier.height(6.dp))
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                groups.forEach { g -> SettingsNavItem(g, g == selected) { onSelect(g) } }
            }
        }
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(topStart = 8.dp, bottomStart = 8.dp)).background(c.bg),
        ) {
            AnimatedContent(
                page,
                transitionSpec = { (fadeIn(tween(220)) + slideInVertically(tween(260)) { it / 16 }) togetherWith fadeOut(tween(140)) },
                label = "settingsPage",
            ) { key -> CompositionLocalProvider(LocalOnBoard provides true) { content(key) } }
        }
    }
}

@Composable
private fun SettingsNavItem(g: SettingsGroup, active: Boolean, onClick: () -> Unit) {
    val c = Fm.colors
    val bg by animateColorAsState(if (active) c.surface3 else c.surface, label = "nav")
    Row(
        Modifier.fillMaxWidth().height(40.dp).clip(RoundedCornerShape(percent = 50)).background(bg)
            .clickable(role = Role.Tab, onClick = onClick).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(g.icon, if (active) c.text else c.muted, null, 17.dp)
        Spacer(Modifier.width(12.dp))
        FmText(g.title, Fm.type.body, if (active) c.text else c.text.copy(alpha = 0.8f))
    }
}

@Composable
private fun TerminalSection(a: SettingsActions) {
    val c = Fm.colors
    val p = LocalPrefs.current
    Group {
        ListRow(Lucide.Type, "글자 크기", "터미널 글자만 바뀌어요") {
            Stepper("${p.terminalSize}", { p.updateTerminalSize(p.terminalSize - 1) }, { p.updateTerminalSize(p.terminalSize + 1) })
        }
        Column(Modifier.padding(14.dp)) {
            FmText("글꼴", Fm.type.body, c.text, Modifier.padding(bottom = 10.dp))
            val ctx = androidx.compose.ui.platform.LocalContext.current
            val fonts = io.github.fly2ed.foldmux.ui.components.TermFont.entries
            Segmented(
                fonts.map { it.label },
                fonts.indexOf(p.terminalFont),
                { i ->
                    val f = fonts[i]
                    if (f != p.terminalFont) {
                        p.updateTerminalFont(f)
                        io.github.fly2ed.foldmux.ui.components.TerminalFont.load(ctx.assets, f)
                        // 칸 크기가 달라지므로 화면을 새로 그려 tmux에도 새 칸 수를 알린다.
                        ctx.findActivity()?.recreate()
                    }
                },
                Modifier.fillMaxWidth(),
            )
            FmText(
                if (p.terminalFont == io.github.fly2ed.foldmux.ui.components.TermFont.JetBrains) "remux와 같은 글꼴이에요. 한글은 폰 기본 글꼴로 나와요."
                else "한글도 D2Coding으로 나와요. 영문 폭이 조금 더 좁아요.",
                Fm.type.caption, c.muted, Modifier.padding(top = 8.dp),
            )
        }
        SwitchRow(Lucide.Keyboard, "열 때 키 바 보이기", null, p.keyBarOnOpen, p::updateKeyBarOnOpen)
        SwitchRow(Lucide.Maximize, "접으면 pane 크게 보기", "작은 화면에서는 pane 하나만 가득 채워요", p.zoomOnFolded, p::updateZoomOnFolded)
        SwitchRow(Lucide.Columns, "고르지 않은 pane 어둡게", "끄면 모두 밝게 두고 고른 pane만 테두리로 보여요", p.dimOtherPanes, p::updateDimOtherPanes)
    }
}

@Composable
private fun KeysSection(a: SettingsActions) {
    val c = Fm.colors
    val p = LocalPrefs.current
    Group {
        ListRow(Lucide.Phone, "접은 화면 키 바", "${p.foldedKeys.size}개", onClick = { a.onEditKeys(false) }) {
            FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp)
        }
        ListRow(Lucide.Window, "펼친 화면 키 바", "${p.unfoldedKeys.size}개", onClick = { a.onEditKeys(true) }) {
            FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp)
        }
    }
}

@Composable
private fun LinksSection(a: SettingsActions) {
    val c = Fm.colors
    val p = LocalPrefs.current
    Group {
        Column(Modifier.padding(14.dp)) {
            FmText("localhost 링크를 누르면", Fm.type.body, c.text, Modifier.padding(bottom = 10.dp))
            val opts = listOf(LinkTarget.Ask, LinkTarget.Chrome, LinkTarget.Preview)
            Segmented(
                listOf("매번 묻기", "Chrome", "앱 안에서"),
                opts.indexOf(p.linkTarget),
                { p.updateLinkTarget(opts[it]) },
                Modifier.fillMaxWidth(),
            )
            if (p.linkTarget == LinkTarget.Preview) {
                FmText("앱 안 미리보기는 Pro 기능이에요", Fm.type.caption, c.muted, Modifier.padding(top = 8.dp))
            }
        }
        Column(Modifier.padding(14.dp)) {
            FmText("다른 웹 링크를 누르면", Fm.type.body, c.text, Modifier.padding(bottom = 10.dp))
            val opts = listOf(LinkTarget.Ask, LinkTarget.Chrome, LinkTarget.Preview)
            Segmented(
                listOf("매번 묻기", "브라우저", "앱 안에서"),
                opts.indexOf(p.outsideLinkTarget),
                { p.updateOutsideLinkTarget(opts[it]) },
                Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun NotifySection(a: SettingsActions) {
    val c = Fm.colors
    val p = LocalPrefs.current
    Group {
        SwitchRow(Lucide.Bell, "승인을 기다릴 때", null, p.notifyApproval, p::updateNotifyApproval)
        SwitchRow(Lucide.Check, "작업이 끝났을 때", null, p.notifyDone, p::updateNotifyDone)
        SwitchRow(Lucide.Phone, "진동", null, p.vibrate, p::updateVibrate)
    }
}

@Composable
private fun ConnectSection(a: SettingsActions) {
    val c = Fm.colors
    val p = LocalPrefs.current
    Group {
        ListRow(Lucide.Server, "서버 관리", onClick = a.onServers) { FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp) }
        ListRow(Lucide.Key, "SSH 키", "공개키 복사, 서버에 넣기", onClick = a.onKeys) { FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp) }
    }
}

@Composable
private fun AboutSection(a: SettingsActions) {
    val c = Fm.colors
    val p = LocalPrefs.current
    Group {
        ListRow(Lucide.Sparkles, "Pro", "위젯, 테마, 앱 안 미리보기, 알림 중계", onClick = a.onPro) {
            Pill("연 구독", c.text, c.surface2)
        }
        ListRow(Lucide.Grid, "위젯", "홈 화면 위젯 미리보기", onClick = a.onWidget) { FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp) }
        ListRow(Lucide.Info, "정보", "버전 ${BuildConfig.VERSION_NAME}, 오픈 소스 라이선스")
    }
}

@Composable
private fun DevSection(a: SettingsActions) {
    val c = Fm.colors
    val open = a.onGallery ?: return
    Group {
        ListRow(Lucide.List, "화면 모음", "모든 화면과 상태를 바로 열기", onClick = open) { FmIcon(Lucide.ChevronRight, c.muted, null, 18.dp) }
    }
}

private tailrec fun android.content.Context.findActivity(): android.app.Activity? = when (this) {
    is android.app.Activity -> this
    is android.content.ContextWrapper -> baseContext.findActivity()
    else -> null
}
