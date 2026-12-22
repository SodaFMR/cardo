package io.github.sodafmr.cardo.net.ai

import org.json.JSONObject

/** A model of the account. The prices are US dollars for a million tokens, null when the account does not pay by use. */
data class AiModel(val id: String, val name: String, val inputPrice: Double? = null, val outputPrice: Double? = null)

/** The list of a provider, the first one being what Cardo uses until the user chooses. */
internal fun modelsOf(provider: Provider, json: JSONObject): List<AiModel> = when (provider) {
    // The order is the one of ChatGPT.
    Provider.CHATGPT -> json.optJSONArray("models").objects().filter { it.optString("visibility") == "list" }
        .map { AiModel(it.optString("slug"), it.optString("display_name").ifEmpty { it.optString("slug") }) }

    Provider.OPENAI -> json.optJSONArray("data").objects().map { it.optString("id") }.filter(GENERAL::matches)
        .sortedWith(compareBy<String> { id -> KNOWN.indexOfFirst { it.id == id }.let { if (it < 0) KNOWN.size else it } }.thenByDescending { it })
        .map { id -> KNOWN.firstOrNull { it.id == id } ?: AiModel(id, id) }

    Provider.CLAUDE -> json.optJSONArray("data").objects()
        // Cardo says how much effort an answer deserves, which the oldest models do not understand.
        .filter { it.optJSONObject("capabilities")?.optJSONObject("effort")?.optBoolean("supported") == true }
        .map { info -> KNOWN.firstOrNull { it.id == info.optString("id") } ?: AiModel(info.optString("id"), info.optString("display_name")) }
        .sortedBy { if (it.id == KNOWN_CLAUDE) 0 else 1 }

    Provider.OPENROUTER -> json.optJSONArray("data").objects()
        .filter { info -> ":batch" !in info.optString("id") && info.optJSONArray("supported_parameters").let { list -> list != null && (0 until list.length()).any { list.optString(it) == "tools" } } }
        .map { info ->
            val pricing = info.optJSONObject("pricing")
            fun price(name: String) = pricing?.optString(name)?.toDoubleOrNull()?.takeIf { it >= 0 }?.times(1_000_000)
            AiModel(info.optString("id"), info.optString("name"), price("prompt"), price("completion"))
        }
        .sortedBy { model -> ROUTER_FIRST.indexOf(model.id).let { if (it < 0) ROUTER_FIRST.size else it } }
}.filter { it.id.isNotBlank() && it.id.length <= 200 }

private const val KNOWN_CLAUDE = "claude-sonnet-5-6"

/** Text models of OpenAI for general use, without the ones for speech, pictures or one trade. */
private val GENERAL = Regex("gpt-\\d+(?:\\.\\d+)?(?:-(?:astra|sol|terra|luna|mini))?")
private val ROUTER_FIRST = listOf("openai/gpt-6.2-sol", "anthropic/claude-sonnet-5.6", "openai/gpt-6-luna", "anthropic/claude-haiku-5.5", "openrouter/auto", "openrouter/free")

/** The prices of the providers' pages on 22 December 2026, for the estimate on the account screen. */
private val KNOWN = listOf(
    AiModel("gpt-6.2-sol", "GPT-6.2 Sol", 2.0, 10.0),
    AiModel("gpt-6.1-terra", "GPT-6.1 Terra", 1.0, 5.0),
    AiModel("gpt-6-luna", "GPT-6 Luna", 0.1, 0.5),
    AiModel("gpt-6.3-astra", "GPT-6.3 Astra", 8.0, 40.0),
    AiModel(KNOWN_CLAUDE, "Claude Sonnet 5.6", 2.0, 10.0),
    AiModel("claude-haiku-5-5", "Claude Haiku 5.5", 0.1, 0.5),
    AiModel("claude-opus-5-6", "Claude Opus 5.6", 4.0, 20.0),
    AiModel("claude-fable-5-2", "Claude Fable 5.2", 8.0, 40.0),
)
