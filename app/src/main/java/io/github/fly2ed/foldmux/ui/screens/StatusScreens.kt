package io.github.fly2ed.foldmux.ui.screens

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.MainActivity
import io.github.fly2ed.foldmux.ui.components.ChipButton
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.IconBadge
import io.github.fly2ed.foldmux.ui.components.LiveDot
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.PrimaryButton
import io.github.fly2ed.foldmux.ui.components.SecondaryButton
import io.github.fly2ed.foldmux.ui.components.glass
import io.github.fly2ed.foldmux.ui.theme.Fm
import kotlinx.coroutines.delay

/** S19 오류 종류. 모두 같은 틀(무슨 일, 왜, 서버가 한 말, 버튼 둘)에 담는다. */
enum class ErrorKind(
    val title: String,
    val desc: String,
    val said: String,
    val primary: String,
    val secondary: String,
) {
    Ended(
        "세션이 끝났어요", "webapp 세션의 마지막 창이 닫혔어요. 몰래 새로 만들지 않아요.",
        "[exited]", "같은 이름으로 새로 만들기", "세션 목록으로",
    ),
    NoTmux(
        "이 서버에 tmux가 없어요", "Mac mini에서 tmux를 찾지 못했어요. 설치하면 바로 이어서 쓸 수 있어요.",
        "zsh: command not found: tmux", "설치 명령 복사", "tmux 위치 넣기",
    ),
    OldTmux(
        "tmux가 오래됐어요", "지금은 3.0a예요. 크게 보기와 일부 기능은 3.1부터 돼요.",
        "tmux 3.0a", "업데이트 방법 보기", "그대로 쓰기",
    ),
    Tailscale(
        "Tailscale 승인이 끝났어요", "Mac mini에 다시 들어가려면 Tailscale에서 한 번 더 승인해야 해요.",
        "# Tailscale SSH requires an additional check.\n# To authenticate, visit: https://login.tailscale.com/a/…",
        "Tailscale 열기", "다시 시도",
    ),
}

