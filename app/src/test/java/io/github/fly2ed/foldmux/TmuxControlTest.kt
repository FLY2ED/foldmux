package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.tmux.ControlEvent
import io.github.fly2ed.foldmux.tmux.ControlParser
import io.github.fly2ed.foldmux.tmux.PaneRect
import io.github.fly2ed.foldmux.tmux.parseLayout
import io.github.fly2ed.foldmux.tmux.tmuxQuote
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TmuxControlTest {
    private fun parseAll(text: String): List<ControlEvent> {
        val p = ControlParser()
        return text.split('\n').filter { it.isNotEmpty() }.mapNotNull { p.feed(it.toByteArray()) }
    }

    private fun sample(): String =
        javaClass.classLoader!!.getResource("tmux/control-sample.txt")!!.readText()

    @Test fun extendedOutputCarriesSameBytes() {
        val events = parseAll("%extended-output %12 340 : a\\033[1mb\\015\\012한 : 글\n%output %3 ok")
        val first = events[0] as ControlEvent.Output
        assertEquals(12, first.pane)
        assertArrayEquals("a\u001b[1mb\r\n한 : 글".toByteArray(), first.data)
        val second = events[1] as ControlEvent.Output
        assertEquals(3, second.pane)
        assertArrayEquals("ok".toByteArray(), second.data)
    }

    @Test fun layoutNested() {
        val l = parseLayout("c522,120x30,0,0{60x30,0,0,0,59x30,61,0[59x15,61,0,1,59x14,61,16,2]}")!!
        assertEquals(120, l.cols)
        assertEquals(30, l.rows)
        assertEquals(
            listOf(PaneRect(0, 0, 0, 60, 30), PaneRect(1, 61, 0, 59, 15), PaneRect(2, 61, 16, 59, 14)),
            l.panes,
        )
    }

    @Test fun layoutSinglePane() {
        val l = parseLayout("b25d,80x24,0,0,3")!!
        assertEquals(listOf(PaneRect(3, 0, 0, 80, 24)), l.panes)
    }

    @Test fun layoutBroken() {
        assertNull(parseLayout("c522,120x30,0,0{60x30,0,0,0"))
        assertNull(parseLayout(""))
        assertNull(parseLayout("c522,120x30,0,0,1x"))
    }

    @Test fun realSample() {
        val events = parseAll(sample())
        val replies = events.filterIsInstance<ControlEvent.Reply>()
        assertEquals(listOf(306L, 312L, 313L, 314L, 316L, 321L), replies.map { it.number })
        assertEquals(listOf("@0 1 bash f09b,120x30,0,0{60x30,0,0,0,59x30,61,0,1}"), replies[1].lines)
        assertTrue(replies[2].error)
        assertTrue(!replies[0].fromClient && replies[1].fromClient)
        assertEquals(listOf("can't find window: 0"), replies[2].lines)

        assertTrue(ControlEvent.SessionChanged(0, "demo") in events)
        assertTrue(ControlEvent.WindowRenamed(0, "web") in events)
        assertTrue(ControlEvent.WindowPaneChanged(0, 2) in events)
        assertTrue(ControlEvent.SessionsChanged in events)
        assertEquals(ControlEvent.Exit(null), events.last())

        val layout = events.filterIsInstance<ControlEvent.LayoutChange>().single()
        assertEquals(0, layout.window)
        assertTrue(layout.active)
        assertEquals(3, parseLayout(layout.layout)!!.panes.size)

        val outs = events.filterIsInstance<ControlEvent.Output>()
        assertEquals(setOf(0, 1, 2), outs.map { it.pane }.toSet())
        // OSC 끝(ESC \)의 역슬래시는 \134로 와서 바이트 하나로 풀린다.
        val first = outs.first().data
        assertEquals(0x1b.toByte(), first[0])
        assertEquals('\\'.code.toByte(), first.last())
        assertEquals(0x1b.toByte(), first[first.size - 2])
    }

    @Test fun outputKeepsUtf8AndUnescapes() {
        val line = "%output %12 안녕\\015\\012a\\134b".toByteArray()
        val ev = ControlParser().feed(line) as ControlEvent.Output
        assertEquals(12, ev.pane)
        assertArrayEquals("안녕\r\na\\b".toByteArray(), ev.data)
    }

    @Test fun replyBodyIsNotNotification() {
        // 답 안의 줄이 %로 시작해도 알림으로 보지 않는다.
        val ev = parseAll("%begin 1 5 1\n%output %1 x\n%end 1 5 1\n")
        assertEquals(listOf(ControlEvent.Reply(5, listOf("%output %1 x"), false, true)), ev)
    }

    @Test fun namesWithSpaces() {
        assertEquals(listOf(ControlEvent.WindowRenamed(3, "my app logs")), parseAll("%window-renamed @3 my app logs"))
        assertEquals(listOf(ControlEvent.Exit("server exited")), parseAll("%exit server exited"))
    }

    @Test fun unknownKept() {
        assertEquals(listOf(ControlEvent.Unknown("%subscription-changed x")), parseAll("%subscription-changed x"))
    }

    @Test fun quote() {
        assertEquals("main", tmuxQuote("main"))
        assertEquals("'my session'", tmuxQuote("my session"))
        assertEquals("'it'\\''s'", tmuxQuote("it's"))
        assertEquals("''", tmuxQuote(""))
    }
}
