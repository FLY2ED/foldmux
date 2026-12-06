package io.github.fly2ed.foldmux

import io.github.fly2ed.foldmux.tmux.LiveSession
import io.github.fly2ed.foldmux.tmux.LiveStatus
import io.github.fly2ed.foldmux.tmux.RemoteScript
import io.github.fly2ed.foldmux.tmux.TmuxControl
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import java.io.File

/**
 * 이 컴퓨터의 tmux를 control mode로 띄워 실제로 주고받는다. tmux가 없으면 건너뛴다.
 * 소켓 이름을 따로 써서(-L) 평소 쓰는 tmux 세션은 건드리지 않는다.
 */
class LiveSessionTest {
    private val socket = "fmx-unit-${ProcessHandle.current().pid()}"
    private var process: Process? = null

    private fun tmuxAvailable() = runCatching { ProcessBuilder("tmux", "-V").start().waitFor() == 0 }.getOrDefault(false)

    @Before fun check() = assumeTrue(tmuxAvailable())

    @After fun cleanup() {
        process?.destroy()
        ProcessBuilder("tmux", "-L", socket, "kill-server").redirectErrorStream(true).start().waitFor()
    }

    private fun startSession(): LiveSession {
        val pb = ProcessBuilder("tmux", "-L", socket, "-f", "/dev/null", "-u", "-C", "new-session", "-A", "-s", "t", "-x", "80", "-y", "24")
        pb.environment()["TERM"] = "xterm-256color"
        pb.redirectErrorStream(true)
        val p = pb.start().also { process = it }
        return LiveSession(p.inputStream, p.outputStream) { p.destroy() }.also { it.start() }
    }

    private fun waitFor(timeoutMs: Long = 8000, what: () -> Boolean) {
        val until = System.currentTimeMillis() + timeoutMs
        while (!what()) {
            if (System.currentTimeMillis() > until) throw AssertionError("시간 안에 안 됨")
            Thread.sleep(30)
        }
    }

    private fun screenText(s: LiveSession, pane: Int): String {
        val p = s.pane(pane)!!
        return synchronized(p.lock) { p.emulator.screen.getTranscriptText() }
    }

    @Test fun attachesAndShowsTypedOutput() = runBlocking {
        val s = startSession()
        waitFor { s.status.value == LiveStatus.Live && s.windows.value.isNotEmpty() }
        assertEquals("t", s.sessionName)
        val pane = s.windows.value.first().panes.first().id
        waitFor { s.pane(pane)?.ready == true }
        s.sendBytes(pane, "echo fold\$((40+2))mux 한글\r".toByteArray())
        waitFor { "fold42mux 한글" in screenText(s, pane) }
    }

    @Test fun splitCreatesSecondPaneAndHydratesIt() = runBlocking {
        val s = startSession()
        waitFor { s.windows.value.isNotEmpty() }
        val first = s.windows.value.first().panes.first().id
        waitFor { s.pane(first)?.ready == true }
        s.sendBytes(first, "echo before-split\r".toByteArray())
        waitFor { "before-split" in screenText(s, first) }
        s.split(first, sideBySide = true)
        waitFor { s.windows.value.first().panes.size == 2 }
        val win = s.windows.value.first()
        assertEquals(80, win.cols)
        val widths = win.panes.map { it.width }
        assertEquals(79, widths.sum())
        // 나뉜 뒤 원래 pane은 폭이 줄어 화면을 다시 받는다. 예전 글이 남아 있어야 한다.
        waitFor { s.pane(first)?.ready == true && s.pane(first)!!.cols == win.panes.first { it.id == first }.width }
        waitFor { "before-split" in screenText(s, first) }
    }

    @Test fun zoomFillsWindowAndKeepsPaneNumber() = runBlocking {
        val s = startSession()
        waitFor { s.windows.value.isNotEmpty() }
        val first = s.windows.value.first().panes.first().id
        s.split(first, sideBySide = true)
        waitFor { s.windows.value.first().panes.size == 2 }
        val second = s.windows.value.first().panes.first { it.id != first }
        s.toggleZoom(second.id)
        // 확대하면 그 pane 하나만 남고 창 전체 크기가 되며, 자리 번호는 그대로다.
        waitFor { s.windows.value.first().zoomed }
        val win = s.windows.value.first()
        assertEquals(listOf(second.id), win.panes.map { it.id })
        assertEquals(second.index, win.panes.first().index)
        assertEquals(win.cols, win.panes.first().width)
        waitFor { s.pane(second.id)?.cols == win.cols }
        s.toggleZoom(second.id)
        waitFor { !s.windows.value.first().zoomed && s.windows.value.first().panes.size == 2 }
    }

