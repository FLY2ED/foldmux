package io.github.fly2ed.foldmux.data

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import io.github.fly2ed.foldmux.ssh.ConnectError
import io.github.fly2ed.foldmux.ssh.HostKeyProblem
import io.github.fly2ed.foldmux.ssh.HostKeys
import io.github.fly2ed.foldmux.ssh.Identity
import io.github.fly2ed.foldmux.ssh.Ssh
import io.github.fly2ed.foldmux.ssh.SshLink
import io.github.fly2ed.foldmux.tmux.LiveSession
import io.github.fly2ed.foldmux.tmux.LiveStatus
import io.github.fly2ed.foldmux.tmux.Overview
import io.github.fly2ed.foldmux.tmux.RemoteScript
import io.github.fly2ed.foldmux.tmux.parseOverview
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import net.schmizz.sshj.connection.channel.direct.Parameters
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** 서버 한 대의 지금 상태. */
data class ServerState(
    val server: Server,
    val overview: Overview? = null,
    val error: ConnectError? = null,
    val loading: Boolean = false,
)

/** 세션 하나에 붙는 중이거나 붙은 상태. */
sealed interface Attach {
    data object Connecting : Attach
    data class Ready(val live: LiveSession) : Attach
    data class Failed(val error: ConnectError) : Attach
}

/**
 * 앱 전체가 함께 쓰는 연결 관리. 서버마다 SSH 접속 하나를 두고 그 위로
 * 홈 화면 훑기(명령 실행)와 세션 연결(control mode)을 모두 보낸다.
 */
object Hub {
    private lateinit var store: ServerStore
    lateinit var hostKeys: HostKeys; private set
    lateinit var identity: Identity; private set
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    private val _states = MutableStateFlow<List<ServerState>>(emptyList())
    val states: StateFlow<List<ServerState>> = _states

    private val links = ConcurrentHashMap<String, SshLink>()
    private val locks = ConcurrentHashMap<String, Mutex>()
    /** 서버마다 훑기를 시작한 차례. 늦게 끝난 옛 훑기가 새 결과(방금 만든 세션 등)를 덮지 않게 한다. */
    private val refreshTurn = ConcurrentHashMap<String, Long>()
    private val attaches = ConcurrentHashMap<String, MutableStateFlow<Attach>>()
    private val attachTurn = ConcurrentHashMap<String, Long>()
    /** 서버마다 지금 하고 있는 접속의 중단 신호. */
    private val dials = ConcurrentHashMap<String, AtomicBoolean>()
    private val forwards = HashMap<String, Forward>()
    private val releases = ConcurrentHashMap<String, Job>()

    fun init(context: Context) {
        if (::store.isInitialized) return
        store = ServerStore(context)
        Net.init(context)
        hostKeys = HostKeys(context)
        identity = Identity(context)
        _states.value = store.load().map { ServerState(it) }
    }

    /** 화면 모음(개발용)에서 연 화면. 서버가 없을 때만 예시 데이터로 채운다. */
    var showcase by mutableStateOf(false)

    /** 예시 데이터를 보여 주는 중인지. 실제 사용에서는 늘 false. */
    val demo get() = _states.value.isEmpty() && showcase

    fun server(name: String): Server? = _states.value.firstOrNull { it.server.name == name }?.server
    fun state(name: String): ServerState? = _states.value.firstOrNull { it.server.name == name }

    /** 화면에 보일 세션 전부. 최근에 활동한 세션이 위로(활동 시각이 같으면 서버·tmux 순서 그대로). */
    fun sessions(states: List<ServerState>): List<Session> =
        if (states.isEmpty() && showcase) Sample.sessions
        else states.flatMap { it.overview?.sessions.orEmpty() }.sortedByDescending { it.activity }

    fun servers(states: List<ServerState>): List<Server> =
        if (states.isEmpty() && showcase) Sample.servers
        else states.map { st ->
            st.server.copy(
                sessionCount = st.overview?.sessions?.size ?: 0,
                tmux = st.overview?.version ?: if (st.error is ConnectError.NoTmux) null else st.server.tmux,
            )
        }

    fun session(key: String): Session? = sessions(_states.value).firstOrNull { it.key == key }
        ?: if (demo) Sample.sessions.firstOrNull { it.name == key.substringAfter('/') } else null

    private fun setState(name: String, f: (ServerState) -> ServerState) =
        _states.update { list -> list.map { if (it.server.name == name) f(it) else it } }

    // ---- 서버 저장 ----

