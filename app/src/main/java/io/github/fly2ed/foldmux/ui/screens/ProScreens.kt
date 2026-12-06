package io.github.fly2ed.foldmux.ui.screens

import android.Manifest
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.Hub
import androidx.compose.runtime.collectAsState
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.ui.components.ChipButton
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.Group
import io.github.fly2ed.foldmux.ui.components.ListRow
import io.github.fly2ed.foldmux.ui.components.LiveDot
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.PrimaryButton
import io.github.fly2ed.foldmux.ui.components.SectionLabel
import io.github.fly2ed.foldmux.ui.components.SubScreen
import io.github.fly2ed.foldmux.ui.theme.Fm

/** S23 Pro. 터미널은 계속 무료라는 말을 맨 먼저. */
@Composable
fun ProScreen(onBack: () -> Unit) {
    val c = Fm.colors
    var plan by rememberSaveable { mutableStateOf(0) }
    SubScreen("Pro", onBack) {
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            FmText("터미널은 계속 무료예요", Fm.type.title, c.text)
            Spacer(Modifier.height(6.dp))
            FmText("Pro는 폴드를 더 편하게 쓰게 해 주는 것들이에요", Fm.type.body, c.muted)
        }
        Group {
            Benefit(Lucide.Monitor, "앱 안 미리보기", "localhost를 터미널 옆에 띄우고 고른 요소를 바로 작성창에")
            Benefit(Lucide.Bell, "알림 중계", "앱을 닫아도 승인 요청과 작업 끝 알림이 와요")
            Benefit(Lucide.Grid, "위젯", "홈 화면에서 에이전트 상태 보고 바로 허용")
            Benefit(Lucide.Heart, "테마, 아이콘, 후원자 표시", "만드는 사람을 돕는 방법이기도 해요")
        }
        SectionLabel("요금")
        Row(Modifier.padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PlanCard("1년", "$14.99", "한 달에 $1.25", plan == 0, Modifier.weight(1f)) { plan = 0 }
            PlanCard("평생", "$39.99", "한 번만 내요", plan == 1, Modifier.weight(1f)) { plan = 1 }
        }
        Spacer(Modifier.height(16.dp))
        PrimaryButton(if (plan == 0) "7일 무료로 시작" else "평생 이용권 사기", {}, Modifier.padding(horizontal = 12.dp).fillMaxWidth())
        FmText(
            if (plan == 0) "7일 안에 끄면 돈이 나가지 않아요" else "",
            Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
        )
        FmText(
            "소스는 GitHub에 있어요. 직접 빌드하면 모든 기능이 무료예요.",
            Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp), maxLines = 2,
        )
    }
}

@Composable
private fun Benefit(icon: ImageVector, title: String, desc: String) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 11.dp), verticalAlignment = Alignment.CenterVertically) {
        val c = Fm.colors
        Box(Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.surface2), contentAlignment = Alignment.Center) {
            FmIcon(icon, c.text, null, 17.dp)
        }
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            FmText(title, Fm.type.bodyStrong, c.text)
            FmText(desc, Fm.type.caption, c.muted, maxLines = 2)
        }
    }
}

@Composable
private fun PlanCard(name: String, price: String, note: String, on: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val c = Fm.colors
    val bg by animateColorAsState(if (on) c.surface3 else c.surface, label = "plan")
    Column(
        modifier.clip(RoundedCornerShape(16.dp)).background(bg).clickable(role = Role.RadioButton, onClick = onClick).padding(14.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FmText(name, Fm.type.label, c.muted, Modifier.weight(1f))
            Box(
                Modifier.size(18.dp).clip(CircleShape).background(if (on) c.accent else c.surface3),
                contentAlignment = Alignment.Center,
            ) { if (on) FmIcon(Lucide.Check, c.onAccent, null, 12.dp) }
        }
        Spacer(Modifier.height(6.dp))
        FmText(price, Fm.type.title, c.text)
        FmText(note, Fm.type.caption, c.muted)
    }
}

