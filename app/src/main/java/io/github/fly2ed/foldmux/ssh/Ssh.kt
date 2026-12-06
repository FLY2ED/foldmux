package io.github.fly2ed.foldmux.ssh

import io.github.fly2ed.foldmux.data.AuthKind
import io.github.fly2ed.foldmux.data.Server
import net.schmizz.keepalive.KeepAliveProvider
import net.schmizz.keepalive.KeepAliveRunner
import net.schmizz.sshj.DefaultConfig
import net.schmizz.sshj.SSHClient
import net.schmizz.sshj.connection.channel.direct.PTYMode
import net.schmizz.sshj.connection.channel.direct.Session
import net.schmizz.sshj.transport.TransportException
import net.schmizz.sshj.userauth.UserAuthException
import net.schmizz.sshj.userauth.method.AuthKeyboardInteractive
import net.schmizz.sshj.userauth.method.AuthNone
import net.schmizz.sshj.userauth.method.AuthPassword
import net.schmizz.sshj.userauth.method.PasswordResponseProvider
import net.schmizz.sshj.userauth.password.PasswordFinder
import net.schmizz.sshj.userauth.password.Resource
import java.io.InputStream
import java.io.OutputStream
import java.net.ConnectException
import java.net.NoRouteToHostException
import java.net.SocketTimeoutException
import java.net.UnknownHostException
import java.security.KeyPair
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** 연결이 왜 안 됐는지. 화면에서 고칠 길을 다르게 보여 준다. */
sealed class ConnectError(message: String) : Exception(message) {
    class HostKey(val problem: HostKeyProblem) : ConnectError(problem.message ?: "")
    class Auth(val kind: AuthKind) : ConnectError(
        when (kind) {
            AuthKind.Password -> "비밀번호가 맞지 않아요"
            AuthKind.Key -> "이 폰의 키가 서버에 아직 없어요"
            AuthKind.Tailscale -> "Tailscale SSH가 이 기기를 받아 주지 않았어요"
        },
    )
    /** @param unreachable 요청이 아예 나가지 못함(인터넷·Tailscale 꺼짐, 주소 없음, 접속 거부). 재시도해도 소용없다. */
    class Network(message: String, val unreachable: Boolean = false) : ConnectError(message)
    class NoTmux : ConnectError("서버에서 tmux를 찾지 못했어요")
    class Other(message: String) : ConnectError(message)
}

data class ExecResult(val exit: Int?, val out: String, val err: String)

/** sshj 접속 하나를 감싼다. 끊기면 새로 만든다. */
class SshLink(val client: SSHClient) {
    val alive get() = client.isConnected && client.isAuthenticated

    /**
     * 명령 하나를 실행하고 끝날 때까지 기다린다(홈 화면 훑기, 세션 만들기 등).
     * 연결이 반쯤 죽어 답이 안 오면 [timeoutSec] 뒤에 채널을 닫고 Network 오류로 끝낸다.
     * 예전에는 출력을 끝까지 읽는 데 시간 제한이 없어 훑기가 멈추면 목록이 다시 갱신되지 않았다.
     */
    fun exec(command: String, timeoutSec: Long = 20): ExecResult = client.startSession().use { s ->
        val cmd = s.exec(command)
        val out = StringBuilder()
        val err = StringBuilder()
        val to = thread(isDaemon = true) { runCatching { out.append(cmd.inputStream.readBytes().toString(Charsets.UTF_8)) } }
        val te = thread(isDaemon = true) { runCatching { err.append(cmd.errorStream.readBytes().toString(Charsets.UTF_8)) } }
        to.join(timeoutSec * 1000)
        if (to.isAlive) {
            runCatching { cmd.close() }
            throw ConnectError.Network("서버가 답하지 않아요")
        }
        cmd.join(5, TimeUnit.SECONDS)
        te.join(2000)
        ExecResult(cmd.exitStatus, out.toString(), err.toString())
    }

    /**
     * control mode용 실행. remux처럼 날(raw) pty를 받는다.
     * pty가 있어야 연결이 끊겼을 때 sshd가 tmux 클라이언트를 정리하고, 줄바꿈·글자 반사가 꺼져 있어야 control mode 줄이 그대로 온다.
     */
    fun openControl(command: String): ControlChannel {
        val s = client.startSession()
        val modes = mapOf(
            PTYMode.ECHO to 0, PTYMode.ICANON to 0, PTYMode.ISIG to 0, PTYMode.IEXTEN to 0,
            PTYMode.OPOST to 0, PTYMode.ONLCR to 0, PTYMode.ICRNL to 0, PTYMode.IXON to 0, PTYMode.CS8 to 1,
        )
        s.allocatePTY("xterm-256color", 80, 24, 0, 0, modes)
        val cmd = s.exec(command)
        return ControlChannel(s, cmd)
    }

    fun close() = runCatching { client.disconnect() }
}

class ControlChannel(private val session: Session, private val cmd: Session.Command) {
    val input: InputStream get() = cmd.inputStream
    val output: OutputStream get() = cmd.outputStream
    val exitStatus: Int? get() = runCatching { cmd.exitStatus }.getOrNull()
    fun close() {
        runCatching { cmd.close() }
        runCatching { session.close() }
    }
}

object Ssh {
    /** 하트비트(답을 기다리지 않음) 대신 keepalive 요청을 보내 답이 끊기면 연결을 끊는다. */
    private val config by lazy { DefaultConfig().apply { keepAliveProvider = KeepAliveProvider.KEEP_ALIVE } }