    /** @param keepPassword 비밀번호 칸을 비워 두면 예전 비밀번호를 그대로 쓴다(고칠 때). */
    fun saveServer(server: Server, password: String?, replacing: String? = null, keepPassword: Boolean = false) {
        val pw = if (keepPassword && password.isNullOrEmpty()) store.password(replacing ?: server.name) else password
        val list = _states.value.map { it.server }.filter { it.name != server.name && it.name != replacing } + server
        store.save(list)
        store.setPassword(server.name, pw)
        if (replacing != null && replacing != server.name) store.setPassword(replacing, null)
        links.remove(server.name)?.let(::closeLink)
        _states.update { old -> list.map { s -> old.firstOrNull { it.server.name == s.name }?.copy(server = s) ?: ServerState(s) } }
    }

    fun removeServer(name: String) {
        links.remove(name)?.let(::closeLink)
        store.setPassword(name, null)
        store.save(_states.value.map { it.server }.filter { it.name != name })
        _states.update { list -> list.filter { it.server.name != name } }
    }

    // ---- 접속 ----

    private suspend fun link(name: String): SshLink = locks.getOrPut(name) { Mutex() }.withLock {
        links[name]?.let { old ->
            if (old.alive) return old
            // 죽은 연결은 닫고 버린다. 그냥 덮어쓰면 소켓과 keepalive 스레드, 이어 둔 포트가 남는다.
            links.remove(name, old)
            closeLink(old)
        }
        val server = server(name) ?: throw ConnectError.Other("서버를 찾지 못했어요")
        Net.offlineReason(server.host)?.let { throw ConnectError.Network(it, unreachable = true) }
        val stop = AtomicBoolean(false)
        dials[name] = stop
        val l = try {
            withContext(Dispatchers.IO) {
                Ssh.connect(server, hostKeys, { identity.keyPair() }, store.password(name), stop = stop)
            }
        } finally {
            dials.remove(name, stop)
        }
        links[name] = l
        l
    }

    /** 연결을 닫고 그 위에 이어 둔 포트도 닫는다. 죽은 연결은 닫다가 멈출 수 있어 뒤에서 한다. */
    private fun closeLink(l: SshLink) {
        val gone = synchronized(forwards) {
            forwards.entries.filter { it.value.link === l }.map { it.value }.also { forwards.values.removeAll(it.toSet()) }
        }
        scope.launch {
            gone.forEach { runCatching { it.socket.close() } }
            l.close()
        }
    }

    private fun wrap(e: Throwable): ConnectError = e as? ConnectError ?: ConnectError.Network(e.message ?: "접속이 끊겼어요")

    /** 서버를 훑어 세션 목록을 새로 받는다. */
    fun refresh(name: String) = scope.launch {
        val turn = refreshTurn.merge(name, 1L, Long::plus)!!
        val latest = { refreshTurn[name] == turn }
        setState(name) { it.copy(loading = true) }
        try {
            val server = server(name) ?: return@launch
            val l = link(name)
            val r = withContext(Dispatchers.IO) { l.exec(RemoteScript.overview(server.tmuxPath)) }
            if (r.exit == RemoteScript.NOT_FOUND) throw ConnectError.NoTmux()
            val ov = parseOverview(r.out, name)
            if (latest()) setState(name) { it.copy(overview = ov, error = null, loading = false) }
            // 지난번 앱이 꺼진 이유가 남아 있으면 서버에 올려 둔다(개발용 빌드만).
            CrashLog.pending()?.let { log ->
                if (runCatching { l.exec(RemoteScript.appendCrash(log)) }.getOrNull()?.exit == 0) CrashLog.clear()
            }
        } catch (e: Throwable) {
            // 답이 없던 연결은 버려 다음 훑기에서 새로 접속한다.
            if (e !is ConnectError || e is ConnectError.Network) links.remove(name)?.let(::closeLink)
            if (latest()) setState(name) { it.copy(error = wrap(e), loading = false) }
        }
    }

    /**
     * 접속만 해 본다(서버 추가 직후, 지문 확인 뒤). 되면 바로 훑고 null, 안 되면 사유.
     */
    suspend fun check(name: String): ConnectError? = try {
        link(name)
        refresh(name)
        null
    } catch (e: Throwable) {
        val w = wrap(e)
        setState(name) { it.copy(error = w, loading = false) }
        w
    }

    /** 지문 확인·로그인 문제로 멈춘 서버는 사용자가 고칠 때까지 건너뛴다. */
    fun refreshAll() = _states.value.forEach {
        if (!it.loading && it.error !is ConnectError.HostKey && it.error !is ConnectError.Auth) refresh(it.server.name)
    }

