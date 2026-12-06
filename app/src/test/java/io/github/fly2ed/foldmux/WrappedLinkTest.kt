package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.ui.components.charIndexAt
import io.github.fly2ed.foldmux.ui.components.colsOf
import io.github.fly2ed.foldmux.ui.components.linkInRows
import io.github.fly2ed.foldmux.ui.components.wordSpan
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class WrappedLinkTest {
    private val cols = 30

    @Test fun joinsIndentedSoftWrap() {
        // 프로그램이 직접 줄을 나누고 다음 줄을 들여쓴 경우. 둘째 줄을 눌러도 같은 주소가 나와야 한다.
        val rows = listOf("  http://100.101.12.34:800", "  0/#/p/foldmux-ui", "")
        val hard = listOf(false, false, false)
        val url = "http://100.101.12.34:8000/#/p/foldmux-ui"
        assertEquals(url, linkInRows(rows, hard, 0, 5, cols))
        assertEquals(url, linkInRows(rows, hard, 1, 4, cols))
    }

    @Test fun joinsTerminalWrap() {
        val rows = listOf("see http://example.com/abcdefg", "hij done")
        assertEquals("http://example.com/abcdefghij", linkInRows(rows, listOf(true, false), 1, 1, cols))
    }

    @Test fun wideCharsCountTwoCells() {
        // 한글은 두 칸을 쓴다. 누른 칸과 글자 번호가 어긋나면 옆 주소가 열린다.
        val row = "한글한글 http://a.io http://b.io"
        assertEquals(32, colsOf(row))
        assertEquals(5, charIndexAt(row, 9))
        assertEquals("http://a.io", linkInRows(listOf(row), listOf(false), 0, 19, 40))
        assertEquals("http://b.io", linkInRows(listOf(row), listOf(false), 0, 21, 40))
        assertNull(linkInRows(listOf(row), listOf(false), 0, 20, 40))
    }

    @Test fun wordSpanFollowsCells() {
        val row = "한글 테스트 abc"
        assertEquals(0 to 3, wordSpan(row, 3))
        assertNull(wordSpan(row, 4))
        // 두 칸 글자의 뒤쪽 칸을 눌러도 같은 낱말이고, 끝 칸은 마지막 글자의 뒤쪽 칸이다.
        assertEquals(5 to 10, wordSpan(row, 6))
        assertEquals(12 to 14, wordSpan(row, 13))
        assertNull(wordSpan(row, 40))
    }

    @Test fun keepsShortLineAlone() {
        // 줄 끝까지 닿지 않은 주소는 다음 줄과 붙이지 않는다.
        val rows = listOf("go http://a.io", "next line")
        assertEquals("http://a.io", linkInRows(rows, listOf(false, false), 0, 5, cols))
    }
}
