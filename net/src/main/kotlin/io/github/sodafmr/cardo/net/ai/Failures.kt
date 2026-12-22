package io.github.sodafmr.cardo.net.ai

import org.json.JSONObject

/** What an answer that is not a stream means, by its status and by the codes in the pages of each provider. */
internal fun failureOf(provider: Provider, reply: Reply): AiFailure = failureOf(provider, reply.status, reply.json)

/** The same for an error in the middle of a stream, which has no status. */
internal fun failureOf(provider: Provider, status: Int, body: JSONObject): AiFailure {
    val error = body.optJSONObject("error") ?: body
    val code = error.optString("code").ifEmpty { error.optString("type") }
    val known = if (provider == Provider.CLAUDE) claude(error) else CODES[body.optString("error_type")] ?: CODES[error.optJSONObject("metadata")?.optString("error_type")] ?: CODES[code]
    return known ?: when (status) {
        401 -> AiFailure.SIGN_IN_AGAIN
        402 -> AiFailure.NO_CREDIT
        403 -> if (provider == Provider.OPENROUTER) AiFailure.LIMIT_REACHED else AiFailure.NOT_ELIGIBLE
        404 -> AiFailure.NO_MODEL
        408, 504 -> AiFailure.TIMEOUT
        409, 429, in 500..599 -> AiFailure.BUSY
        else -> AiFailure.BAD_ANSWER
    }
}

private fun claude(error: JSONObject): AiFailure? = when (error.optString("type")) {
    "authentication_error" -> AiFailure.SIGN_IN_AGAIN
    "billing_error" -> AiFailure.NO_CREDIT
    "permission_error" -> AiFailure.NOT_ELIGIBLE
    "not_found_error" -> AiFailure.NO_MODEL
    "rate_limit_error" -> if (error.optJSONObject("details")?.optString("error_code") == "enforced_spend_limit_reached") AiFailure.LIMIT_REACHED else AiFailure.BUSY
    "overloaded_error", "api_error" -> AiFailure.BUSY
    "timeout_error" -> AiFailure.TIMEOUT
    // The limit that the user set has no code of its own, only this beginning.
    "invalid_request_error" -> AiFailure.LIMIT_REACHED.takeIf { error.optString("message").startsWith("You have reached your specified") }
    else -> null
}

private val CODES = mapOf(
    "subscription_sharing_user_not_eligible" to AiFailure.NOT_ELIGIBLE,
    "subscription_sharing_usage_limit_exceeded" to AiFailure.LIMIT_REACHED,
    "subscription_sharing_usage_unavailable" to AiFailure.BUSY,
    "subscription_sharing_route_not_supported" to AiFailure.NOT_ELIGIBLE,
    "subscription_sharing_invalid_user" to AiFailure.SIGN_IN_AGAIN,
    "subscription_sharing_user_unavailable" to AiFailure.BUSY,
    "chatpass_v2_scope_not_authorized" to AiFailure.NOT_ELIGIBLE,
    "chatpass_v2_invalid_authorization_context" to AiFailure.NOT_ELIGIBLE,
    "invalid_api_key" to AiFailure.SIGN_IN_AGAIN,
    "model_not_found" to AiFailure.NO_MODEL,
    "credit_balance_exhausted" to AiFailure.NO_CREDIT,
    "insufficient_quota" to AiFailure.NO_CREDIT,
    "organization_spend_limit_exceeded" to AiFailure.LIMIT_REACHED,
    "project_spend_limit_exceeded" to AiFailure.LIMIT_REACHED,
    "api_key_spend_limit_exceeded" to AiFailure.LIMIT_REACHED,
    "organization_usage_limit_exceeded" to AiFailure.LIMIT_REACHED,
    "slow_down" to AiFailure.BUSY,
    "rate_limit_exceeded" to AiFailure.BUSY,
    "server_is_overloaded" to AiFailure.BUSY,
    "server_error" to AiFailure.BUSY,
    // OpenRouter's own names, which are more exact than the codes next to them.
    "authentication" to AiFailure.SIGN_IN_AGAIN,
    "payment_required" to AiFailure.NO_CREDIT,
    "permission_denied" to AiFailure.LIMIT_REACHED,
    "provider_overloaded" to AiFailure.BUSY,
    "provider_unavailable" to AiFailure.BUSY,
    "content_policy_violation" to AiFailure.DECLINED,
    "refusal" to AiFailure.DECLINED,
    "not_found" to AiFailure.NO_MODEL,
    "timeout" to AiFailure.TIMEOUT,
)