    /** 처음 보는 서버 지문을 믿기로 하고 다시 훑는다. */
    fun trust(problem: HostKeyProblem) {
        hostKeys.trust(problem)
        _states.value.filter { (it.error as? ConnectError.HostKey)?.problem?.host == problem.host }.forEach {
            setState(it.server.name) { s -> s.copy(error = null) }
            refresh(it.server.name)
        }
    }

    // ---- 세션 ----

    /** 마지막으로 잰 터미널 칸 수. 새로 붙을 때 처음부터 이 크기로 만들어 한 번 더 줄었다 늘었다 하지 않게 한다. */
    @Volatile var lastGrid: Pair<Int, Int>? = null

    /**
     * 세션에 붙는다. 이미 붙어 있으면 그 연결을 그대로 쓴다.
     * @param cols·rows 처음 만들 때 크기(이미 있는 세션이면 붙은 뒤 화면 크기로 맞춘다)
     * @param force 붙는 중에 멈춘 것 같아 다시 누른 경우. 하던 접속과 그 연결을 버리고 처음부터 다시 붙는다
     */
    fun attach(
        key: String, cols: Int = lastGrid?.first ?: 80, rows: Int = lastGrid?.second ?: 24,
        reattach: Boolean = false, force: Boolean = false,
    ): StateFlow<Attach> {
        releases.remove(key)?.cancel()
        val server = key.substringBefore('/')
        val name = key.substringAfter('/')
        lastServer = server
        lastSession = key
        attaches[key]?.let { f ->
            val v = f.value
            val live = (v as? Attach.Ready)?.live
            val status = live?.status?.value
            if (status is LiveStatus.Live) return f
            if (v is Attach.Connecting || status is LiveStatus.Connecting) {
                if (!force) return f
                dials[server]?.set(true)
                live?.drop("다시 연결하고 있어요")
                links.remove(server)?.let(::closeLink)
            }
        }
        val flow = attaches.getOrPut(key) { MutableStateFlow(Attach.Connecting) }
        flow.value = Attach.Connecting
        // 붙기 차례. 늦게 끝난 옛 시도가 새로 붙은 연결을 덮거나 실패로 바꾸지 않게 한다.
        val turn = attachTurn.merge(key, 1L, Long::plus)!!
        val latest = { attachTurn[key] == turn }
        scope.launch {
            var mine: SshLink? = null
            try {
                val sv = server(server) ?: throw ConnectError.Other("서버를 찾지 못했어요")
                val l = link(server)
                mine = l
                val ch = withContext(Dispatchers.IO) { l.openControl(RemoteScript.attach(sv.tmuxPath, name, cols, rows, create = !reattach)) }
                if (!latest()) { ch.close(); return@launch }
                val live = LiveSession(ch.input, ch.output) { ch.close() }
                live.start()
                flow.value = Attach.Ready(live)
                // 끝나면 홈 목록도 맞춘다. tmux를 못 찾아 끝났으면 그 사유로 바꾼다.
                live.status.first { it is LiveStatus.Closed }
                // 응답이 없어 끊었으면 SSH 연결도 죽은 것이라 새로 잇게 버린다.
                if (live.lostReason != null) { links.remove(server, l); closeLink(l); return@launch }
                if (latest() && (ch.exitStatus == RemoteScript.NOT_FOUND || "tmux not found" in live.control.preamble)) flow.value = Attach.Failed(ConnectError.NoTmux())
                refresh(server)
            } catch (e: Throwable) {
                // 접속한 뒤에 멈췄으면 그 연결만 버린다. 그사이 다른 시도가 새로 맺은 연결은 건드리지 않는다.
                if (e !is ConnectError) mine?.let { links.remove(server, it); closeLink(it) }
                if (latest()) flow.value = Attach.Failed(wrap(e))
            }
        }
        // 단계마다 제한 시간이 있지만 앞 접속을 기다리면 그 합이 길어진다. 전체도 한 번 더 막는다.
        scope.launch {
            delay(ATTACH_LIMIT_MS)
            if (latest() && flow.value is Attach.Connecting) {
                // 차례를 넘겨, 늦게 붙은 옛 시도는 스스로 닫게 한다.
                attachTurn.merge(key, 1L, Long::plus)
                dials[server]?.set(true)
                flow.value = Attach.Failed(ConnectError.Network("서버가 답하지 않아요"))
            }
        }
        return flow
    }

