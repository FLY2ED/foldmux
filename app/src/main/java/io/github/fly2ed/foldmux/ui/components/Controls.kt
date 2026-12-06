package io.github.fly2ed.foldmux.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 설정 같은 하위 화면 틀. 뒤로 + 제목 한 줄, 펼친 화면에서는 가운데 좁은 칸으로. */
/**
 * 펼친 화면에서 사이드바 옆 둥근 판 안에 그려지는지. 판 안에서는 내용을 가운데로 모으지 않고
 * 왼쪽에 붙여 위·옆 여백이 같게 한다.
 */
val LocalOnBoard = staticCompositionLocalOf { false }

@Composable
fun SubScreen(
    title: String,
    onBack: () -> Unit,
    action: @Composable () -> Unit = {},
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Fm.colors
    val onBoard = LocalOnBoard.current
    Box(Modifier.fillMaxSize(), contentAlignment = if (onBoard) Alignment.TopStart else Alignment.TopCenter) {
        // 판 안에서는 오른쪽 끝까지 채운다. 접은 화면·큰 단독 화면만 읽기 좋은 폭으로 줄인다.
        Column(Modifier.then(if (onBoard) Modifier else Modifier.widthIn(max = 680.dp)).fillMaxSize()) {
            // 판 안: 뒤로 아이콘이 위·왼쪽 가장자리에서 같은 거리(14dp)에 오도록 위를 4dp 내린다.
            Row(
                Modifier.fillMaxWidth().padding(start = 4.dp, end = 8.dp, top = if (onBoard) 4.dp else 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(Lucide.Back, "뒤로", onBack)
                FmText(title, Fm.type.heading, c.text, Modifier.weight(1f).padding(start = 4.dp))
                action()
            }
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 24.dp),
                content = content,
            )
        }
    }
}

/** 켜고 끄는 스위치. 줄 전체를 눌러도 바뀐다. */
@Composable
fun SwitchRow(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String, subtitle: String? = null, checked: Boolean, onChange: (Boolean) -> Unit) {
    Box(
        Modifier.clickable(role = Role.Switch) { onChange(!checked) }
            .semantics { stateDescription = if (checked) "켜짐" else "꺼짐" },
    ) {
        ListRow(icon, title, subtitle) { FmSwitch(checked) }
    }
}

@Composable
fun FmSwitch(checked: Boolean) {
    val c = Fm.colors
    val track by animateColorAsState(if (checked) c.accent else c.surface3, label = "track")
    val thumbColor by animateColorAsState(if (checked) c.onAccent else c.muted, label = "thumb")
    val x by animateDpAsState(if (checked) 20.dp else 0.dp, label = "x")
    Box(Modifier.width(44.dp).height(24.dp).clip(CircleShape).background(track).padding(3.dp)) {
        Box(Modifier.offset(x = x).size(18.dp).clip(CircleShape).background(thumbColor))
    }
}

/** 여러 값 중 하나. 고른 알약이 옆으로 미끄러져 옮겨 간다. */
@Composable
fun Segmented(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Fm.colors
    BoxWithConstraints(modifier.clip(CircleShape).background(c.surface2).padding(3.dp)) {
        val w = maxWidth / options.size.coerceAtLeast(1)
        val x by animateDpAsState(w * selected.coerceAtLeast(0), spring(dampingRatio = 0.82f, stiffness = 500f), label = "seg")
        if (selected >= 0) Box(Modifier.offset(x = x).width(w).height(34.dp).clip(CircleShape).background(c.surface3))
        Row(Modifier.fillMaxWidth()) {
            options.forEachIndexed { i, label ->
                val on = i == selected
                val fg by animateColorAsState(if (on) c.text else c.muted, label = "segText")
                Box(
                    Modifier
                        .weight(1f)
                        .height(34.dp)
                        .clip(CircleShape)
                        .clickable(role = Role.RadioButton) { onSelect(i) }
                        .semantics { contentDescription = label; stateDescription = if (on) "선택됨" else "" },
                    contentAlignment = Alignment.Center,
                ) { FmText(label, Fm.type.bodyStrong, fg) }
            }
        }
    }
}

/** - 값 + 로 숫자 고르기. */
@Composable
fun Stepper(value: String, onMinus: () -> Unit, onPlus: () -> Unit) {
    val c = Fm.colors
    Row(Modifier.clip(CircleShape).background(c.surface2), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(34.dp).clickable(role = Role.Button, onClickLabel = "작게", onClick = onMinus), contentAlignment = Alignment.Center) {
            FmText("−", Fm.type.bodyStrong, c.text)
        }
        FmText(value, Fm.type.mono, c.text, Modifier.padding(horizontal = 4.dp))
        Box(Modifier.size(34.dp).clickable(role = Role.Button, onClickLabel = "크게", onClick = onPlus), contentAlignment = Alignment.Center) {
            FmText("+", Fm.type.bodyStrong, c.text)
        }
    }
}
