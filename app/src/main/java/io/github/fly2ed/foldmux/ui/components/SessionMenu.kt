package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.Hub
import io.github.fly2ed.foldmux.data.LocalPrefs
import io.github.fly2ed.foldmux.ui.theme.Fm
import kotlinx.coroutines.launch

/** 세션을 길게 누르거나 밀었을 때 여는 메뉴. 어느 화면에서 열어도 앱 맨 위에 한 번만 그린다. */
object SessionMenu {
    var target by mutableStateOf<String?>(null)
        private set
    var startKill by mutableStateOf(false)
        private set

    fun open(key: String, kill: Boolean = false) { startKill = kill; target = key }
    fun close() { target = null }
}

private enum class MenuMode { Main, Rename, Kill }

/** tmux가 세션 이름에 못 쓰게 하는 글자. 쓰면 몰래 `_`로 바뀌어 이름이 달라진다. */
internal fun sessionNameError(name: String, taken: Collection<String>): String? = when {
    name.isBlank() -> "이름을 적어 주세요"
    name.any { it == ':' || it == '.' } -> "이름에 : 와 . 은 쓸 수 없어요"
    name in taken -> "같은 이름의 세션이 이미 있어요"
    else -> null
}

/**
 * @param onRenamed 이름을 바꾼 뒤(예전 키, 새 키). 보던 세션이면 새 키로 옮겨 간다.
 * @param onKilled 세션을 끝낸 뒤. 보던 세션이면 홈으로.
 */
@Composable
fun SessionMenuSheet(onRenamed: (String, String) -> Unit, onKilled: (String) -> Unit) {
    val c = Fm.colors
    val prefs = LocalPrefs.current
    val scope = rememberCoroutineScope()
    val states by Hub.states.collectAsState()
    val open = SessionMenu.target
    // 닫히는 동안에도 내용이 남아 있게 마지막 키를 기억한다.
    var key by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf(MenuMode.Main) }
    var draft by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    LaunchedEffect(open) {
        if (open != null) {
            key = open
            mode = if (SessionMenu.startKill) MenuMode.Kill else MenuMode.Main
            draft = open.substringAfter('/')
            error = null
            busy = false
        }
    }
    val server = key.substringBefore('/')
    val name = key.substringAfter('/')
    val list = prefs.ordered(Hub.sessions(states)) { it.key }
    val index = list.indexOfFirst { it.key == key }

    fun move(by: Int) {
        val to = index + by
        if (index < 0 || to !in list.indices) return
        val keys = list.map { it.key }.toMutableList()
        keys.add(to, keys.removeAt(index))
        prefs.updateSessionOrder(keys)
    }

    FmSheet(
        open != null,
        onDismiss = { if (!busy) SessionMenu.close() },
        title = when (mode) { MenuMode.Main -> name; MenuMode.Rename -> "이름 바꾸기"; MenuMode.Kill -> "세션 끝내기" },
    ) {
        when (mode) {
            MenuMode.Main -> {
                MenuRow(Lucide.Pen, "이름 바꾸기") { mode = MenuMode.Rename }
                MenuRow(Lucide.ArrowUp, "위로 옮기기", enabled = index > 0) { move(-1) }
                MenuRow(Lucide.ArrowDown, "아래로 옮기기", enabled = index in 0 until list.lastIndex) { move(1) }
                MenuRow(Lucide.Trash, "세션 끝내기", tint = c.error) { mode = MenuMode.Kill }
            }
            MenuMode.Rename -> {
                val taken = list.filter { it.server == server && it.key != key }.map { it.name }
                FmField(
                    "새 이름", draft, { draft = it; error = null },
                    mono = true, autoFocus = true, error = error,
                )
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("취소", { mode = MenuMode.Main }, Modifier.weight(1f))
                    PrimaryButton(if (busy) "바꾸는 중" else "바꾸기", {
                        val n = draft.trim()
                        if (busy) return@PrimaryButton
                        if (n == name) { SessionMenu.close(); return@PrimaryButton }
                        error = sessionNameError(n, taken)
                        if (error != null) return@PrimaryButton
                        busy = true
                        scope.launch {
                            val err = Hub.renameSession(key, n)
                            busy = false
                            if (err != null) error = err
                            else {
                                val newKey = "$server/$n"
                                prefs.renameInOrder(key, newKey)
                                SessionMenu.close()
                                onRenamed(key, newKey)
                            }
                        }
                    }, Modifier.weight(1f))
                }
            }
            MenuMode.Kill -> {
                FmText(
                    "‘$name’ 세션을 끝낼까요? 안에서 돌던 프로그램도 함께 꺼져요.",
                    Fm.type.body, c.text, Modifier.padding(horizontal = 20.dp, vertical = 8.dp),
                )
                if (error != null) FmText(error!!, Fm.type.caption, c.error, Modifier.padding(horizontal = 20.dp))
                Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 8.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SecondaryButton("취소", { if (SessionMenu.startKill) SessionMenu.close() else mode = MenuMode.Main }, Modifier.weight(1f))
                    DangerButton(if (busy) "끝내는 중" else "끝내기", Modifier.weight(1f)) {
                        if (busy) return@DangerButton
                        busy = true
                        scope.launch {
                            val err = Hub.killSession(key)
                            busy = false
                            if (err != null) error = err
                            else { SessionMenu.close(); onKilled(key) }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MenuRow(icon: ImageVector, text: String, enabled: Boolean = true, tint: Color = Fm.colors.text, onClick: () -> Unit) {
    val color = if (enabled) tint else Fm.colors.muted.copy(alpha = 0.5f)
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 52.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(icon, color, null, 20.dp)
        Spacer(Modifier.width(14.dp))
        FmText(text, Fm.type.body, color)
    }
}

@Composable
private fun DangerButton(text: String, modifier: Modifier, onClick: () -> Unit) {
    val c = Fm.colors
    Row(
        modifier
            .heightIn(min = 44.dp)
            .clip(RoundedCornerShape(percent = 50))
            .background(c.error)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) { FmText(text, Fm.type.bodyStrong, Color.White) }
}
