package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.NetHost
import java.util.UUID
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/**
 * "Sign in with ChatGPT" for an open-source app that uses the user's own plan. OpenAI registers each user's copy of
 * Cardo when they agree in the browser, so there is no server, secret or developer account of Cardo in between.
 * The pages it follows are listed in docs/your-ai.md.
 */
internal class PlanAccount(private val calls: Calls, private val vault: Vault, private val nowSeconds: () -> Long) {
    private val refreshing = Mutex()

    @Volatile
    private var session: PlanSession? = null

    fun session(): PlanSession? = session ?: vault.read(Provider.CHATGPT)?.let(PlanSession::from)?.also { session = it }

    /**
     * Opens the sign-in with [browse] and waits for its answer. An account that was connected before keeps the
     * registration it has. [page] is what the browser shows at the end, after a yes or a no.
     */
    suspend fun signIn(browse: (String) -> Unit, page: (Boolean) -> String): SignIn {
        val before = session()
        val install = before?.install ?: "urn:uuid:${UUID.randomUUID()}"
        val attempt = Attempt()
        val redirect: String
        val answer = Loopback(CALLBACK, attempt.state, page).use { listener ->
            redirect = "http://127.0.0.1:${listener.port}$CALLBACK"
            browse(address(attempt, redirect, install, before))
            withTimeoutOrNull(WAIT_MILLIS) { listener.callback() }
        } ?: return SignIn.Cancelled
        answer["error"]?.let { return if (it == "access_denied") SignIn.Cancelled else SignIn.Failed(AiFailure.NOT_ELIGIBLE) }
        val issued = answer["client_id"]
        // A first sign-in names this copy of Cardo, and a later one may not rename it.
        val client = if (before == null) issued else before.client.takeIf { issued == null || issued == it }
        val code = answer["code"]
        if (client.isNullOrEmpty() || client == FIRST_TIME || code.isNullOrEmpty()) return SignIn.NotTrusted
        return try {
            exchange(attempt, redirect, install, client, code, before)
        } catch (e: AiException) {
            SignIn.Failed(e.reason)
        }
    }

    private fun address(attempt: Attempt, redirect: String, install: String, before: PlanSession?): String {
        val fields = buildMap {
            put("client_id", before?.client ?: FIRST_TIME)
            if (before == null) put("agent_name_hint", NAME)
            put("ext_agent_host_id", install)
            before?.idToken?.let { put("id_token_hint", it) }
            before?.email?.let { put("login_hint", it) }
            put("response_type", "code")
            put("redirect_uri", redirect)
            put("scope", "openid profile email offline_access resource.invoke $PLAN_SCOPE")
            put("resource", RESOURCE)
            put("state", attempt.state)
            put("nonce", attempt.nonce)
            put("code_challenge_method", "S256")
            put("code_challenge", attempt.challenge)
        }
        return "https://${NetHost.OPENAI_SIGN_IN.host}/api/accounts/authorize?" + fields.entries.joinToString("&") { (name, value) -> name + "=" + encoded(value) }
    }

    private suspend fun exchange(attempt: Attempt, redirect: String, install: String, client: String, code: String, before: PlanSession?): SignIn {
        val fields = mapOf(
            "grant_type" to "authorization_code", "client_id" to client, "code" to code, "code_verifier" to attempt.verifier,
            "redirect_uri" to redirect, "resource" to RESOURCE,
        )
        val reply = calls.send(Call.form(NetHost.OPENAI_SIGN_IN, TOKEN_PATH, fields))
        if (reply.status != 200) return SignIn.Failed(if (reply.status >= 500) AiFailure.BUSY else AiFailure.SIGN_IN_AGAIN)
        val keys = calls.send(Call.get(NetHost.OPENAI_SIGN_IN, KEYS_PATH))
        if (keys.status != 200) return SignIn.Failed(AiFailure.BUSY)
        val idToken = reply.json.optString("id_token")
        val who = identityOf(idToken, keys.json, ISSUER, client, attempt.nonce, nowSeconds()) ?: return SignIn.NotTrusted
        if (before != null && before.subject != who.subject) return SignIn.NotTrusted
        if (PLAN_SCOPE !in reply.json.optString("scope").split(' ')) return SignIn.NoPermission
        val made = PlanSession(
            client, install, who.subject, who.email, idToken, Secret(reply.json.optString("access_token")), Secret(reply.json.optString("refresh_token")),
            nowSeconds() + reply.json.optLong("expires_in"),
        )
        if (made.access.isBlank || made.refresh.isBlank) return SignIn.NotTrusted
        if (!vault.write(Provider.CHATGPT, made.json())) return SignIn.Failed(AiFailure.BAD_ANSWER)
        session = made
        return SignIn.Done(who.email)
    }

