package io.github.fly2ed.foldmux.ui.components

import android.content.res.AssetManager
import android.graphics.Typeface
import android.graphics.fonts.Font
import android.graphics.fonts.FontFamily

/** 터미널 글꼴 고르기. JetBrains Mono는 remux(Ghostty 기본값)와 같은 글꼴이다. */
enum class TermFont(val label: String, val asset: String) {
    JetBrains("JetBrains Mono", "fonts/JetBrainsMono-Regular.ttf"),
    D2Coding("D2Coding", "fonts/D2Coding-subset.ttf"),
    ;

    companion object {
        fun of(name: String?) = entries.firstOrNull { it.name == name } ?: JetBrains
    }
}

/**
 * 터미널 글꼴. 영문은 고른 글꼴, 한글은 JetBrains Mono면 시스템 한글 글꼴(remux와 같음), D2Coding이면 D2Coding 한글.
 * 한글 폭이 두 칸보다 좁아도 [CellRenderer]가 늘리지 않고 두 칸 가운데에 그린다.
 * 없는 라틴 확장 글자는 DejaVu Sans Mono, ⏵ 같은 기호는 Noto 기호 글꼴 일부, 나머지는 시스템 글꼴에서 찾는다.
 */
object TerminalFont {
    @Volatile var typeface: Typeface = Typeface.MONOSPACE
        private set
    @Volatile var current: TermFont = TermFont.JetBrains
        private set

    fun load(assets: AssetManager, font: TermFont) {
        current = font
        typeface = runCatching {
            fun family(path: String) = FontFamily.Builder(Font.Builder(assets, path).build()).build()
            Typeface.CustomFallbackBuilder(family(font.asset))
                .addCustomFallback(family("fonts/DejaVuSansMono.ttf"))
                .addCustomFallback(family("fonts/NotoSansSymbols2-subset.ttf"))
                .addCustomFallback(family("fonts/NotoSansMath-subset.ttf"))
                .setSystemFallback("monospace")
                .build()
        }.getOrDefault(Typeface.MONOSPACE)
        resetMetrics()
    }
}
