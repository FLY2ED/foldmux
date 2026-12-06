package io.github.fly2ed.foldmux.data

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ConcurrentHashMap

/**
 * 폰의 네트워크 상태. 접속을 시도하기 전에 "보낼 길이 아예 없는지" 먼저 본다.
 * 길이 없으면 재시도해도 소용없으니 바로 실패로 알리고, 네트워크가 돌아오는 순간 [changes]로 알려 다시 붙게 한다.
 */
object Net {
    /** 지금 살아 있는 네트워크와 VPN인지 여부. */
    private val networks = ConcurrentHashMap<Network, Boolean>()
    private var ready = false

    private val _changes = MutableStateFlow(0)
    /** 네트워크가 새로 생기거나 사라질 때마다 1씩 오른다. */
    val changes: StateFlow<Int> = _changes

    fun init(context: Context) {
        if (ready) return
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return
        // VPN(Tailscale)도 함께 받도록 NOT_VPN 조건을 뺀다.
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .removeCapability(NetworkCapabilities.NET_CAPABILITY_NOT_VPN)
            .build()
        runCatching {
            // 콜백은 조금 늦게 오므로 지금 있는 네트워크를 먼저 채운다. 안 그러면 앱을 켜자마자 오프라인으로 본다.
            @Suppress("DEPRECATION")
            cm.allNetworks.forEach { n ->
                val caps = cm.getNetworkCapabilities(n) ?: return@forEach
                if (caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)) networks[n] = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
            }
            cm.registerNetworkCallback(request, object : ConnectivityManager.NetworkCallback() {
                override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                    val vpn = caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN)
                    if (networks.put(network, vpn) != vpn) _changes.value++
                }

                override fun onLost(network: Network) {
                    if (networks.remove(network) != null) _changes.value++
                }
            })
            ready = true
        }
    }

    /**
     * 이 주소로는 지금 보낼 길이 없으면 그 사유. 판단할 수 없으면 null(일단 시도해 본다).
     * Tailscale 주소(100.64.0.0/10, fd7a:115c:a1e0::/48, *.ts.net)는 VPN이 켜져 있어야 닿는다.
     */
    fun offlineReason(host: String): String? {
        if (!ready) return null
        if (networks.isEmpty()) return "폰이 인터넷에 연결되어 있지 않아요"
        if (isTailscale(host) && networks.values.none { it }) return "Tailscale이 꺼져 있어요. Tailscale을 켜면 바로 다시 붙어요"
        return null
    }

    private fun isTailscale(host: String): Boolean {
        val h = host.trim().trimEnd('.').lowercase()
        if (h.endsWith(".ts.net")) return true
        if (h.startsWith("fd7a:115c:a1e0:")) return true
        val parts = h.split('.')
        if (parts.size != 4) return false
        val a = parts[0].toIntOrNull() ?: return false
        val b = parts[1].toIntOrNull() ?: return false
        // 100.64.0.0/10 = 두 번째 자리가 64~127
        return a == 100 && b in 64..127 && parts.drop(2).all { it.toIntOrNull() in 0..255 }
    }
}
