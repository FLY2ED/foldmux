package io.github.fly2ed.foldmux.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import io.github.fly2ed.foldmux.ui.components.AppMark
import io.github.fly2ed.foldmux.ui.components.FmText
import io.github.fly2ed.foldmux.ui.components.Lucide
import io.github.fly2ed.foldmux.ui.components.PrimaryButton
import io.github.fly2ed.foldmux.ui.components.SecondaryButton
import io.github.fly2ed.foldmux.ui.theme.Fm

/** S1 첫 실행: 설명 여러 장 없이 버튼 두 개. */
@Composable
/** @param onImport 아직 없는 기능이면 null로 두어 버튼을 숨긴다. */
fun WelcomeScreen(expanded: Boolean, onAddServer: () -> Unit, onImport: (() -> Unit)?) {
    if (expanded) {
        Row(Modifier.fillMaxSize().padding(40.dp), horizontalArrangement = Arrangement.spacedBy(40.dp)) {
            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.Center) { Intro() }
            Column(Modifier.weight(1f).fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp, androidx.compose.ui.Alignment.CenterVertically)) {
                Actions(onAddServer, onImport)
            }
        }
    } else {
        Column(Modifier.fillMaxSize().padding(horizontal = 24.dp, vertical = 20.dp)) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.Center) { Intro() }
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Actions(onAddServer, onImport) }
        }
    }
}

@Composable
private fun Intro() {
    val c = Fm.colors
    AppMark(64.dp)
    Spacer(Modifier.height(24.dp))
    FmText("서버에 연결해\ntmux를 이어서 써요", Fm.type.title, c.text, maxLines = 2)
    Spacer(Modifier.height(10.dp))
    FmText("접으면 pane 하나씩 크게,\n펼치면 분할 그대로 보여요", Fm.type.body, c.muted, maxLines = 2)
}

@Composable
private fun Actions(onAddServer: () -> Unit, onImport: (() -> Unit)?) {
    PrimaryButton("서버 추가", onAddServer, Modifier.fillMaxWidth(), Lucide.Plus)
    if (onImport != null) SecondaryButton("QR로 설정 가져오기", onImport, Modifier.fillMaxWidth(), Lucide.Qr)
}
