package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.NetHost
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

/** An account that signs every request with one key: pasted by the user, or made by OpenRouter when they agree in the browser. */
internal class KeyAccount(val provider: Provider, private val calls: Calls, private val vault: Vault) {
    @Volatile
    private var kept: Secret? = null

    fun key(): Secret? = kept ?: vault.read(provider)?.optString("key")?.let(::Secret)?.takeUnless { it.isBlank }?.also { kept = it }

    /** Keeps [key] when the provider takes it. Looking at the list of models costs nothing. */
    suspend fun connect(key: Secret): SignIn {
        val clean = Secret(key.reveal().trim())
        // A key is one word of plain letters. Anything else would break the header it travels in.
        if (!KEY.matches(clean.reveal())) return SignIn.Failed(AiFailure.SIGN_IN_AGAIN)
        val reply = try {
            calls.send(Call.get(provider.api, if (provider == Provider.OPENROUTER) KEY_INFO else MODELS, headers(provider, clean)))
        } catch (e: AiException) {
            return SignIn.Failed(e.reason)
        }
        if (reply.status != 200) return SignIn.Failed(failureOf(provider, reply))
        if (!vault.write(provider, JSONObject().put("key", clean.reveal()))) return SignIn.Failed(AiFailure.BAD_ANSWER)
        kept = clean
        return SignIn.Done(who = null)
    }

    /** OpenRouter's sign-in: the user agrees in the browser, sets a limit, and OpenRouter makes a key for this phone. */
    suspend fun signIn(browse: (String) -> Unit, page: (Boolean) -> String): SignIn {
        val attempt = Attempt()
        val answer = Loopback(CALLBACK, attempt.state, page, stateInRefusal = false).use { listener ->
            val back = "http://localhost:${listener.port}$CALLBACK"
            browse(
                "https://${NetHost.OPENROUTER.host}/auth?callback_url=${encoded(back)}&code_challenge=${attempt.challenge}&code_challenge_method=S256" +
                    "&state=${attempt.state}&key_label=${PlanAccount.NAME}&limit=$SUGGESTED_LIMIT",
            )
            withTimeoutOrNull(WAIT_MILLIS) { listener.callback() }
        } ?: return SignIn.Cancelled
        val code = answer["code"] ?: return SignIn.Cancelled
        return try {
            val body = JSONObject().put("code", code).put("code_verifier", attempt.verifier).put("code_challenge_method", "S256")
            val reply = calls.send(Call.json(provider.api, "/api/v1/auth/keys", body))
            val key = Secret(reply.json.optString("key"))
            if (reply.status != 200 || key.isBlank) SignIn.NotTrusted else connect(key)
        } catch (e: AiException) {
            SignIn.Failed(e.reason)
        }
    }

    fun disconnect() {
        kept = null
        vault.delete(provider)
    }

    internal companion object {
        const val CALLBACK = "/callback"
        const val KEY_INFO = "/api/v1/key"
        const val MODELS = "/v1/models"

        /** US dollars. OpenRouter fills it in on its page, and the user can change it there. */
        const val SUGGESTED_LIMIT = 5
        private const val WAIT_MILLIS = 10 * 60_000L
        private val KEY = Regex("[!-~]{20,512}")
    }
}

/** The one place where a key or a token goes into a request, and only to the host of its provider. */
internal fun headers(provider: Provider, secret: Secret): Map<String, String> = when (provider) {
    Provider.CLAUDE -> mapOf("x-api-key" to secret.reveal(), "anthropic-version" to "2026-10-21")
    // The two others only tell OpenRouter's own statistics which app this is, so they are left out.
    Provider.CHATGPT, Provider.OPENAI, Provider.OPENROUTER -> mapOf("Authorization" to "Bearer ${secret.reveal()}")
}
