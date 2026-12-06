package io.github.fly2ed.foldmux.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.theme.Fm

sealed interface BarKey {
    val id: String
    val label: String
    data class Mod(override val id: String, val key: ModKey, override val label: String) : BarKey
    data class Send(override val id: String, override val label: String, val seq: String) : BarKey
}

/** 키 바에 넣을 수 있는 키 전체. 설정의 키 바 편집에서 고른다. */
object KeyCatalog {
    private fun s(id: String, label: String, seq: String) = BarKey.Send(id, label, seq)
    private fun ch(c: String) = BarKey.Send(c, c, c)

    val groups: List<Pair<String, List<BarKey>>> = listOf(
        "보조키" to listOf(
            BarKey.Mod("shift", ModKey.Shift, "⇧"),
            BarKey.Mod("ctrl", ModKey.Ctrl, "ctrl"),
            BarKey.Mod("alt", ModKey.Alt, "alt"),
        ),
        "이동" to listOf(
            s("esc", "esc", "\u001b"), s("tab", "tab", "\t"), s("stab", "⇧tab", "\u001b[Z"),
            s("left", "←", "\u001b[D"), s("up", "↑", "\u001b[A"), s("down", "↓", "\u001b[B"), s("right", "→", "\u001b[C"),
            s("home", "home", "\u001b[H"), s("end", "end", "\u001b[F"),
            s("pgup", "pgup", "\u001b[5~"), s("pgdn", "pgdn", "\u001b[6~"),
            s("ins", "ins", "\u001b[2~"), s("del", "del", "\u001b[3~"),
        ),
        "자주 쓰는 조합" to listOf(
            s("ctrlc", "^C", "\u0003"), s("ctrld", "^D", "\u0004"), s("ctrlz", "^Z", "\u001a"),
            s("ctrll", "^L", "\u000c"), s("ctrlr", "^R", "\u0012"), s("prefix", "^B", "\u0002"),
        ),
        "기호" to listOf("/", "|", "~", "-", "_", ":", ";", "`", "'", "\"", "[", "]", "{", "}", "<", ">", "$", "*", "&", "\\").map(::ch),
        "F 키" to (1..12).map { n ->
            val seq = when (n) {
                1 -> "\u001bOP"; 2 -> "\u001bOQ"; 3 -> "\u001bOR"; 4 -> "\u001bOS"
                5 -> "\u001b[15~"; 6 -> "\u001b[17~"; 7 -> "\u001b[18~"; 8 -> "\u001b[19~"
                9 -> "\u001b[20~"; 10 -> "\u001b[21~"; 11 -> "\u001b[23~"; else -> "\u001b[24~"
            }
            s("f$n", "F$n", seq)
        },
    )

    private val all = groups.flatMap { it.second }.associateBy { it.id }
    fun byId(id: String): BarKey? = all[id]

    /** 접은 화면: 7칸 두 줄. */
    val defaultFolded = listOf("esc", "shift", "ctrl", "alt", "tab", "up", "/", "|", "~", "-", "left", "down", "right", "home")

    /** 펼친 화면: 한 줄. */
    val defaultUnfolded = listOf("esc", "shift", "ctrl", "alt", "tab", "left", "up", "down", "right", "home", "end", "pgup", "pgdn", "/")

    /** 접은 화면은 7칸씩 줄을 나눈다. 펼친 화면은 한 줄. */
    fun rows(ids: List<String>, unfolded: Boolean): List<List<BarKey>> {
        val keys = ids.mapNotNull(::byId)
        return if (unfolded) listOf(keys) else keys.chunked(FoldedPerRow)
    }

    const val FoldedPerRow = 7
}

/** 키 하나 높이. 터미널 칸을 덜 먹게 작게. */
private val KeyHeight = 34.dp

/** 키보드 바로 위에 붙는 키 바. 배경 한 겹 위에 알약 키를 촘촘히 놓는다. */
@Composable
fun KeyBar(
    rows: List<List<BarKey>>,
    mods: ModifierKeys,
    onMods: (ModifierKeys) -> Unit,
    onSend: (BarKey.Send, Set<ModKey>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val c = Fm.colors
    Column(
        modifier.fillMaxWidth().background(c.surface).padding(horizontal = 4.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        rows.forEach { row ->
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                row.forEach { key ->
                    val state = (key as? BarKey.Mod)?.let { mods.stateOf(it.key) } ?: ModState.Off
                    KeyCap(
                        key.label, state, Modifier.weight(1f),
                        onClick = {
                            when (key) {
                                is BarKey.Mod -> onMods(mods.tap(key.key))
                                is BarKey.Send -> {
                                    onSend(key, mods.active)
                                    onMods(mods.afterKeySent())
                                }
                            }
                        },
                    )
                }
            }
        }
    }
}

/** 키 바와 편집 화면이 함께 쓰는 키 모양. */
@Composable
fun KeyCap(label: String, state: ModState = ModState.Off, modifier: Modifier = Modifier, onClick: () -> Unit) {
    val c = Fm.colors
    Box(
        modifier
            .widthIn(min = 32.dp)
            .height(KeyHeight)
            .clip(RoundedCornerShape(percent = 50))
            .background(
                when (state) {
                    ModState.Locked -> c.accent
                    ModState.Armed -> c.armed
                    ModState.Off -> c.surface2
                },
            )
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) { FmText(label, Fm.type.mono, if (state == ModState.Locked) c.onAccent else c.text) }
}
