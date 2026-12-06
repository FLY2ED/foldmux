package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.theme.Fm

private val green = Color(0xFF5EEA8F)
private val yellow = Color(0xFFF5B83D)
private val blue = Color(0xFF7AA7FF)
private val gray = Color(0xFF6E6E76)

/** 터미널 색을 흉내 낸 자리 표시. 실제 에뮬레이터로 바꾼다. */
@Composable
fun FakeTerminal(lines: List<String>, modifier: Modifier = Modifier, onLink: ((String) -> Unit)? = null) {
    val base = Color(0xFFD4D4D8)
    Column(modifier.padding(horizontal = 12.dp, vertical = 10.dp)) {
        lines.forEach { line ->
            val text = buildAnnotatedString {
                val urlStart = line.indexOf("http")
                when {
                    line.startsWith("$") -> { withStyle(SpanStyle(color = green)) { append("$") }; append(line.drop(1)) }
                    line.startsWith("✔") -> { withStyle(SpanStyle(color = green)) { append("✔") }; append(line.drop(1)) }
                    line.startsWith("●") && line.contains("Bash") -> { withStyle(SpanStyle(color = yellow)) { append("●") }; append(line.drop(1)) }
                    line.startsWith("●") -> { withStyle(SpanStyle(color = blue)) { append("●") }; append(line.drop(1)) }
                    line.trimStart().startsWith("❯") -> withStyle(SpanStyle(color = green)) { append(line) }
                    line.startsWith("~") -> withStyle(SpanStyle(color = gray)) { append(line) }
                    urlStart >= 0 -> {
                        append(line.take(urlStart))
                        withStyle(SpanStyle(color = blue, textDecoration = TextDecoration.Underline)) { append(line.drop(urlStart)) }
                    }
                    else -> append(line)
                }
            }
            val url = line.indexOf("http").takeIf { it >= 0 }?.let { line.drop(it).substringBefore(' ') }
            // 링크 줄은 누르면 설정대로 열고, 길게 누르면 메뉴를 띄운다(지금은 둘 다 메뉴 쪽으로 보낸다).
            val click = if (url != null && onLink != null) Modifier.combinedClickable(onLongClick = { onLink(url) }) { onLink(url) } else Modifier
            BasicText(text, style = Fm.type.terminal.copy(color = base), softWrap = false, modifier = click)
        }
    }
}
