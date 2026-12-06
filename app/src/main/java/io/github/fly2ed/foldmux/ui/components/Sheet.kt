package io.github.fly2ed.foldmux.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.theme.Fm

/**
 * 아래에서 올라오는 시트. 펼친 화면에서는 가운데 좁게.
 * 루트가 imePadding을 하므로 키보드가 올라오면 시트도 그 위로 올라간다.
 */
@Composable
fun FmSheet(
    visible: Boolean,
    onDismiss: () -> Unit,
    title: String? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    val c = Fm.colors
    val state = remember { MutableTransitionState(false) }
    state.targetState = visible
    if (!state.currentState && !state.targetState && state.isIdle) return
    BackHandler(enabled = visible, onBack = onDismiss)
    Box(Modifier.fillMaxSize()) {
        AnimatedVisibility(state, enter = fadeIn(tween(180)), exit = fadeOut(tween(160))) {
            Box(
                Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f))
                    .clickable(remember { MutableInteractionSource() }, indication = null, onClick = onDismiss),
            )
        }
        AnimatedVisibility(
            state,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = slideInVertically(tween(260)) { it } + fadeIn(tween(200)),
            exit = slideOutVertically(tween(200)) { it } + fadeOut(tween(160)),
        ) {
            Column(
                Modifier
                    .widthIn(max = 600.dp)
                    .fillMaxWidth()
                    .heightIn(max = 640.dp)
                    .clip(RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .background(c.surface)
                    // 시트 안을 눌러도 뒤로 넘어가지 않게.
                    .clickable(remember { MutableInteractionSource() }, indication = null) {}
                    .navigationBarsPadding(),
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 8.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.width(36.dp).height(4.dp).clip(CircleShape).background(c.surface3))
                }
                if (title != null) {
                    Row(Modifier.fillMaxWidth().padding(start = 20.dp, end = 8.dp, top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        FmText(title, Fm.type.heading, c.text, Modifier.weight(1f))
                        IconButton(Lucide.X, "닫기", onDismiss)
                    }
                }
                Column(Modifier.verticalScroll(rememberScrollState()).padding(bottom = 12.dp), content = content)
            }
        }
    }
}

/** 한 줄 입력 칸. 틀리면 칸 바로 아래에 이유를 쓴다. */
@Composable
fun FmField(
    label: String?,
    value: String,
    onChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    placeholder: String = "",
    error: String? = null,
    help: String? = null,
    mono: Boolean = false,
    password: Boolean = false,
    singleLine: Boolean = true,
    keyboardType: KeyboardType = KeyboardType.Text,
    autoFocus: Boolean = false,
) {
    val c = Fm.colors
    val focus = remember { FocusRequester() }
    if (autoFocus) LaunchedEffect(Unit) { focus.requestFocus() }
    val style = (if (mono) Fm.type.mono else Fm.type.body).copy(color = c.text)
    Column(modifier.padding(horizontal = 12.dp, vertical = 5.dp)) {
        if (label != null) FmText(label, Fm.type.label, c.muted, Modifier.padding(start = 8.dp, bottom = 6.dp))
        BasicTextField(
            value, onChange,
            singleLine = singleLine,
            textStyle = style,
            cursorBrush = SolidColor(c.text),
            keyboardOptions = KeyboardOptions(keyboardType = if (password) KeyboardType.Password else keyboardType, autoCorrectEnabled = false),
            visualTransformation = if (password) PasswordVisualTransformation() else VisualTransformation.None,
            modifier = Modifier.fillMaxWidth().focusRequester(focus),
            decorationBox = { inner ->
                Box(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(min = 46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(if (error != null) c.error.copy(alpha = 0.10f) else c.surface2)
                        .padding(horizontal = 14.dp, vertical = 12.dp),
                    contentAlignment = Alignment.CenterStart,
                ) {
                    if (value.isEmpty()) FmText(placeholder, style, c.muted)
                    inner()
                }
            },
        )
        when {
            error != null -> Row(Modifier.padding(start = 8.dp, top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                FmIcon(Lucide.AlertCircle, c.error, null, 13.dp)
                Spacer(Modifier.width(5.dp))
                FmText(error, Fm.type.caption, c.error)
            }
            help != null -> FmText(help, Fm.type.caption, c.muted, Modifier.padding(start = 8.dp, top = 6.dp), maxLines = 2)
        }
    }
}

/** 작은 알약 버튼. 시트 안의 보조 동작. */
@Composable
fun ChipButton(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector? = null, on: Boolean = false, onClick: () -> Unit) {
    val c = Fm.colors
    Row(
        Modifier.height(36.dp).clip(CircleShape).background(if (on) c.accent else c.surface2)
            .clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) { FmIcon(icon, if (on) c.onAccent else c.text, null, 15.dp); Spacer(Modifier.width(6.dp)) }
        FmText(text, Fm.type.body, if (on) c.onAccent else c.text)
    }
}

/** 동그란 아이콘 자리. 오류·안내 화면 맨 위. */
@Composable
fun IconBadge(icon: androidx.compose.ui.graphics.vector.ImageVector, tint: Color, size: androidx.compose.ui.unit.Dp = 56.dp) {
    Box(Modifier.size(size).clip(CircleShape).background(tint.copy(alpha = 0.14f)), contentAlignment = Alignment.Center) {
        FmIcon(icon, tint, null, size * 0.45f)
    }
}
