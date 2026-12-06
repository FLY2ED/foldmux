package io.github.fly2ed.foldmux.tmux

import kotlinx.coroutines.CompletableDeferred
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.concurrent.Executors
import kotlin.concurrent.thread

/**
 * control mode 연결 하나. 읽는 쪽은 스레드 하나가 줄 단위로 [ControlParser]에 넣고,
 * 우리가 보낸 명령의 답은 보낸 순서대로 짝짓는다(tmux는 명령을 받은 순서대로 답한다).
 *
 * 알림과 답 콜백은 모두 읽는 스레드에서 차례대로 불린다. 그래서 "이 답 다음에 온 출력"처럼
 * 순서가 중요한 처리(pane 화면 다시 받기)를 콜백 안에서 끊김 없이 할 수 있다.
 *
 * 붙자마자 나오는 로그인 안내문(motd 등)은 첫 `%begin` 줄 전까지 버린다.
 */
class TmuxControl(
    private val input: InputStream,
    private val output: OutputStream,
    private val onEvent: (ControlEvent) -> Unit,
    private val onClosed: (Throwable?) -> Unit,
) {
    private class Pending(val deferred: CompletableDeferred<ControlEvent.Reply>, val inline: ((ControlEvent.Reply) -> Unit)?)

    private val lock = Any()
    private val pending = ArrayDeque<Pending>()
    private val writer = Executors.newSingleThreadExecutor { Thread(it, "tmux-write").apply { isDaemon = true } }
    @Volatile var closed = false
        private set

    /** 붙기 전에 쌓인 글. tmux를 못 찾았거나 셸이 오류를 냈을 때 보여 주려고 앞부분만 모은다. */
    val preamble = StringBuilder()

    fun start() {
        thread(name = "tmux-control", isDaemon = true) { readLoop() }
    }

    /**
     * 명령을 보내고 답을 기다릴 수 있는 값을 돌려준다. [inline]을 주면 답이 오는 순간 읽는 스레드에서 바로 부른다.
     * 대기열 넣기와 쓰기 예약을 한 자물쇠 안에서 해서 대기열 순서와 실제로 보내는 순서가 어긋나지 않는다.
     * 실제 쓰기는 쓰기 전용 스레드 하나가 차례로 한다. 화면 스레드에서 바로 쓰면 안드로이드가 막는데,
     * 그때 sshj 안의 보낼 칸이 반쯤 쓰인 채 깨져 그 뒤 모든 쓰기가 실패한다.
     */
    fun command(cmd: String, inline: ((ControlEvent.Reply) -> Unit)? = null): CompletableDeferred<ControlEvent.Reply> {
        require('\n' !in cmd)
        val d = CompletableDeferred<ControlEvent.Reply>()
        synchronized(lock) {
            if (closed) { d.completeExceptionally(IOException("연결이 끊겼어요")); return d }
            val p = Pending(d, inline)
            pending.addLast(p)
            writer.execute {
                try {
                    output.write((cmd + "\n").toByteArray(Charsets.UTF_8))
                    output.flush()
                } catch (e: Throwable) {
                    // 쓰기가 실패하면 답도 오지 않는다. 대기열에서 빼야 다음 답이 엉뚱한 명령에 붙지 않는다.
                    synchronized(lock) { pending.remove(p) }
                    d.completeExceptionally(e)
                }
            }
        }
        return d
    }

    /**
     * 더 쓰지 못하게 막은 뒤 [close]로 통로를 닫는다. 보내던 명령이 다 나간 다음에 닫아야 한다.
     * 쓰는 중에 다른 스레드가 닫으면 sshj 안의 보낼 칸이 깨져 앱이 꺼진다. 그래서 닫기도 쓰기 스레드 차례에 넣는다.
     */
    fun shutdown(close: () -> Unit) {
        val queued = synchronized(lock) {
            closed = true
            if (writer.isShutdown) false
            else { writer.execute { runCatching { close() } }; writer.shutdown(); true }
        }
        // 읽기가 먼저 끝나 쓰기 스레드가 이미 멈췄으면 남은 쓰기가 없으니 바로 닫는다.
        if (!queued) runCatching { close() }
    }

    suspend fun run(cmd: String): ControlEvent.Reply = command(cmd).await()

    /** 정상 종료. 서버 세션은 그대로 두고 이 연결만 뗀다. */
    fun detach() { command("detach-client") }

    private fun readLoop() {
        val parser = ControlParser()
        var started = false
        val line = ByteArrayOutputStream(256)
        val buf = ByteArray(64 * 1024)
        var error: Throwable? = null
        try {
            while (true) {
                val n = input.read(buf)
                if (n < 0) break
                var start = 0
                for (i in 0 until n) {
                    if (buf[i] != '\n'.code.toByte()) continue
                    line.write(buf, start, i - start)
                    start = i + 1
                    var bytes = line.toByteArray()
                    line.reset()
                    if (bytes.isNotEmpty() && bytes.last() == '\r'.code.toByte()) bytes = bytes.copyOf(bytes.size - 1)
                    if (!started) {
                        if (isBegin(bytes)) started = true
                        else { if (preamble.length < 4000) preamble.append(String(bytes, Charsets.UTF_8)).append('\n'); continue }
                    }
                    dispatch(parser.feed(bytes) ?: continue)
                }
                line.write(buf, start, n - start)
            }
        } catch (e: Throwable) {
            error = e
        }
        val left = synchronized(lock) { closed = true; writer.shutdown(); pending.toList().also { pending.clear() } }
        left.forEach { it.deferred.completeExceptionally(error ?: IOException("연결이 끊겼어요")) }
        onClosed(error)
    }

    private fun dispatch(ev: ControlEvent) {
        if (ev is ControlEvent.Reply && ev.fromClient) {
            val p = synchronized(lock) { pending.removeFirstOrNull() }
            if (p != null) {
                runCatching { p.inline?.invoke(ev) }
                p.deferred.complete(ev)
                return
            }
        }
        runCatching { onEvent(ev) }
    }

    companion object {
        private val beginLine = Regex("""^%begin \d+ \d+ \d+$""")
        private fun isBegin(b: ByteArray) = b.size in 10..80 && b[0] == '%'.code.toByte() && beginLine.matches(String(b, Charsets.US_ASCII))

        /** tmux 명령줄 안에 넣을 큰따옴표 문자열. `#{...}` 형식을 넣을 때 쓴다. */
        fun dq(s: String) = "\"" + s.replace("\\", "\\\\").replace("\"", "\\\"").replace("$", "\\$") + "\""

        /** 바이트를 `send-keys -H` 명령들로. 한 줄이 너무 길지 않게 나눈다. */
        fun sendKeysHex(pane: Int, bytes: ByteArray, chunk: Int = 200): List<String> =
            (bytes.indices step chunk).map { from ->
                val part = bytes.copyOfRange(from, minOf(bytes.size, from + chunk))
                "send-keys -H -t %$pane " + part.joinToString(" ") { "%02x".format(it.toInt() and 0xff) }
            }
    }
}
