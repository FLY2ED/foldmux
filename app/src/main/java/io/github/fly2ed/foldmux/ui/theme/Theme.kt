package io.github.fly2ed.foldmux.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import io.github.fly2ed.foldmux.R
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp

/** 화면 색. 배경은 OLED용 진짜 검정, 강조는 한 곳(tmux 상태줄)에만 쓴다. */
@Immutable
data class FmColors(
    val bg: Color = Color(0xFF000000),
    val surface: Color = Color(0xFF111113),
    val surface2: Color = Color(0xFF1C1C1F),
    /** 선택된 칸. 테두리 대신 배경 단계로 구분한다: bg < surface < surface2 < surface3. */
    val surface3: Color = Color(0xFF2C2C31),
    /** 입력이 가는 pane 안. 검정(bg)보다 한 끗 밝고 surface보다는 어둡다. */
    val paneActive: Color = Color(0xFF09090B),
    val line: Color = Color(0xFF26262A),
    /** 승인 대기 칸의 배경. */
    val waitSurface: Color = Color(0xFF241B08),
    /** 한 번 눌러 걸린 보조키. */
    val armed: Color = Color(0xFF55555C),
    val text: Color = Color(0xFFF4F4F5),
    val muted: Color = Color(0xFF8E8E96),
    val accent: Color = Color(0xFFF4F4F5),
    val onAccent: Color = Color(0xFF000000),
    val wait: Color = Color(0xFFF5B83D),
    val error: Color = Color(0xFFF06A6A),
)

/** 한글·영문 본문 글꼴. 터미널 글자는 고정폭(mono)을 따로 쓴다. */
val Pretendard = FontFamily(
    Font(R.font.pretendard_regular, FontWeight.Normal),
    Font(R.font.pretendard_medium, FontWeight.Medium),
    Font(R.font.pretendard_semibold, FontWeight.SemiBold),
    Font(R.font.pretendard_bold, FontWeight.Bold),
)

@Immutable
data class FmType(
    /** One UI처럼 화면 위쪽을 넉넉히 쓰는 큰 제목. */
    val largeTitle: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.6).sp),
    val title: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp),
    val heading: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 16.sp, fontWeight = FontWeight.SemiBold),
    val body: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 14.sp),
    val bodyStrong: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 14.sp, fontWeight = FontWeight.SemiBold),
    val caption: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 12.sp),
    val label: TextStyle = TextStyle(fontFamily = Pretendard, fontSize = 12.sp, fontWeight = FontWeight.Medium),
    /** 세션·pane 이름, 포트, 명령처럼 터미널 식별자에만 쓴다. */
    val mono: TextStyle = TextStyle(fontSize = 13.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium),
    val terminal: TextStyle = TextStyle(fontSize = 12.sp, lineHeight = 18.sp, fontFamily = FontFamily.Monospace),
)

val LocalFmColors = staticCompositionLocalOf { FmColors() }
val LocalFmType = staticCompositionLocalOf { FmType() }

object Fm {
    val colors: FmColors @Composable get() = LocalFmColors.current
    val type: FmType @Composable get() = LocalFmType.current
}

@Composable
fun FmTheme(terminalSize: Int = 12, content: @Composable () -> Unit) {
    val base = FmType()
    CompositionLocalProvider(
        LocalFmColors provides FmColors(),
        LocalFmType provides base.copy(
            terminal = base.terminal.copy(fontSize = terminalSize.sp, lineHeight = (terminalSize * 1.5f).sp),
        ),
        content = content,
    )
}
