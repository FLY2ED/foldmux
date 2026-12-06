package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.tmux.LiveSession
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.ModKey
import io.github.fly2ed.foldmux.ui.components.PrimaryButton
import io.github.fly2ed.foldmux.ui.components.SecondaryButton
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 지금 화면이 붙어 있는 tmux 세션. 예시 화면이면 null이라 그림만 보여 준다. */
internal val LocalLive = compositionLocalOf<LiveSession?> { null }

/** 마지막으로 화면을 받은 세션. 끊겨 다시 붙는 동안에도 그 화면을 같은 글꼴·색으로 계속 보여 준다. */
internal val LocalHeldLive = compositionLocalOf<LiveSession?> { null }

/** 예시 화면(화면 모음)인지. 예시일 때만 pane에 미리 적어 둔 글자를 그린다. 실제 세션은 붙기 전까지 비워 둔다. */
internal val LocalExample = compositionLocalOf { false }

/** 자판으로 친 글자에 키 바 보조키를 얹는다. 기본은 그대로 둔다. */
internal val LocalKeyFilter = compositionLocalOf<(String) -> String> { { it } }

/** 터미널을 옆으로 밀었을 때(+1 다음 창, -1 이전 창). 창이 하나면 null. */
internal val LocalWindowSwipe = compositionLocalOf<((Int) -> Unit)?> { null }

/**
 * 키 바 키 하나에 보조키를 얹은 바이트열.
 * 글자는 xterm처럼 Ctrl이면 제어 문자, Alt이면 앞에 ESC를 붙이고, 화살표 같은 키는 `ESC[1;<수>X` 꼴로 바꾼다.
 */
internal fun keySequence(seq: String, mods: Set<ModKey>): String {
    if (mods.isEmpty()) return seq
    val shift = ModKey.Shift in mods
    val alt = ModKey.Alt in mods
    val ctrl = ModKey.Ctrl in mods
    // CSI 한 글자 키(화살표, Home, End)
    if (seq.length == 3 && seq.startsWith("\u001b[") && seq[2] in "ABCDHF") {
        val m = 1 + (if (shift) 1 else 0) + (if (alt) 2 else 0) + (if (ctrl) 4 else 0)
        return "\u001b[1;$m${seq[2]}"
    }
    // CSI 숫자~ 키(PgUp, PgDn, Delete 등)
    Regex("""\u001b\[(\d+)~""").matchEntire(seq)?.let {
        val m = 1 + (if (shift) 1 else 0) + (if (alt) 2 else 0) + (if (ctrl) 4 else 0)
        return "\u001b[${it.groupValues[1]};$m~"
    }
    if (seq == "\t" && shift && !ctrl && !alt) return "\u001b[Z"
    var s = seq
    if (s.length == 1) {
        if (shift) s = s.uppercase()
        if (ctrl) s = ctrlOf(s[0])?.toString() ?: s
    }
    if (alt) s = "\u001b" + s
    return s
}

private fun ctrlOf(ch: Char): Char? = when (ch) {
    in 'a'..'z' -> (ch.code - 'a'.code + 1).toChar()
    in '@'..'_' -> (ch.code and 0x1f).toChar()
    ' ', '2' -> '\u0000'
    '?', '8' -> '\u007f'
    in '3'..'7' -> (ch.code - '3'.code + 0x1b).toChar()
    else -> null
}

/**
 * 단축키 표기를 보낼 바이트열로. `^B c`는 Ctrl+B 다음 c, `/model`처럼 빗금으로 시작하면 글자 그대로 쓰고 Enter를 친다.
 */
internal fun shortcutSequence(key: String): String {
    if (key.startsWith("/")) return key + "\r"
    return key.split(' ').filter { it.isNotEmpty() }.joinToString("") { part ->
        if (part.length == 2 && part[0] == '^') ctrlOf(part[1].lowercaseChar())?.toString() ?: part else part
    }
}

/** 붙지 못했거나 끊겼을 때 터미널 자리 가운데에 보이는 안내. */
@Composable
internal fun LiveNotice(title: String, body: String?, action: String?, onAction: (() -> Unit)?, onBack: () -> Unit, modifier: Modifier = Modifier) {
    val c = Fm.colors
    Column(
        modifier.widthIn(max = 360.dp).clip(RoundedCornerShape(16.dp)).background(c.surface).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        FmText(title, Fm.type.heading, c.text)
        if (body != null) FmText(body, Fm.type.body.copy(textAlign = TextAlign.Center), c.muted, maxLines = 4)
        if (action != null && onAction != null) PrimaryButton(action, onAction)
        SecondaryButton("세션 목록으로", onBack)
    }
}
