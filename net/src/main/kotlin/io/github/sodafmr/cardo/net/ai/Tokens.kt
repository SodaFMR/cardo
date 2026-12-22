package io.github.sodafmr.cardo.net.ai

import org.json.JSONObject

/** The user's session with the ChatGPT plan, as it is kept in the [Vault]. */
internal class PlanSession(
    /** What OpenAI calls this copy of Cardo. It is made for the user at the first sign-in. */
    val client: String,
    /** A random name for this phone. It says nothing about the phone. */
    val install: String,
    val subject: String,
    val email: String?,
    val idToken: String?,
    val access: Secret,
    val refresh: Secret,
    val expiresAt: Long,
) {
    fun json(): JSONObject = JSONObject().put("client", client).put("install", install).put("subject", subject).putOpt("email", email).putOpt("idToken", idToken)
        .put("access", access.reveal()).put("refresh", refresh.reveal()).put("expiresAt", expiresAt)

    override fun toString() = "PlanSession"

    companion object {
        fun from(record: JSONObject): PlanSession? = PlanSession(
            record.optString("client"), record.optString("install"), record.optString("subject"), record.optString("email").ifEmpty { null },
            record.optString("idToken").ifEmpty { null }, Secret(record.optString("access")), Secret(record.optString("refresh")), record.optLong("expiresAt"),
        ).takeUnless { it.client.isEmpty() || it.access.isBlank || it.refresh.isBlank }
    }
}

/** What happened to a sign-in, and what the screen says about it. */
sealed interface SignIn {
    /** Connected. [who] is the address of the account when the provider gives one. */
    data class Done(val who: String?) : SignIn {
        override fun toString() = "Done"
    }

    /** The user said no in the browser, or closed it. */
    data object Cancelled : SignIn

    /** Signed in, but without the permission to use the plan. */
    data object NoPermission : SignIn

    /** The answer was not for this attempt, or could not be checked. Nothing was kept. */
    data object NotTrusted : SignIn

    data class Failed(val reason: AiFailure) : SignIn
}
