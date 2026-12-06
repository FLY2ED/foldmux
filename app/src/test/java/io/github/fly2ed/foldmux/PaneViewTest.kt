package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.data.Pane
import io.github.fly2ed.foldmux.ui.components.PaneFrac
import io.github.fly2ed.foldmux.ui.components.dividerRange
import io.github.fly2ed.foldmux.ui.components.paneFraction
import org.junit.Assert.assertEquals
import org.junit.Test

class PaneViewTest {
    private fun pane(l: Int, t: Int, w: Int, h: Int) = Pane(0, "p", "zsh", emptyList(), left = l, top = t, width = w, height = h)

    @Test fun borderCellGoesToLeftPane() {
        // 161칸 창을 100 | 경계 | 60으로 나눈 모양
        assertEquals(PaneFrac(0f, 0f, 101f / 161, 26f / 56), paneFraction(pane(0, 0, 100, 25), 161, 56))
        assertEquals(PaneFrac(101f / 161, 0f, 1f, 26f / 56), paneFraction(pane(101, 0, 60, 25), 161, 56))
        assertEquals(PaneFrac(0f, 26f / 56, 1f, 1f), paneFraction(pane(0, 26, 161, 30), 161, 56))
    }

    @Test fun dividerStopsAtMinimumOnBothSides() {
        // 100 | 60 나란히, 최소 10칸: 왼쪽은 90칸까지 줄이고, 오른쪽은 50칸까지 줄일 수 있다.
        val l = pane(0, 0, 100, 25)
        val r = pane(101, 0, 60, 25)
        assertEquals(-90..50, dividerRange(l, listOf(l, r), true, 10))
        // 위아래: 25줄 / 30줄, 최소 3줄
        val top = pane(0, 0, 161, 25)
        val bottom = pane(0, 26, 161, 30)
        assertEquals(-22..27, dividerRange(top, listOf(top, bottom), false, 3))
    }

    @Test fun alreadyThinPaneOnlyGrows() {
        val l = pane(0, 0, 4, 25)
        val r = pane(5, 0, 156, 25)
        assertEquals(0..146, dividerRange(l, listOf(l, r), true, 10))
        // 건너편이 이미 얇으면 그쪽으로는 못 민다.
        val wide = pane(0, 0, 156, 25)
        val thin = pane(157, 0, 4, 25)
        assertEquals(-146..0, dividerRange(wide, listOf(wide, thin), true, 10))
    }

    @Test fun unknownLayoutFillsWindow() {
        assertEquals(PaneFrac(0f, 0f, 1f, 1f), paneFraction(pane(0, 0, 0, 0), 0, 0))
    }
}
