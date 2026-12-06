package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.theme.Fm

data class StatusTab(val label: String, val waiting: Boolean = false)

/**
 * tmux 상태줄을 대신하는 유리 알약 탭. 줄을 따로 차지하지 않고 터미널 위에 떠 있다.
 * 고른 탭만 흰 바탕이고, 승인을 기다리는 탭에는 노란 점이 붙는다.
 */
@Composable
fun GlassTabs(
    tabs: List<StatusTab>,
    selected: Int,
    onSelect: (Int) -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val c = Fm.colors
    Row(
        modifier.glass().padding(3.dp).horizontalScroll(rememberScrollState()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        tabs.forEachIndexed { i, tab ->
            val isSel = i == selected
            Row(
                Modifier
                    .height(34.dp)
                    .clip(CircleShape)
                    .background(if (isSel) c.accent else Color.Transparent)
                    .semantics { this.selected = isSel }
                    .clickable(role = Role.Tab) { onSelect(i) }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (tab.waiting) {
                    Box(Modifier.size(6.dp).clip(CircleShape).background(c.wait))
                    Spacer(Modifier.width(5.dp))
                }
                FmText(
                    tab.label,
                    Fm.type.mono.copy(fontWeight = if (isSel) FontWeight.Bold else FontWeight.Medium),
                    if (isSel) c.onAccent else c.text.copy(alpha = 0.78f),
                )
            }
        }
        trailing()
    }
}
