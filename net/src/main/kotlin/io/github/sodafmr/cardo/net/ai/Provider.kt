package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.NetHost

/**
 * The accounts Cardo can use. Each one belongs to the user, who pays for it. [label] is the name shown in "Sent to",
 * [usagePage] is where the provider shows what was used and sets the limits, and [keysPage] is where a key is made.
 */
enum class Provider(val label: String, internal val api: NetHost, private val signIn: NetHost?, val usagePage: String, val keysPage: String?) {
    CHATGPT("ChatGPT", NetHost.OPENAI, NetHost.OPENAI_SIGN_IN, "https://chatgpt.com/settings/usage", null),
    OPENROUTER("OpenRouter", NetHost.OPENROUTER, null, "https://openrouter.ai/activity", "https://openrouter.ai/settings/keys"),
    OPENAI("OpenAI", NetHost.OPENAI, null, "https://platform.openai.com/settings/organization/limits", "https://platform.openai.com/api-keys"),
    CLAUDE("Claude", NetHost.CLAUDE, null, "https://platform.claude.com/settings/limits", "https://platform.claude.com/settings/keys"),
    ;

    /** Every host this account needs, for the text the user agrees to. */
    val hosts: Set<String> get() = setOfNotNull(api.host, signIn?.host)

    /** Connected with a key that the user pastes, and not in the browser. */
    val takesKey: Boolean get() = this == OPENAI || this == CLAUDE
}

/** A key or a token. As text it is empty of content; only [reveal] gives it, and only the request that needs it asks. */
class Secret(private val value: String) {
    fun reveal(): String = value

    val isBlank: Boolean get() = value.isBlank()

    override fun equals(other: Any?) = other is Secret && other.value == value

    override fun hashCode() = 0

    override fun toString() = "Secret"
}

/** Why the user's AI did not answer. */
enum class AiFailure {
    /** The phone has no connection, or the provider does not answer the call. */
    NO_CONNECTION,

    /** The provider was connected and went silent, or took too long. */
    TIMEOUT,

    /** The sign-in ended or the key no longer works. */
    SIGN_IN_AGAIN,

    /** The account, its plan or its region cannot be used like this. */
    NOT_ELIGIBLE,

    /** The provider says that a limit was reached. */
    LIMIT_REACHED,

    /** The account has no credit left. */
    NO_CREDIT,

    /** The limit of requests a day that the user set in Cardo. */
    DAILY_LIMIT,

    /** The provider refused to answer this. */
    DECLINED,

    /** The provider has too much to do. */
    BUSY,

    /** The chosen model does not exist for this account. */
    NO_MODEL,

    /** An answer that breaks the rules, or that broke off. */
    BAD_ANSWER,

    /** The user has this switched off. */
    OFF,
}

/** Ends a call to a provider. It has a reason from the list and nothing that was sent or received. */
open class AiException(val reason: AiFailure) : java.io.IOException(reason.name)