@Composable
fun ErrorScreen(kind: ErrorKind, onPrimary: () -> Unit, onSecondary: () -> Unit) {
    val c = Fm.colors
    CenterPanel {
        IconBadge(
            when (kind) { ErrorKind.Ended -> Lucide.Terminal; ErrorKind.Tailscale -> Lucide.Lock; else -> Lucide.Alert },
            if (kind == ErrorKind.Ended) c.text else c.wait,
        )
        Spacer(Modifier.height(18.dp))
        FmText(kind.title, Fm.type.title, c.text)
        Spacer(Modifier.height(8.dp))
        FmText(kind.desc, Fm.type.body, c.muted, maxLines = 3)
        Spacer(Modifier.height(18.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(c.surface).padding(14.dp)) {
            FmText("서버가 한 말", Fm.type.label, c.muted)
            Spacer(Modifier.height(6.dp))
            FmText(kind.said, Fm.type.mono, c.text, maxLines = 4)
        }
        Spacer(Modifier.height(24.dp))
        PrimaryButton(kind.primary, onPrimary, Modifier.fillMaxWidth())
        Spacer(Modifier.height(8.dp))
        SecondaryButton(kind.secondary, onSecondary, Modifier.fillMaxWidth())
    }
}

/** 0.5초에서 시작해 두 배씩, 2분에서 멈춘다. */
fun reconnectDelayMs(attempt: Int): Long = (500L shl attempt.coerceIn(0, 8)).coerceAtMost(120_000L)

/**
 * S18 다시 연결 띠. 마지막 화면은 그대로 두고 위에 얇게 띄운다.
 * @param connecting 다음 시도를 기다리는 중이 아니라 지금 붙고 있다(남은 시간을 세지 않는다)
 * @param canRetry "지금" 버튼을 보일지. 막 붙기 시작했을 때는 숨겨 잘 가던 접속을 끊지 않게 한다
 */
@Composable
fun ReconnectBar(attempt: Int = 3, modifier: Modifier = Modifier, connecting: Boolean = false, canRetry: Boolean = true, onNow: () -> Unit = {}) {
    val c = Fm.colors
    var left by remember { mutableIntStateOf((reconnectDelayMs(attempt) / 1000).toInt()) }
    LaunchedEffect(attempt) {
        left = (reconnectDelayMs(attempt) / 1000).toInt().coerceAtLeast(1)
        while (left > 0) { delay(1000); left-- }
    }
    Row(
        modifier.glass().height(44.dp).padding(start = 14.dp, end = if (canRetry) 4.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(Lucide.WifiOff, c.wait, null, 16.dp)
        Spacer(Modifier.width(8.dp))
        FmText(if (left > 0 && !connecting) "다시 연결하는 중… ${left}초 뒤" else "다시 연결하는 중…", Fm.type.body, c.text)
        if (canRetry) {
            Spacer(Modifier.width(8.dp))
            ChipButton("지금", on = true) { onNow() }
        }
    }
}

/** 세션에 처음 붙는 동안 위에 얇게 띄운다. 오래 걸리면 [onRetry]를 넘겨 다시 해 볼 버튼을 보인다. */
@Composable
fun AttachingBar(modifier: Modifier = Modifier, onRetry: (() -> Unit)? = null) {
    val c = Fm.colors
    Row(
        modifier.glass().height(44.dp).padding(start = 14.dp, end = if (onRetry != null) 4.dp else 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiveDot(c.muted)
        Spacer(Modifier.width(8.dp))
        FmText("세션에 붙는 중…", Fm.type.body, c.text)
        if (onRetry != null) {
            Spacer(Modifier.width(8.dp))
            ChipButton("다시 연결", on = true) { onRetry() }
        }
    }
}

/** S17 Chrome으로 열었을 때. 무슨 일이 일어났는지 한 줄, Pro 안내는 작게. */
@Composable
fun ChromeBanner(port: Int, serverName: String, onPro: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier, local: Int = port) {
    val c = Fm.colors
    Column(modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface2).padding(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            FmIcon(Lucide.Globe, c.text, null, 18.dp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                FmText("Chrome에서 열었어요", Fm.type.bodyStrong, c.text)
                FmText("폰 $local 포트를 $serverName ${port}에 이었어요", Fm.type.caption, c.muted)
            }
            Box(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "닫기", onClick = onClose).padding(8.dp)) {
                FmIcon(Lucide.X, c.muted, "닫기", 16.dp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(c.surface3)
                .clickable(role = Role.Button, onClick = onPro).padding(horizontal = 12.dp, vertical = 9.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            FmIcon(Lucide.Sparkles, c.text, null, 14.dp)
            Spacer(Modifier.width(8.dp))
            FmText("앱 안에서 옆에 띄우기는 Pro, 7일 무료", Fm.type.caption, c.text, Modifier.weight(1f))
            FmIcon(Lucide.ChevronRight, c.muted, null, 14.dp)
        }
    }
}

/** S20 앱 안 알림. 지금 보고 있는 세션의 알림은 띄우지 않는다. */
@Composable
fun InAppBanner(session: String, pane: String, message: String, onOpen: () -> Unit, onClose: () -> Unit, modifier: Modifier = Modifier) {
    val c = Fm.colors
    Row(
        modifier.widthIn(max = 520.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(c.surface2)
            .clickable(role = Role.Button, onClick = onOpen).padding(start = 14.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LiveDot(c.wait)
        Spacer(Modifier.width(10.dp))
        Column(Modifier.weight(1f)) {
            FmText("$session › $pane", Fm.type.mono, c.text)
            FmText(message, Fm.type.caption, c.muted, maxLines = 2)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            ChipButton("보기", on = true, onClick = onOpen)
            Box(Modifier.clip(RoundedCornerShape(50)).clickable(role = Role.Button, onClickLabel = "닫기", onClick = onClose).padding(9.dp)) {
                FmIcon(Lucide.X, c.muted, "닫기", 16.dp)
            }
        }
    }
}

/** 알림 대상 세션을 지금 보고 있으면 띄우지 않는다. */
fun shouldShowInApp(eventSession: String, viewing: String?): Boolean = eventSession != viewing

private const val Channel = "approval"

/** S20 시스템 알림 맛보기. 실제로는 알림 중계 서버가 보낸다. */
object Notify {
    fun canPost(ctx: Context): Boolean =
        Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun postApproval(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(Channel, "승인 대기", NotificationManager.IMPORTANCE_HIGH))
        val open = PendingIntent.getActivity(
            ctx, 0, Intent(ctx, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        val n = android.app.Notification.Builder(ctx, Channel)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("webapp › claude 승인 대기")
            .setContentText("Bash(npm run build) 실행해도 될까요?")
            .setContentIntent(open)
            .setAutoCancel(true)
            .addAction(android.app.Notification.Action.Builder(null, "허용", open).build())
            .addAction(android.app.Notification.Action.Builder(null, "거절", open).build())
            .build()
        nm.notify(1, n)
    }
}
