package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 손가락이 닿는 최소 크기(48dp). */
val TouchMin = 44.dp

@Composable
fun FmText(text: String, style: TextStyle, color: Color, modifier: Modifier = Modifier, maxLines: Int = 1) {
    BasicText(
        text = text,
        style = style.copy(color = color),
        maxLines = maxLines,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
fun SectionLabel(text: String, trailing: String? = null) {
    Row(Modifier.padding(start = 20.dp, end = 20.dp, top = 20.dp, bottom = 8.dp)) {
        FmText(text, Fm.type.label, Fm.colors.muted, Modifier.weight(1f))
        if (trailing != null) FmText(trailing, Fm.type.label, Fm.colors.muted)
    }
}

@Composable
fun Group(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    Column(
        modifier
            .padding(horizontal = 12.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Fm.colors.surface),
    ) { content() }
}

@Composable
fun ListRow(
    icon: ImageVector,
    title: String,
    subtitle: String? = null,
    monoTitle: Boolean = false,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: @Composable RowScope.() -> Unit = {},
) {
    val c = Fm.colors
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    Column {
        Row(
            Modifier
                .then(
                    if (onClick != null) Modifier.longClickable(onClick, onLongClick?.let { f ->
                        { haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress); f() }
                    }) else Modifier,
                )
                .defaultMinSize(minHeight = 52.dp)
                .padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                Modifier.size(32.dp).clip(RoundedCornerShape(10.dp)).background(c.surface2),
                contentAlignment = Alignment.Center,
            ) { FmIcon(icon, c.text, null, 18.dp) }
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                FmText(title, if (monoTitle) Fm.type.mono else Fm.type.bodyStrong, c.text)
                if (subtitle != null) FmText(subtitle, Fm.type.caption, c.muted)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp), content = trailing)
        }
    }
}

@Composable
fun LiveDot(color: Color, modifier: Modifier = Modifier) {
    Box(
        modifier
            .size(14.dp)
            .clip(CircleShape)
            .background(color.copy(alpha = 0.18f)),
        contentAlignment = Alignment.Center,
    ) { Box(Modifier.size(8.dp).clip(CircleShape).background(color)) }
}

@Composable
fun StateMark(state: SessionState, lastSeen: String) {
    val c = Fm.colors
    when (state) {
        SessionState.WaitingApproval -> Pill("승인 대기", c.wait, c.wait.copy(alpha = 0.16f))
        SessionState.Working -> Row(verticalAlignment = Alignment.CenterVertically) {
            LiveDot(c.accent); Spacer(Modifier.width(6.dp)); FmText("작업 중", Fm.type.caption, c.muted)
        }
        SessionState.Idle -> FmText(lastSeen, Fm.type.caption, c.muted)
    }
}

@Composable
fun Pill(text: String, fg: Color, bg: Color) {
    FmText(
        text, Fm.type.label, fg,
        Modifier.clip(CircleShape).background(bg).padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = Fm.colors
    FmButton(text, onClick, modifier, icon, c.accent, c.onAccent)
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) {
    val c = Fm.colors
    FmButton(text, onClick, modifier, icon, c.surface2, c.text)
}

@Composable
private fun FmButton(text: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector?, bg: Color, fg: Color) {
    Row(
        modifier
            .defaultMinSize(minHeight = 44.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) { FmIcon(icon, fg, null, 18.dp); Spacer(Modifier.width(8.dp)) }
        FmText(text, Fm.type.bodyStrong, fg)
    }
}

@Composable
fun IconButton(icon: ImageVector, contentDescription: String, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Fm.colors
    Box(
        modifier
            .size(TouchMin)
            .clickable(role = Role.Button, onClick = onClick, onClickLabel = contentDescription),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            Modifier.size(34.dp).clip(CircleShape).background(c.surface2),
            contentAlignment = Alignment.Center,
        ) { FmIcon(icon, c.text, contentDescription, 18.dp) }
    }
}

/** 누르기 + 길게 누르기. 길게 누르기가 없으면 보통 누르기와 같다. */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
fun Modifier.longClickable(onClick: () -> Unit, onLongClick: (() -> Unit)?): Modifier =
    if (onLongClick == null) clickable(role = Role.Button, onClick = onClick)
    else combinedClickable(role = Role.Button, onClick = onClick, onLongClick = onLongClick)
