package io.github.fly2ed.foldmux.data

import android.content.Context
import io.github.fly2ed.foldmux.ssh.Vault
import org.json.JSONArray
import org.json.JSONObject

/** 저장한 서버 목록. 비밀번호는 [Vault]로 잠가 따로 둔다. */
class ServerStore(context: Context) {
    private val sp = context.getSharedPreferences("servers", Context.MODE_PRIVATE)

    fun load(): List<Server> {
        val arr = runCatching { JSONArray(sp.getString("list", "[]")) }.getOrDefault(JSONArray())
        return (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val auth = runCatching { AuthKind.valueOf(o.optString("auth")) }.getOrDefault(AuthKind.Tailscale)
            val host = o.optString("host")
            val user = o.optString("user")
            Server(
                name = o.optString("name"),
                address = if (user.isEmpty()) host else "$user@$host",
                sessionCount = 0,
                login = auth.label,
                tmux = null,
                host = host,
                port = o.optInt("port", 22),
                user = user,
                auth = auth,
                tmuxPath = o.optString("tmux"),
            )
        }
    }

    fun save(list: List<Server>) {
        val arr = JSONArray()
        list.forEach { s ->
            arr.put(JSONObject().put("name", s.name).put("host", s.host).put("port", s.port).put("user", s.user).put("auth", s.auth.name).put("tmux", s.tmuxPath))
        }
        sp.edit().putString("list", arr.toString()).apply()
    }

    fun password(name: String): String? = sp.getString("pw.$name", null)?.let { Vault.openText(it) }
    fun setPassword(name: String, pw: String?) {
        if (pw.isNullOrEmpty()) sp.edit().remove("pw.$name").apply()
        else sp.edit().putString("pw.$name", Vault.sealText(pw)).apply()
    }
}