    private const val ATTACH_LIMIT_MS = 20_000L
    private const val FORWARD_LINGER_MS = 30_000L

    /** 화면을 떠날 때. 금방 돌아오는 경우가 많아 잠깐 붙여 둔 뒤 끊는다. */
    fun release(key: String, afterMs: Long = 20_000) {
        releases.remove(key)?.cancel()
        releases[key] = scope.launch { delay(afterMs); releases.remove(key); detach(key) }
    }

    fun detach(key: String) {
        (attaches.remove(key)?.value as? Attach.Ready)?.live?.close()
    }

    /** 붙지 않고 세션만 만든다. 성공하면 null, 실패하면 사유. */
    suspend fun createSession(server: String, name: String, dir: String): String? = try {
        val sv = server(server) ?: throw ConnectError.Other("서버를 찾지 못했어요")
        val r = withContext(Dispatchers.IO) { link(server).exec(RemoteScript.newSession(sv.tmuxPath, name, dir)) }
        when (r.exit) {
            0 -> { refresh(server); null }
            RemoteScript.NOT_FOUND -> "서버에서 tmux를 찾지 못했어요"
            else -> r.err.trim().ifEmpty { "세션을 만들지 못했어요" }
        }
    } catch (e: Throwable) {
        if (e !is ConnectError || e is ConnectError.Network) links.remove(server)?.let(::closeLink)
        wrap(e).message
    }

    suspend fun killSession(key: String): String? = try {
        val server = key.substringBefore('/')
        val sv = server(server) ?: throw ConnectError.Other("서버를 찾지 못했어요")
        detach(key)
        val r = withContext(Dispatchers.IO) { link(server).exec(RemoteScript.run(sv.tmuxPath, "kill-session", "-t", "=" + key.substringAfter('/'))) }
        refresh(server)
        if (r.exit == 0) null else r.err.trim().ifEmpty { "세션을 닫지 못했어요" }
    } catch (e: Throwable) { wrap(e).message }

    /** 세션 이름을 바꾼다. 붙어 있던 연결은 새 이름으로 옮겨 그대로 쓴다. 성공하면 null. */
    suspend fun renameSession(key: String, newName: String): String? = try {
        val server = key.substringBefore('/')
        val sv = server(server) ?: throw ConnectError.Other("서버를 찾지 못했어요")
        val r = withContext(Dispatchers.IO) {
            link(server).exec(RemoteScript.run(sv.tmuxPath, "rename-session", "-t", "=" + key.substringAfter('/'), newName))
        }
        if (r.exit == 0) {
            val newKey = "$server/$newName"
            releases.remove(key)?.cancel()
            attaches.remove(key)?.let { attaches[newKey] = it }
            if (lastSession == key) lastSession = newKey
            refresh(server)
            null
        } else r.err.trim().ifEmpty { "이름을 바꾸지 못했어요" }
    } catch (e: Throwable) { wrap(e).message }

    /**
     * 비밀번호로 한 번 들어가 이 폰의 공개키를 authorized_keys에 넣고, 그 뒤로는 키로 접속하게 바꾼다.
     * 비밀번호는 저장하지 않는다. 성공하면 null.
     */
    suspend fun installKey(server: String, password: String): String? = withContext(Dispatchers.IO) {
        try {
            val sv = server(server) ?: throw ConnectError.Other("서버를 찾지 못했어요")
            val line = identity.publicLine() ?: throw ConnectError.Other("키를 만들지 못했어요")
            val pwLink = Ssh.connect(sv, hostKeys, { null }, password, useAuth = AuthKind.Password)
            val r = try { pwLink.exec(RemoteScript.installKey(line)) } finally { pwLink.close() }
            if (r.exit != 0) throw ConnectError.Other(r.err.trim().ifEmpty { "키를 넣지 못했어요" })
            val keyed = sv.copy(auth = AuthKind.Key, login = AuthKind.Key.label)
            Ssh.connect(keyed, hostKeys, { identity.keyPair() }, null).close()
            saveServer(keyed, null)
            refresh(server)
            null
        } catch (e: Throwable) {
            if (e is ConnectError.HostKey) setState(server) { it.copy(error = e) }
            wrap(e).message
        }
    }

    // ---- 미리보기 ----

    /** 마지막으로 연 세션의 서버. localhost 링크가 어느 서버 것인지 정할 때 먼저 본다. */
    @Volatile var lastServer: String? = null; private set
    @Volatile var lastSession: String? = null; private set

