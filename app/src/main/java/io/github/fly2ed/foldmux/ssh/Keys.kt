package io.github.fly2ed.foldmux.ssh

import android.content.Context
import android.os.Build
import android.util.Base64
import net.schmizz.sshj.common.Buffer
import net.schmizz.sshj.common.Ed25519KeyFactory
import net.schmizz.sshj.common.KeyType
import net.schmizz.sshj.transport.verification.HostKeyVerifier
import org.bouncycastle.crypto.params.Ed25519PrivateKeyParameters
import java.security.KeyPair
import java.security.MessageDigest
import java.security.PublicKey
import java.security.SecureRandom

/** 공개키를 SSH 형식 바이트(blob)로. 지문과 authorized_keys 한 줄 모두 이것에서 나온다. */
fun PublicKey.sshBlob(): ByteArray = Buffer.PlainBuffer().putPublicKey(this).compactData

/** OpenSSH가 보여 주는 것과 같은 꼴: `SHA256:` + 끝 `=`를 뗀 base64. */
fun fingerprint(blob: ByteArray): String =
    "SHA256:" + Base64.encodeToString(MessageDigest.getInstance("SHA-256").digest(blob), Base64.NO_WRAP or Base64.NO_PADDING)

/**
 * 이 폰의 SSH 키(ed25519). 처음 필요할 때 만들고, 32바이트 비밀 값은 [Vault]로 잠가 저장한다.
 */
class Identity(context: Context) {
    private val sp = context.getSharedPreferences("identity", Context.MODE_PRIVATE)

    val exists get() = sp.contains("seed")

    private fun seed(create: Boolean): ByteArray? {
        sp.getString("seed", null)?.let { s -> Vault.open(s)?.let { return it } }
        if (!create) return null
        val p = Ed25519PrivateKeyParameters(SecureRandom())
        val seed = p.encoded
        sp.edit().putString("seed", Vault.seal(seed)).apply()
        return seed
    }

    fun keyPair(create: Boolean = true): KeyPair? {
        val seed = seed(create) ?: return null
        val pub = Ed25519PrivateKeyParameters(seed, 0).generatePublicKey().encoded
        return KeyPair(Ed25519KeyFactory.getPublicKey(pub), Ed25519KeyFactory.getPrivateKey(seed))
    }

    /** authorized_keys에 넣을 한 줄. */
    fun publicLine(create: Boolean = true): String? {
        val kp = keyPair(create) ?: return null
        val device = (Build.MODEL ?: "android").replace(Regex("[^A-Za-z0-9._-]"), "")
        return "ssh-ed25519 " + Base64.encodeToString(kp.public.sshBlob(), Base64.NO_WRAP) + " foldmux@" + device.ifEmpty { "android" }
    }
}

/** 처음 보는 서버이거나, 저장해 둔 지문과 다른 서버. 사용자가 확인해야 이어 간다. */
class HostKeyProblem(
    val host: String,
    val port: Int,
    val keyType: String,
    val blob: ByteArray,
    /** 바뀐 경우 예전 지문. 처음이면 null. */
    val previous: String?,
) : Exception("서버 지문 확인이 필요해요") {
    val fingerprint get() = fingerprint(blob)
    val changed get() = previous != null
}

/** 믿기로 한 서버 지문. 서버 이름이 바뀌어도 그대로이게 주소:포트로 저장한다. */
class HostKeys(context: Context) {
    private val sp = context.getSharedPreferences("hostkeys", Context.MODE_PRIVATE)
    private fun id(host: String, port: Int) = "$host:$port"

    fun trust(p: HostKeyProblem) = sp.edit().putString(id(p.host, p.port), p.keyType + " " + Base64.encodeToString(p.blob, Base64.NO_WRAP)).apply()
    fun forget(host: String, port: Int) = sp.edit().remove(id(host, port)).apply()

    fun saved(host: String, port: Int): Pair<String, ByteArray>? =
        sp.getString(id(host, port), null)?.split(' ')?.takeIf { it.size == 2 }?.let { it[0] to Base64.decode(it[1], Base64.NO_WRAP) }

    /**
     * sshj에 넘기는 확인기. 맞으면 통과, 아니면 [problem]에 사유를 남기고 거절한다(거절하면 sshj가 연결을 끊는다).
     */
    inner class Verifier : HostKeyVerifier {
        var problem: HostKeyProblem? = null
            private set

        override fun verify(hostname: String, port: Int, key: PublicKey): Boolean {
            val blob = key.sshBlob()
            val type = KeyType.fromKey(key).toString()
            val saved = saved(hostname, port)
            if (saved != null && saved.second.contentEquals(blob)) return true
            problem = HostKeyProblem(hostname, port, type, blob, saved?.let { fingerprint(it.second) })
            return false
        }

        override fun findExistingAlgorithms(hostname: String, port: Int): List<String> =
            saved(hostname, port)?.let { listOf(it.first) } ?: emptyList()
    }
}