    @Test fun commandRepliesMatchInOrder() = runBlocking {
        val s = startSession()
        waitFor { s.status.value == LiveStatus.Live }
        withTimeout(5000) {
            val a = s.control.command("display-message -p ${TmuxControl.dq("a-#{session_name}")}")
            val b = s.control.command("display-message -p bee")
            val bad = s.control.command("no-such-command")
            assertEquals(listOf("a-t"), a.await().lines)
            assertEquals(listOf("bee"), b.await().lines)
            assertTrue(bad.await().error)
        }
    }

    @Test fun resizeReportsClientSize() = runBlocking {
        val s = startSession()
        waitFor { s.windows.value.isNotEmpty() }
        s.resize(100, 30)
        waitFor { s.windows.value.first().cols == 100 && s.windows.value.first().rows == 30 }
    }

    @Test fun remoteScriptRunsThroughShell() {
        val dir = File(System.getProperty("java.io.tmpdir"))
        // 이름에 따옴표·공백·한글이 있어도 그대로 전달되는지 /bin/sh로 바로 확인한다.
        val cmd = RemoteScript.wrap("""printf "%s|%s" "${'$'}1" "${'$'}2"""", "sh", listOf("it's a \"name\"", "한글 \$HOME"))
        val p = ProcessBuilder("/bin/sh", "-c", cmd).directory(dir).start()
        val out = p.inputStream.readBytes().toString(Charsets.UTF_8)
        assertEquals(0, p.waitFor())
        assertEquals("it's a \"name\"|한글 \$HOME", out)

        val missing = ProcessBuilder("/bin/sh", "-c", RemoteScript.run("no-such-tmux-xyz", "-V")).start()
        assertEquals(RemoteScript.NOT_FOUND, missing.waitFor())
    }

    @Test fun attachScriptLeavesLiveClientsAlone() {
        // 가짜 tmux: 받은 인자를 적어 두고, list-clients에는 살아 있는 control 클라이언트(이 JVM)와 없는 pid를 낸다.
        val dir = kotlin.io.path.createTempDirectory("fm-attach").toFile()
        val log = File(dir, "log")
        val fake = File(dir, "tmux")
        val me = ProcessHandle.current().pid()
        fake.writeText(
            "#!/bin/sh\necho \"$*\" >> ${log.path}\n" +
                "case \"$*\" in *list-clients*) printf \"1 $me client-alive\\n0 1 /dev/pts/1\\n1 99999999 client-gone\\n\" ;; esac\n",
        )
        fake.setExecutable(true)
        val p = ProcessBuilder("/bin/sh", "-c", RemoteScript.attach(fake.path, "dev", 80, 24)).start()
        assertEquals(0, p.waitFor())
        val calls = log.readLines()
        assertTrue(calls.toString(), calls.none { "detach-client" in it })
        assertEquals("-u -C new-session -A -s dev -x 80 -y 24", calls.last())
        dir.deleteRecursively()
    }

    private fun tmuxOut(vararg args: String): String {
        val p = ProcessBuilder(listOf("tmux", "-L", socket) + args).redirectErrorStream(true).start()
        return p.inputStream.readBytes().toString(Charsets.UTF_8).trim().also { p.waitFor() }
    }

    @Test fun hiddenWindowIsPausedAndCatchesUpWhenShown() = runBlocking {
        val s = startSession()
        waitFor { s.windows.value.isNotEmpty() }
        val w0 = s.windows.value.first()
        val first = w0.panes.first().id
        waitFor { s.pane(first)?.ready == true }
        s.selectWindow(w0.id)
        s.newWindow()
        waitFor { s.windows.value.size == 2 }
        val w1 = s.windows.value.first { it.id != w0.id }
        val second = w1.panes.first().id
        waitFor { s.pane(second)?.ready == true }
        // 보는 창의 출력은 pause-after를 켠 뒤에도 그대로 온다.
        s.sendBytes(first, "echo sho\$((1+1))wn\r".toByteArray())
        waitFor { "sho2wn" in screenText(s, first) }
        // 안 보는 창의 출력은 받지 않는다.
        tmuxOut("send-keys", "-t", "%$second", "echo hid\$((1+1))den", "Enter")
        Thread.sleep(700)
        assertTrue("hid2den" !in screenText(s, second))
        // 창 고르기를 열면 멈춘 pane도 지금 화면 한 장을 받는다.
        s.refreshHidden()
        waitFor { "hid2den" in screenText(s, second) }
        // 그 창으로 가면 화면을 새로 받고 그 뒤 출력도 이어진다.
        s.selectWindow(w1.id)
        waitFor { s.pane(second)?.ready == true && "hid2den" in screenText(s, second) }
        s.sendBytes(second, "echo aft\$((1+1))er\r".toByteArray())
        waitFor { "aft2er" in screenText(s, second) }
        // 떠난 창은 이제 받지 않는다.
        tmuxOut("send-keys", "-t", "%$first", "echo lef\$((1+1))t", "Enter")
        Thread.sleep(700)
        assertTrue("lef2t" !in screenText(s, first))
        s.selectWindow(w0.id)
        waitFor { "lef2t" in screenText(s, first) }
    }

    @Test fun resizeKeepsHistoryAndScreen() = runBlocking {
        val s = startSession()
        waitFor { s.windows.value.isNotEmpty() }
        val pane = s.windows.value.first().panes.first().id
        waitFor { s.pane(pane)?.ready == true }
        s.sendBytes(pane, "seq 1 60; echo ta\$((1+1))il\r".toByteArray())
        waitFor { "ta2il" in screenText(s, pane) }
        s.resize(60, 20)
        waitFor { s.pane(pane)?.cols == 60 && s.pane(pane)?.ready == true }
        // 크기가 멈춘 뒤 기록까지 한 번 다시 받는다. 지나간 줄과 마지막 줄이 모두 한 번씩만 있어야 한다.
        Thread.sleep(LiveSession.HISTORY_SETTLE_MS + 400)
        waitFor { s.pane(pane)?.ready == true }
        val text = screenText(s, pane)
        assertTrue(text, "\n7\n8\n" in text && "ta2il" in text)
        assertEquals(text, 1, Regex("(?m)^37$").findAll(text).count())
    }

    @Test fun foldUnfoldFollowsDeviceWidth() = runBlocking {
        // 컴퓨터 쪽 큰 클라이언트가 붙어 있는 상태에서 접기·펴기를 여러 번 되풀이한다.
        val pc = ProcessBuilder("tmux", "-L", socket, "-u", "-C", "attach", "-t", "t").redirectErrorStream(true)
        val s = startSession()
        waitFor { s.status.value == LiveStatus.Live && s.windows.value.isNotEmpty() }
        val pcProc = pc.start()
        pcProc.outputStream.write("refresh-client -C 200x50\n".toByteArray()); pcProc.outputStream.flush()
        val id = s.windows.value.first().id
        val width = { tmuxOut("display", "-p", "-t", "@$id", "#{window_width}").toIntOrNull() }
        val me = Any()
        s.setForeground(me, true)
        s.resize(150, 40)
        waitFor { width() == 150 }
        repeat(4) { round ->
            val cols = if (round % 2 == 0) 60 else 150
            // 화면이 바뀌는 동안 잠깐 멈췄다(STOP) 다시 켜지고(START), 그 사이나 뒤에 크기가 바뀐다.
            s.setForeground(me, false)
            if (round < 2) s.resize(cols, 30)
            s.setForeground(me, true)
            if (round >= 2) s.resize(cols, 30)
            try { waitFor { width() == cols } } catch (e: AssertionError) { throw AssertionError("round $round: ${width()} != $cols") }
            // 늦게 도착한 놓아 주기가 다시 컴퓨터 크기로 돌려놓지 않는지 잠깐 더 본다.
            Thread.sleep(400)
            assertEquals("round $round", cols, width())
        }
        pcProc.destroy()
    }
}