    /**
     * 서버에 접속하고 인증까지 한다. 오래 걸릴 수 있으니 IO 스레드에서 부른다.
     * 주소 찾기부터 인증까지 [DIAL_LIMIT_MS] 안에 끝나지 않으면 소켓을 닫아 Network 오류로 끝낸다.
     * 예전에는 단계마다 제한 시간이 따로라 길게는 1분 넘게 붙는 중으로 남았다.
     * @param password 비밀번호 방식일 때, 또는 키를 처음 넣을 때 한 번 쓰는 비밀번호
     * @param stop true로 바꾸면 하던 접속을 바로 그만둔다(다시 연결을 눌렀을 때)
     */
    fun connect(
        server: Server, hostKeys: HostKeys, key: () -> KeyPair?, password: String?,
        useAuth: AuthKind = server.auth, stop: AtomicBoolean? = null,
    ): SshLink {
        val client = SSHClient(config)
        val late = AtomicBoolean(false)
        // 접속이 어느 단계에 있든 소켓을 닫으면 바로 풀린다. 소켓은 접속 도중에 생기므로 끝날 때까지 되풀이해 본다.
        val guard = thread(isDaemon = true, name = "ssh-dial") {
            val until = System.nanoTime() + DIAL_LIMIT_MS * 1_000_000
            try {
                while (true) {
                    Thread.sleep(200)
                    if (System.nanoTime() > until) late.set(true)
                    if (late.get() || stop?.get() == true) runCatching { client.socket?.close() }
                }
            } catch (_: InterruptedException) {}
        }
        try {
            return dial(client, server, hostKeys, key, password, useAuth)
        } catch (e: ConnectError) {
            // 우리가 끊었으면 소켓 오류나 로그인 실패 대신 그 사유로 알린다.
            if (e !is ConnectError.HostKey) {
                if (stop?.get() == true) throw ConnectError.Network("다시 연결하고 있어요")
                if (late.get()) throw ConnectError.Network("서버가 답하지 않아요")
            }
            throw e
        } finally {
            guard.interrupt()
        }
    }

    private fun dial(client: SSHClient, server: Server, hostKeys: HostKeys, key: () -> KeyPair?, password: String?, useAuth: AuthKind): SshLink {
        val verifier = hostKeys.Verifier()
        client.addHostKeyVerifier(verifier)
        client.connectTimeout = 10_000
        client.timeout = 0
        try {
            client.connect(server.host, server.port)
        } catch (e: TransportException) {
            runCatching { client.disconnect() }
            verifier.problem?.let { throw ConnectError.HostKey(it) }
            throw ConnectError.Network(e.message ?: "접속이 끊겼어요")
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            verifier.problem?.let { throw ConnectError.HostKey(it) }
            throw ConnectError.Network(
                when (e) {
                    is UnknownHostException -> "주소를 찾지 못했어요 (${server.host})"
                    is NoRouteToHostException -> "서버에 닿지 않아요. Tailscale이 켜져 있는지 봐 주세요"
                    is ConnectException ->
                        if (e.message.orEmpty().contains("ENETUNREACH")) "서버에 닿지 않아요. 인터넷이나 Tailscale이 켜져 있는지 봐 주세요"
                        else "서버가 접속을 받지 않아요 (포트 ${server.port})"
                    is SocketTimeoutException -> "서버에 닿지 않아요. Tailscale이 켜져 있는지 봐 주세요"
                    else -> e.message ?: "접속하지 못했어요"
                },
                // 시간 초과는 잠깐 느린 것일 수 있어 다시 해 볼 만하다. 나머지는 길 자체가 없다.
                unreachable = e is UnknownHostException || e is NoRouteToHostException || e is ConnectException,
            )
        }
        try {
            when (useAuth) {
                AuthKind.Tailscale -> client.auth(server.user, AuthNone())
                AuthKind.Key -> client.authPublickey(server.user, client.loadKeys(key() ?: throw ConnectError.Auth(AuthKind.Key)))
                AuthKind.Password -> {
                    val pw = password ?: throw ConnectError.Auth(AuthKind.Password)
                    val finder = object : PasswordFinder {
                        override fun reqPassword(resource: Resource<*>?) = pw.toCharArray()
                        override fun shouldRetry(resource: Resource<*>?) = false
                    }
                    // macOS 등은 비밀번호를 keyboard-interactive로만 받는다.
                    client.auth(server.user, AuthPassword(finder), AuthKeyboardInteractive(PasswordResponseProvider(finder)))
                }
            }
        } catch (e: UserAuthException) {
            runCatching { client.disconnect() }
            throw ConnectError.Auth(useAuth)
        } catch (e: ConnectError) {
            runCatching { client.disconnect() }
            throw e
        } catch (e: Exception) {
            runCatching { client.disconnect() }
            throw ConnectError.Network(e.message ?: "접속이 끊겼어요")
        }
        startKeepAlive(client)
        return SshLink(client)
    }

    /**
     * 인증이 끝난 뒤 keepalive를 켠다. sshj는 접속 순간에 간격이 0이면 keepalive 스레드를 아예 띄우지 않아서,
     * 접속 뒤에 간격만 바꾸면 한 번도 돌지 않는다(예전 코드가 그랬다). 그래서 간격을 넣고 직접 띄운다.
     * 5초마다 묻고 세 번 연속 답이 없으면 연결을 끊는다. 그러면 [SshLink.alive]가 false가 되어 다음 일에서 새로 접속한다.
     */
    private const val DIAL_LIMIT_MS = 15_000L

    private fun startKeepAlive(client: SSHClient) {
        val ka = client.connection.keepAlive
        (ka as? KeepAliveRunner)?.maxAliveCount = 3
        ka.keepAliveInterval = 5
        if (!ka.isAlive) runCatching { ka.start() }
    }
}