    /** 이 포트를 연 서버. 마지막 세션 서버 → 그 포트가 보이는 서버 → 첫 서버 순. */
    fun serverForPort(port: Int): String? {
        val list = _states.value
        fun has(st: ServerState) = st.overview?.sessions?.any { port in it.ports } == true
        return list.firstOrNull { it.server.name == lastServer && has(it) }?.server?.name
            ?: list.firstOrNull(::has)?.server?.name
            ?: lastServer?.takeIf { n -> list.any { it.server.name == n } }
            ?: list.firstOrNull()?.server?.name
    }

    /** 폰 안에 열어 둔 포트 하나. [users]는 지금 이 포트를 보고 있는 미리보기 수. */
    private class Forward(val link: SshLink, val socket: ServerSocket) {
        val local get() = socket.localPort
        var users = 0
        /** 바깥 브라우저로 연 포트. 언제 다 봤는지 알 수 없어 연결이 닫힐 때까지 둔다. */
        var kept = false
        var closing: Job? = null
        val usable get() = link.alive && !socket.isClosed

        fun hold(keep: Boolean) {
            if (keep) kept = true else users++
            closing?.cancel()
            closing = null
        }
    }

    /**
     * 서버의 localhost 포트를 폰 안 포트로 잇는다. 미리보기 WebView는 `http://127.0.0.1:<돌려준 포트>`를 연다.
     * 같은 서버·포트는 한 번만 연다. 다 보면 [unforward]로 돌려준다.
     * 폰 안 포트는 폰의 다른 앱도 열 수 있으므로 보는 동안에만 열어 둔다.
     * @param keep 바깥 브라우저로 열 때. 돌려받지 않고 SSH 연결이 닫힐 때 같이 닫는다
     */
    suspend fun forward(server: String, port: Int, keep: Boolean = false): Int {
        val id = "$server:$port"
        synchronized(forwards) { forwards[id]?.takeIf { it.usable }?.let { it.hold(keep); return it.local } }
        val l = link(server)
        // 여는 도중에 화면이 닫혀도 연 포트가 주인 없이 남지 않게, 끝까지 연 뒤에 돌려준다.
        var opened: Int? = null
        try {
            withContext(Dispatchers.IO + NonCancellable) { opened = open(id, l, port, keep) }
        } catch (e: CancellationException) {
            opened?.let { if (!keep) unforward(server, port, it) }
            throw e
        }
        return opened!!
    }

    private fun open(id: String, l: SshLink, port: Int, keep: Boolean): Int {
        val socket = listenLocal(port)
        val f = Forward(l, socket)
        synchronized(forwards) {
            // 그사이 다른 화면이 먼저 열었으면 그 포트를 같이 쓴다.
            forwards[id]?.let { cur ->
                if (cur.usable) { runCatching { socket.close() }; cur.hold(keep); return cur.local }
                runCatching { cur.socket.close() }
            }
            f.hold(keep)
            forwards[id] = f
        }
        val fwd = l.client.newLocalPortForwarder(Parameters("127.0.0.1", f.local, "localhost", port), socket)
        thread(isDaemon = true, name = "forward-$port") {
            runCatching { fwd.listen() }
            synchronized(forwards) { forwards.remove(id, f) }
            runCatching { socket.close() }
        }
        return f.local
    }

    /** 미리보기를 닫을 때. 접었다 펴거나 금방 다시 여는 경우가 많아 잠깐 둔 뒤 포트를 닫는다. */
    fun unforward(server: String, port: Int, local: Int) {
        val id = "$server:$port"
        synchronized(forwards) {
            val f = forwards[id]?.takeIf { it.local == local } ?: return
            f.users = (f.users - 1).coerceAtLeast(0)
            if (f.users > 0 || f.kept) return
            f.closing?.cancel()
            f.closing = scope.launch {
                delay(FORWARD_LINGER_MS)
                synchronized(forwards) { if (f.users > 0 || f.kept || !forwards.remove(id, f)) return@launch }
                runCatching { f.socket.close() }
            }
        }
    }

    /**
     * 서버와 같은 번호를 먼저 써 본다. 주소가 늘 같아야 사이트가 저장해 둔 로그인·설정이 다음에도 남는다.
     * 그 번호를 폰의 다른 앱이 쓰고 있으면 빈 번호를 받는다.
     */
    private fun listenLocal(port: Int): ServerSocket {
        val loopback = InetAddress.getByName("127.0.0.1")
        if (port >= 1024) runCatching { return ServerSocket(port, 50, loopback) }
        return ServerSocket(0, 50, loopback)
    }
}
