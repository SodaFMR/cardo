package io.github.sodafmr.cardo.net.ai

import android.content.Context
import io.github.sodafmr.cardo.net.FakeChoices
import io.github.sodafmr.cardo.net.FakeServer
import io.github.sodafmr.cardo.net.Gate
import io.github.sodafmr.cardo.net.NetMode
import java.io.File
import java.net.HttpURLConnection
import java.net.URI
import java.net.URL
import java.net.URLDecoder
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.Signature
import java.security.interfaces.RSAPublicKey
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlin.concurrent.thread
import org.json.JSONArray
import org.json.JSONObject
import org.robolectric.RuntimeEnvironment

/** Made up, and shaped like no real key. */
val FAKE_KEY = Secret("made-up-key-for-tests-0001")

internal class MemoryKey : VaultKey {
    private var key: SecretKey? = null

    override fun find() = key

    override fun create(): SecretKey = KeyGenerator.getInstance("AES").apply { init(256) }.generateKey().also { key = it }

    override fun delete() {
        key = null
    }
}

/** An account whose provider is a [FakeServer]. The parts that are kept on the phone are real files in a test folder. */
internal class Bench(val server: FakeServer = FakeServer(), var now: Instant = Instant.parse("2026-12-22T12:00:00Z")) : AutoCloseable {
    val context: Context = RuntimeEnvironment.getApplication()
    val folder = File(context.noBackupFilesDir, "ai-test").apply { deleteRecursively() }
    private val keys = Provider.entries.associateWith { MemoryKey() }
    val choices = FakeChoices(NetMode.YOUR_AI)
    val vault = Vault(folder) { keys.getValue(it) }
    val calls = Calls(Gate(choices, server::connect), "Cardo/test")
    val clock: Clock = object : Clock() {
        override fun getZone() = ZoneOffset.UTC

        override fun withZone(zone: java.time.ZoneId) = this

        override fun instant() = now
    }

    fun account() = AiAccount(calls, vault, context.getSharedPreferences("ai", Context.MODE_PRIVATE), clock)

    override fun close() = server.close()
}

/** The pages of OpenAI's sign-in, played by a [FakeServer] and a browser that says yes. */
internal class FakeOpenAi(private val bench: Bench) {
    private val pair: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    private val stranger: KeyPair = KeyPairGenerator.getInstance("RSA").apply { initialize(2048) }.generateKeyPair()
    val authorized = mutableListOf<Map<String, String>>()
    val exchanges get() = bench.server.requests.zip(bench.server.bodies).filter { "/oauth/token" in it.first }.map { form(it.second) }
    var access = 0

    // What goes wrong in a test.
    var issued: String? = "oaiapp_test"
    var scope = "openid profile email offline_access resource.invoke chatgpt.tokens.use.direct"
    var claims: (JSONObject) -> Unit = {}
    var algorithm = "RS256"
    var signedByStranger = false
    var refresh: (Map<String, String>) -> FakeServer.Answer? = { null }

    init {
        val public = pair.public as RSAPublicKey
        val key = JSONObject().put("kty", "RSA").put("use", "sig").put("alg", "RS256").put("kid", "one").put("n", url64(public.modulus.toByteArray().dropWhile { it == 0.toByte() }.toByteArray())).put("e", url64(public.publicExponent.toByteArray()))
        bench.server.on("/.well-known/jwks.json", FakeServer.Answer(JSONObject().put("keys", JSONArray().put(key)).toString().toByteArray()))
        bench.server.onBody("/oauth/token") { body ->
            val fields = form(body)
            if (fields["grant_type"] == "refresh_token") refresh(fields) ?: tokens(idToken = null) else tokens(idToken(fields.getValue("client_id")))
        }
        bench.server.on("/oauth/revoke", FakeServer.Answer(ByteArray(0)))
        bench.server.on("api.openai.com/v1/models", FakeServer.Answer("""{"models":[{"slug":"hidden","display_name":"Hidden","visibility":"hide"},{"slug":"gpt-6.2-sol","display_name":"GPT-6.2 Sol","visibility":"list"},{"slug":"gpt-6-luna","display_name":"GPT-6 Luna","visibility":"list"}]}""".toByteArray()))
    }

    private fun tokens(idToken: String?): FakeServer.Answer {
        access++
        val json = JSONObject().put("access_token", "access-$access").put("refresh_token", "refresh-$access").put("token_type", "Bearer").put("expires_in", 3600).put("scope", scope).putOpt("id_token", idToken)
        return FakeServer.Answer(json.toString().toByteArray())
    }

    private fun idToken(client: String): String {
        val body = JSONObject().put("iss", "https://auth.openai.com").put("aud", JSONArray().put(client)).put("sub", "user-1").put("email", "someone@example.com")
            .put("nonce", authorized.last()["nonce"]).put("exp", bench.now.epochSecond + 3600).also(claims)
        val text = url64(JSONObject().put("alg", algorithm).put("kid", "one").toString().toByteArray()) + "." + url64(body.toString().toByteArray())
        val signature = Signature.getInstance("SHA256withRSA").run {
            initSign((if (signedByStranger) stranger else pair).private)
            update(text.toByteArray())
            sign()
        }
        return "$text.${url64(signature)}"
    }

    /** A browser whose user agrees. */
    val agrees: (String) -> Unit = { address -> callback(address) { fields -> mapOf("code" to "code-1", "scope" to scope, "state" to fields.getValue("state")) + (issued?.let { mapOf("client_id" to it) } ?: emptyMap()) } }

    fun callback(address: String, answer: (Map<String, String>) -> Map<String, String>) {
        val fields = form(URI(address).rawQuery)
        authorized += fields
        visit(fields.getValue("redirect_uri") + "?" + answer(fields).entries.joinToString("&") { it.key + "=" + encoded(it.value) })
    }

    companion object {
        /** Opens an address like a browser does, on another thread. */
        fun visit(address: String) {
            thread { runCatching { status(address) } }
        }

        fun status(address: String): Int = (URL(address).openConnection() as HttpURLConnection).run { responseCode.also { disconnect() } }

        fun form(text: String): Map<String, String> = text.split('&').associate { it.substringBefore('=') to URLDecoder.decode(it.substringAfter('='), "UTF-8") }
    }
}
