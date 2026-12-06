package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.border
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import dev.chrisbanes.haze.ExperimentalHazeApi
import dev.chrisbanes.haze.HazeInput
import dev.chrisbanes.haze.HazeState
import dev.chrisbanes.haze.glass.GlassStyle
import dev.chrisbanes.haze.glass.hazeGlass
import dev.chrisbanes.haze.hazeSource
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 화면마다 하나. 뒤 내용을 모으는 쪽(glassSource)과 흐리게 비추는 쪽(glass)이 같은 상태를 본다. */
val LocalGlass = staticCompositionLocalOf<HazeState?> { null }

/** 떠 있는 바 뒤로 지나가는 내용(목록, 터미널)에 단다. */
@Composable
fun Modifier.glassSource(): Modifier {
    val state = LocalGlass.current ?: return this
    return this.hazeSource(state)
}

/**
 * One UI 8.5식 유리 바탕. 뒤 내용을 흐리고 굴절시킨 뒤 어두운 막을 살짝 얹는다.
 * 둘레는 같은 밝기의 얇은 선 하나로 이어진다.
 */
@OptIn(ExperimentalHazeApi::class)
@Composable
fun Modifier.glass(): Modifier {
    val c = Fm.colors
    // 높이가 바뀌어도 항상 양끝이 반원인 알약.
    val shape = RoundedCornerShape(percent = 50)
    val state = LocalGlass.current ?: return this.clip(shape).background(c.surface2)
    val style = GlassStyle {
        shape(shape)
        backgroundColor(c.surface2.copy(alpha = 0.55f))
        tint(Color.White.copy(alpha = 0.04f))
        // 빛 반사로 생기는 가장자리는 위치마다 밝기가 달라 끊겨 보인다. 반사는 끄고,
        // 둘레 전체에 같은 밝기의 얇은 선 하나를 둘러 유리 가장자리를 만든다.
        specularIntensity(0f)
    }
    return this.hazeGlass(HazeInput.Sources(state), style = style).clip(shape)
        .border(Dp.Hairline, Color.White.copy(alpha = 0.12f), shape)
}

/** 유리 바 안의 주요 동작. 흰 판 대신 한 겹 밝은 유리로 띄운다. */
@Composable
fun GlassAction(text: String, icon: ImageVector?, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Fm.colors
    Row(
        modifier
            .height(40.dp)
            .clip(CircleShape)
            .background(Color.White.copy(alpha = 0.16f))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { FmIcon(icon, c.text, null, 17.dp); Spacer(Modifier.width(7.dp)) }
        FmText(text, Fm.type.bodyStrong, c.text)
    }
}

/** 유리 바 안의 동그란 아이콘 버튼. */
@Composable
fun GlassIconButton(icon: ImageVector, label: String, onClick: () -> Unit, on: Boolean = false) {
    val c = Fm.colors
    Box(
        Modifier
            .size(40.dp)
            .clip(CircleShape)
            .background(if (on) Color.White.copy(alpha = 0.16f) else Color.Transparent)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { FmIcon(icon, c.text, label, 18.dp) }
}