    /**
     * A token that still works, renewed when it is about to end or when [refused] is the one that OpenAI no longer takes.
     * The renewals wait for each other, because each one uses up the token of the one before. For the same reason a
     * renewal goes on to its end when the user cancels what needed it.
     */
    suspend fun access(refused: Secret? = null): Secret = refreshing.withLock {
        val now = session() ?: throw AiException(AiFailure.SIGN_IN_AGAIN)
        if (now.refresh == ENDED) throw AiException(AiFailure.SIGN_IN_AGAIN)
        if (now.access != refused && now.expiresAt - nowSeconds() > EARLY_SECONDS) now.access else withContext(NonCancellable) { renew(now) }
    }

    private suspend fun renew(now: PlanSession): Secret {
        val fields = mapOf("grant_type" to "refresh_token", "client_id" to now.client, "refresh_token" to now.refresh.reveal(), "resource" to RESOURCE)
        val reply = calls.send(Call.form(NetHost.OPENAI_SIGN_IN, TOKEN_PATH, fields))
        if (reply.status != 200) {
            when (reply.json.optJSONObject("error")?.optString("code") ?: reply.json.optString("error")) {
                // What is left keeps the registration, so that signing in again is short.
                in OVER -> keep(PlanSession(now.client, now.install, now.subject, now.email, now.idToken, ENDED, ENDED, 0))
                // OpenAI no longer knows this copy of Cardo, so the next sign-in is a first one.
                "invalid_client" -> {
                    session = null
                    vault.delete(Provider.CHATGPT)
                }
                else -> throw AiException(AiFailure.BUSY)
            }
            throw AiException(AiFailure.SIGN_IN_AGAIN)
        }
        val access = Secret(reply.json.optString("access_token"))
        if (access.isBlank) throw AiException(AiFailure.BAD_ANSWER)
        val refresh = Secret(reply.json.optString("refresh_token")).takeUnless { it.isBlank } ?: now.refresh
        val idToken = reply.json.optString("id_token").ifEmpty { now.idToken }
        keep(PlanSession(now.client, now.install, now.subject, now.email, idToken, access, refresh, nowSeconds() + reply.json.optLong("expires_in")))
        return access
    }

    private fun keep(next: PlanSession) {
        session = next
        vault.write(Provider.CHATGPT, next.json())
    }

    /** True when the session ended and only a new sign-in brings it back. */
    fun ended(): Boolean = session()?.refresh == ENDED

    /**
     * Tells OpenAI to end the session, and forgets everything about it here, whatever OpenAI says. True when it confirmed.
     * It waits for a renewal that is under way, which would otherwise bring the session back when it ends.
     */
    suspend fun disconnect(): Boolean = refreshing.withLock {
        val now = session()
        val confirmed = now == null || now.refresh == ENDED || revoke(now)
        session = null
        vault.delete(Provider.CHATGPT)
        confirmed
    }

    private suspend fun revoke(now: PlanSession): Boolean {
        val fields = mapOf("token" to now.refresh.reveal(), "token_type_hint" to "refresh_token", "client_id" to now.client)
        for (attempt in 0 until REVOKE_TRIES) {
            if (attempt > 0) delay(REVOKE_PAUSE_MILLIS)
            val status = try {
                calls.send(Call.form(NetHost.OPENAI_SIGN_IN, REVOKE_PATH, fields)).status
            } catch (_: AiException) {
                continue
            }
            if (status < 500) return status == 200
        }
        return false
    }

    internal companion object {
        const val NAME = "Cardo"
        const val FIRST_TIME = "dynamic_agent_client"
        const val PLAN_SCOPE = "chatgpt.tokens.use.direct"
        const val RESOURCE = "https://api.openai.com/v1"
        const val ISSUER = "https://auth.openai.com"
        const val CALLBACK = "/auth/callback"
        const val TOKEN_PATH = "/api/accounts/oauth/token"
        const val REVOKE_PATH = "/api/accounts/oauth/revoke"
        const val KEYS_PATH = "/.well-known/jwks.json"
        private val ENDED = Secret("ended")

        /** The errors after which the token will never work again. */
        private val OVER = setOf("invalid_grant", "invalid_refresh_token", "token_expired", "refresh_token_expired", "refresh_token_invalidated", "refresh_token_reused")
        private const val EARLY_SECONDS = 120L
        private const val WAIT_MILLIS = 10 * 60_000L
        private const val REVOKE_TRIES = 2
        private const val REVOKE_PAUSE_MILLIS = 700L
    }
}
