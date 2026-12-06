package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.data.LocalPrefs
import io.github.fly2ed.foldmux.ui.components.FmIcon
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.KeyBar
import io.github.fly2ed.foldmux.ui.components.KeyCap
import io.github.fly2ed.foldmux.ui.components.KeyCatalog
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.ModState
import io.github.fly2ed.foldmux.ui.components.ModifierKeys
import io.github.fly2ed.foldmux.ui.components.SectionLabel
import io.github.fly2ed.foldmux.ui.components.SubScreen
import io.github.fly2ed.foldmux.ui.theme.Fm

/** 접은 화면은 두 줄(14칸), 펼친 화면은 한 줄에 넉넉히. */
private fun maxKeys(unfolded: Boolean) = if (unfolded) 20 else KeyCatalog.FoldedPerRow * 2

/** 키 목록에서 하나를 옮기거나 뺀다. 순수 함수라 테스트한다. */
object KeyEdit {
    fun move(ids: List<String>, index: Int, by: Int): List<String> {
        val to = index + by
        if (index !in ids.indices || to !in ids.indices) return ids
        return ids.toMutableList().apply { add(to, removeAt(index)) }
    }

    fun toggle(ids: List<String>, id: String, max: Int): List<String> = when {
        id in ids -> ids - id
        ids.size >= max -> ids
        else -> ids + id
    }
}

/** S22 키 바 편집. 위에서 지금 키 바를 보고, 아래 목록에서 넣고 뺀다. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyBarEditScreen(unfolded: Boolean, onBack: () -> Unit) {
    val c = Fm.colors
    val p = LocalPrefs.current
    val ids = if (unfolded) p.unfoldedKeys else p.foldedKeys
    val max = maxKeys(unfolded)
    var picked by remember { mutableStateOf<Int?>(null) }
    val set: (List<String>) -> Unit = { p.setKeys(unfolded, it) }

    SubScreen(
        if (unfolded) "펼친 화면 키 바" else "접은 화면 키 바", onBack,
        action = {
            Row(
                Modifier.height(36.dp).clip(CircleShape).background(c.surface2)
                    .clickable(role = Role.Button) { p.resetKeys(unfolded); picked = null }
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                FmIcon(Lucide.Reset, c.text, null, 15.dp)
                Spacer(Modifier.width(6.dp))
                FmText("처음대로", Fm.type.body, c.text)
            }
        },
    ) {
        SectionLabel("지금 키 바", "${ids.size} / $max")
        // 실제 터미널 아래에 붙는 모양 그대로 보여 준다.
        KeyBar(
            KeyCatalog.rows(ids, unfolded), ModifierKeys(), {}, { _, _ -> },
            Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)),
        )

        SectionLabel("순서 바꾸기", "키를 누르고 옮기세요")
        FlowRow(
            Modifier.padding(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(6.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            ids.forEachIndexed { i, id ->
                val key = KeyCatalog.byId(id) ?: return@forEachIndexed
                KeyCap(key.label, if (picked == i) ModState.Locked else ModState.Off, Modifier.widthIn(min = 44.dp)) {
                    picked = if (picked == i) null else i
                }
            }
        }
        picked?.let { i ->
            Row(Modifier.padding(horizontal = 12.dp, vertical = 10.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                EditButton(Lucide.ChevronLeft, "앞으로", i > 0) { set(KeyEdit.move(ids, i, -1)); picked = i - 1 }
                EditButton(Lucide.ChevronRight, "뒤로", i < ids.lastIndex) { set(KeyEdit.move(ids, i, 1)); picked = i + 1 }
                EditButton(Lucide.X, "빼기", true) { set(ids - ids[i]); picked = null }
            }
        }

        KeyCatalog.groups.forEach { (name, keys) ->
            SectionLabel(name)
            FlowRow(
                Modifier.padding(horizontal = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                keys.forEach { key ->
                    val on = key.id in ids
                    KeyCap(key.label, if (on) ModState.Locked else ModState.Off, Modifier.widthIn(min = 44.dp)) {
                        set(KeyEdit.toggle(ids, key.id, max)); picked = null
                    }
                }
            }
        }
        FmText(
            "흰 키가 키 바에 들어 있는 키예요. 누르면 넣고 빼요.",
            Fm.type.caption, c.muted, Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 16.dp),
        )
    }
}

@Composable
private fun EditButton(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, enabled: Boolean, onClick: () -> Unit) {
    val c = Fm.colors
    Row(
        Modifier.height(36.dp).clip(CircleShape).background(c.surface2)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FmIcon(icon, if (enabled) c.text else c.muted, null, 15.dp)
        Spacer(Modifier.width(6.dp))
        FmText(label, Fm.type.body, if (enabled) c.text else c.muted)
    }
}
