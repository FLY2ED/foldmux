package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.data.SessionState
import io.github.fly2ed.foldmux.tmux.RemoteScript
import io.github.fly2ed.foldmux.tmux.isWaiting
import io.github.fly2ed.foldmux.tmux.parseOverview
import io.github.fly2ed.foldmux.ui.components.ModKey
import io.github.fly2ed.foldmux.ui.screens.ServerForm
import io.github.fly2ed.foldmux.ui.screens.keyAlgo
import io.github.fly2ed.foldmux.ui.screens.keySequence
import io.github.fly2ed.foldmux.ui.screens.shortcutSequence
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OverviewTest {
    private val s = RemoteScript.SEP
    private fun row(vararg f: String) = f.joinToString(s)

    private val sample = listOf(
        row("V", "tmux 3.5a"),
        row("T", "1000"),
        row("S", "web", "995", "1", "900"),
        row("S", "old", "100", "0", "50"),
        row("W", "web", "@3", "0", "1", "80", "24", "a1b2,80x24,0,0{40x24,0,0,5,39x24,41,0,7}", "dev"),
        row("W", "old", "@4", "0", "1", "80", "24", "c3d4,80x24,0,0,9", "zsh"),
        // tmux pane 번호가 1부터 시작해도 화면 순서는 0부터다.
        row("P", "web", "@3", "%7", "2", "0", "node", "/home/u/site"),
        row("P", "web", "@3", "%5", "1", "1", "agent", "/home/u/site"),
        row("P", "old", "@4", "%9", "1", "1", "zsh", "/home/u"),
        row("C", "%5"),
        "Edit index.vue",
        "Do you want to proceed?",
        "",
        row("C", "%7"),
        "  ➜  Local:   http://localhost:3013/",
        row("C", "%9"),
        "u@mac ~ %",
    ).joinToString("\n")

    @Test fun parsesSessionsWindowsAndPanes() {
        val ov = parseOverview(sample, "mac")
        assertEquals("3.5a", ov.version)
        assertEquals(listOf("web", "old"), ov.sessions.map { it.name })
        assertEquals(listOf(995L, 100L), ov.sessions.map { it.activity })
        val web = ov.sessions[0]
        assertEquals("mac/web", web.key)
        assertEquals(SessionState.WaitingApproval, web.state)
        assertEquals(listOf(3013), web.ports)
        val win = web.windows.single()
        assertEquals(3, win.id)
        assertEquals(listOf(5, 7), win.panes.map { it.id })
        assertEquals(listOf(0, 1), win.panes.map { it.index })
        assertEquals("agent", win.panes[0].program)
        assertTrue(win.panes[0].waiting)
        assertEquals(41, win.panes[1].left)
        assertEquals(SessionState.Idle, ov.sessions[1].state)
    }

    @Test fun recentActivityIsWorking() {
        val text = listOf(row("T", "1000"), row("S", "a", "990", "0", "1")).joinToString("\n")
        assertEquals(SessionState.Working, parseOverview(text, "x").sessions.single().state)
    }

    @Test fun waitingOnlyLooksAtLastLines() {
        assertTrue(isWaiting(listOf("Allow once", "")))
        assertFalse(isWaiting(listOf("Do you want to proceed?") + List(20) { "log $it" }))
        assertFalse(isWaiting(listOf("npm run build")))
    }

    @Test fun keySequenceAddsModifiers() {
        assertEquals("\u001b[A", keySequence("\u001b[A", emptySet()))
        assertEquals("\u001b[1;5A", keySequence("\u001b[A", setOf(ModKey.Ctrl)))
        assertEquals("\u001b[1;3D", keySequence("\u001b[D", setOf(ModKey.Alt)))
        assertEquals("\u001b[5;2~", keySequence("\u001b[5~", setOf(ModKey.Shift)))
        assertEquals("\u001b[Z", keySequence("\t", setOf(ModKey.Shift)))
        assertEquals("\u0003", keySequence("c", setOf(ModKey.Ctrl)))
        assertEquals("\u001bx", keySequence("x", setOf(ModKey.Alt)))
        assertEquals("X", keySequence("x", setOf(ModKey.Shift)))
    }

    @Test fun shortcutSequenceReadsNotation() {
        assertEquals("\u0002c", shortcutSequence("^B c"))
        assertEquals("/model\r", shortcutSequence("/model"))
        assertEquals("\u0002%", shortcutSequence("^B %"))
    }

    @Test fun serverFormChecksName() {
        assertTrue(ServerForm.errors("mac", "u", "22").isEmpty())
        assertEquals("mac", ServerForm.nameOf("  ", " mac "))
        assertTrue("name" in ServerForm.errors("mac", "u", "22", name = "a/b"))
        assertTrue("name" in ServerForm.errors("mac", "u", "22", taken = setOf("mac")))
        assertNull(ServerForm.errors("mac", "u", "22", name = "mini", taken = setOf("mac"))["name"])
    }

    @Test fun keyAlgoForHostKeyFile() {
        assertEquals("ed25519", keyAlgo("ssh-ed25519"))
        assertEquals("ecdsa", keyAlgo("ecdsa-sha2-nistp256"))
        assertEquals("rsa", keyAlgo("ssh-rsa"))
    }
}