/** S24 위젯 미리보기. 홈 화면 위젯을 붙이기 전 모양을 앱 안에서 본다. */
@Composable
fun WidgetScreen(onBack: () -> Unit) {
    val c = Fm.colors
    SubScreen("위젯", onBack) {
        SectionLabel("에이전트 상태 4×2")
        WidgetFrame {
            FmText("foldmux", Fm.type.label, c.muted)
            Spacer(Modifier.height(8.dp))
            Hub.sessions(Hub.states.collectAsState().value).filter { it.state != SessionState.Idle }.forEach { s ->
                Row(Modifier.fillMaxWidth().padding(vertical = 5.dp), verticalAlignment = Alignment.CenterVertically) {
                    LiveDot(if (s.state == SessionState.WaitingApproval) c.wait else c.accent)
                    Spacer(Modifier.width(8.dp))
                    Column(Modifier.weight(1f)) {
                        FmText(s.name, Fm.type.mono, c.text)
                        FmText(if (s.state == SessionState.WaitingApproval) "Bash(npm run build)" else "작업 중", Fm.type.caption, c.muted)
                    }
                    if (s.state == SessionState.WaitingApproval) {
                        ChipButton("거절") {}
                        Spacer(Modifier.width(6.dp))
                        ChipButton("허용", on = true) {}
                    }
                }
            }
        }
        SectionLabel("미리보기 2×1")
        WidgetFrame(Modifier.width(200.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                FmIcon(Lucide.Globe, c.text, null, 16.dp)
                Spacer(Modifier.width(8.dp))
                FmText("3013", Fm.type.mono, c.text)
                Spacer(Modifier.width(6.dp))
                FmText("webapp", Fm.type.caption, c.muted)
            }
        }
        FmText("위젯은 Pro 기능이에요", Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp, vertical = 12.dp))
    }
}

@Composable
private fun WidgetFrame(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        Modifier.padding(horizontal = 12.dp).then(modifier).clip(RoundedCornerShape(26.dp)).background(Fm.colors.surface2).padding(16.dp),
    ) { content() }
}

/** 개발용: 모든 화면과 상태를 한곳에서 연다. route는 App이 해석한다. */
data class GalleryItem(val title: String, val route: String)

object Gallery {
    val groups = listOf(
        "연결" to listOf(
            GalleryItem("S1 처음 실행", "welcome"),
            GalleryItem("S2 서버 추가", "addServer"),
            GalleryItem("S3 서버 확인, 처음", "hostkey:new"),
            GalleryItem("S3 서버 확인, 지문 바뀜", "hostkey:changed"),
            GalleryItem("S4 SSH 키 넣기", "keysetup"),
            GalleryItem("S6 서버 화면", "server:Mac mini"),
            GalleryItem("S6 서버 화면, tmux 없음", "server:devbox#notmux"),
        ),
        "세션" to listOf(
            GalleryItem("S5 홈", "home"),
            GalleryItem("S7 새 세션", "home#new"),
            GalleryItem("S8 터미널", "term:webapp"),
            GalleryItem("S9 패인", "term:webapp#panes"),
            GalleryItem("S11 단축키", "term:webapp#keys"),
            GalleryItem("S12 작성창", "term:webapp#compose"),
            GalleryItem("S12 작성창, 못 보냄", "term:webapp#failed"),
            GalleryItem("S14 링크 메뉴, 바깥", "term:webapp#link"),
            GalleryItem("S14 링크 메뉴, localhost", "term:webapp#local"),
        ),
        "웹" to listOf(
            GalleryItem("S15 미리보기", "term:webapp#preview"),
            GalleryItem("S16 요소 고르기", "term:webapp#inspect"),
            GalleryItem("S17 Chrome으로 열기", "term:webapp#chrome"),
        ),
        "상태" to listOf(
            GalleryItem("S18 다시 연결", "term:webapp#reconnect"),
            GalleryItem("S19 세션 끝남", "error:Ended"),
            GalleryItem("S19 tmux 없음", "error:NoTmux"),
            GalleryItem("S19 tmux 버전 낮음", "error:OldTmux"),
            GalleryItem("S19 Tailscale 승인", "error:Tailscale"),
            GalleryItem("S20 앱 안 알림", "term:webapp#notify"),
        ),
        "그 밖" to listOf(
            GalleryItem("S21 설정", "settings"),
            GalleryItem("S22 키 바 편집", "keys:folded"),
            GalleryItem("S23 Pro", "pro"),
            GalleryItem("S24 위젯", "widget"),
        ),
    )
}

@Composable
fun GalleryScreen(onBack: () -> Unit, onOpen: (String) -> Unit) {
    val c = Fm.colors
    val ctx = LocalContext.current
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok -> if (ok) Notify.postApproval(ctx) }
    SubScreen("화면 모음", onBack) {
        FmText("개발용 빌드에만 보여요", Fm.type.caption, c.muted, Modifier.padding(horizontal = 20.dp))
        Gallery.groups.forEach { (name, items) ->
            SectionLabel(name)
            Group {
                items.forEach { item ->
                    ListRow(Lucide.Window, item.title, item.route, onClick = { onOpen(item.route) }) {
                        FmIcon(Lucide.ChevronRight, c.muted, null, 16.dp)
                    }
                }
                if (name == "상태") ListRow(Lucide.Bell, "S20 시스템 알림 보내기", "허용·거절 버튼이 달린 실제 알림", onClick = {
                    if (Notify.canPost(ctx)) Notify.postApproval(ctx)
                    else if (Build.VERSION.SDK_INT >= 33) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                })
            }
        }
    }
}
