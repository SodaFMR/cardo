package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.RemoteText
import java.util.Base64
import org.json.JSONArray
import org.json.JSONObject

/** How a request is written for one provider, and how its stream is read. */
internal interface Wire {
    fun call(request: AiRequest, model: String, secret: Secret, web: Boolean): Call

    fun reader(): Reader

    companion object {
        fun of(provider: Provider): Wire = if (provider == Provider.CLAUDE) MessagesWire else ResponsesWire(provider)
    }
}

/** Reads one answer. Anything it does not know is skipped, because the providers add events without notice. */
internal abstract class Reader {
    private val raw = StringBuilder()
    private val sources = mutableSetOf<String>()
    private var writing = 0
    private var searching = false
    private var proposals = 0

    /** True after the event that ends a good answer. */
    var ended = false
        protected set

    /** The answer stopped before its end, by a limit of the provider or of Cardo. */
    var cut = false
        protected set
    var declined = false
        protected set

    /** What the provider said in the middle of the stream. */
    var failure: JSONObject? = null
        protected set
    var inputTokens = 0
        protected set
    var outputTokens = 0
        protected set

    val hasText get() = raw.isNotBlank()

    /** The last form of the text, with what [ModelText] held back. */
    fun text(): ModelText = ModelText.of(raw.toString(), finished = true)

    /** False when nothing more should be read. */
    fun take(event: JSONObject, out: (AiEvent) -> Unit): Boolean {
        read(event, out)
        return !ended && !cut && !declined && failure == null
    }

    protected abstract fun read(event: JSONObject, out: (AiEvent) -> Unit)

    protected fun said(delta: String, out: (AiEvent) -> Unit) {
        if (delta.isEmpty()) return
        raw.append(delta)
        // The end of a word is held back until the next one begins, so nothing changes in between.
        if (delta.any { it.isWhitespace() }) out(AiEvent.Text(ModelText.of(raw.toString(), finished = false)))
        if (raw.length >= ModelText.MAX_LENGTH) cut = true
    }

    protected fun wrote(characters: Int, out: (AiEvent) -> Unit) {
        val before = writing / WRITING_STEP
        writing += characters
        if (writing / WRITING_STEP != before) out(AiEvent.Writing(writing))
    }

    protected fun searches(out: (AiEvent) -> Unit) {
        if (!searching) out(AiEvent.Searching)
        searching = true
    }

    protected fun source(title: String, url: String, out: (AiEvent) -> Unit) {
        if (url.startsWith("https://") && url.length <= MAX_ADDRESS && sources.size < MAX_SOURCES && sources.add(url)) out(AiEvent.Source(RemoteText(title), url))
    }

    protected fun proposes(tool: String, arguments: String, out: (AiEvent) -> Unit) {
        if (++proposals > MAX_PROPOSALS) cut = true else out(AiEvent.Proposed(tool, arguments))
    }

    private companion object {
        const val WRITING_STEP = 500
        const val MAX_ADDRESS = 2_000
        const val MAX_SOURCES = 8
        const val MAX_PROPOSALS = 12
    }
}

/** The Responses API: the ChatGPT plan, an OpenAI key, and OpenRouter, which speaks the same language. */
internal class ResponsesWire(private val provider: Provider) : Wire {
    override fun call(request: AiRequest, model: String, secret: Secret, web: Boolean): Call {
        val input = JSONArray()
        request.turns.forEachIndexed { index, turn ->
            val picture = request.picture?.takeIf { index == request.turns.lastIndex }
            val content: Any = if (picture == null) turn.text else JSONArray()
                .put(JSONObject().put("type", "input_text").put("text", turn.text))
                .put(JSONObject().put("type", "input_image").put("detail", "auto").put("image_url", "data:image/jpeg;base64," + Base64.getEncoder().encodeToString(picture)))
            input.put(JSONObject().put("role", if (turn.fromUser) "user" else "assistant").put("content", content))
        }
        val body = JSONObject().put("model", model).put("instructions", request.instructions).put("input", input).put("store", false).put("stream", true)
            .put("reasoning", JSONObject().put("effort", request.budget.effort))
        // The plan takes no limit of tokens, so Cardo closes the stream itself when the text gets too long.
        if (provider != Provider.CHATGPT) body.put("max_output_tokens", request.budget.tokens)
        val functions = request.tools.map {
            JSONObject().put("type", "function").put("name", it.name).put("description", it.description).put("parameters", JSONObject(it.parameters)).put("strict", false)
        }
        val tools = JSONArray()
        when {
            functions.isEmpty() -> Unit
            // The plan wants the functions of an app in one named group.
            provider == Provider.CHATGPT -> tools.put(JSONObject().put("type", "namespace").put("name", "phone").put("description", "What Cardo can do on this phone after the user agrees.").put("tools", JSONArray(functions)))
            else -> functions.forEach(tools::put)
        }
        if (web) tools.put(JSONObject().put("type", if (provider == Provider.OPENROUTER) "openrouter:web_search" else "web_search"))
        if (tools.length() > 0) body.put("tools", tools)
        return Call.json(provider.api, if (provider == Provider.OPENROUTER) "/api/v1/responses" else "/v1/responses", body, headers(provider, secret) + STREAM)
    }

    override fun reader(): Reader = object : Reader() {
        private val calls = mutableSetOf<String>()

        override fun read(event: JSONObject, out: (AiEvent) -> Unit) {
            when (event.optString("type")) {
                "response.output_text.delta", "response.content_part.delta" -> said(event.optString("delta"), out)
                "response.function_call_arguments.delta" -> wrote(event.optString("delta").length, out)
                "response.refusal.delta", "response.refusal.done" -> declined = true
                "response.output_item.added" -> if (event.optJSONObject("item").isSearch) searches(out)
                "response.output_item.done" -> event.optJSONObject("item")?.let { item(it, out) }
                "response.completed", "response.done" -> {
                    count(event)
                    ended = true
                }
                "response.incomplete" -> {
                    count(event)
                    cut = true
                }
                "response.failed" -> failure = event.optJSONObject("response") ?: JSONObject()
                "error" -> failure = event
            }
        }

        private fun item(item: JSONObject, out: (AiEvent) -> Unit) {
            when {
                item.isSearch -> searches(out)
                item.optString("type") == "function_call" -> if (calls.add(item.optString("call_id"))) proposes(item.optString("name"), item.optString("arguments"), out)
                item.optString("type") == "message" -> for (part in item.optJSONArray("content").objects()) {
                    if (part.optString("type") == "refusal") declined = true
                    for (note in part.optJSONArray("annotations").objects()) {
                        if (note.optString("type") == "url_citation") source(note.optString("title"), note.optString("url"), out)
                    }
                }
            }
        }

        private fun count(event: JSONObject) {
            val usage = event.optJSONObject("response")?.optJSONObject("usage") ?: return
            inputTokens = usage.optInt("input_tokens")
            outputTokens = usage.optInt("output_tokens")
        }
    }

    private val JSONObject?.isSearch get() = this != null && "web_search" in optString("type")
}

/** The Messages API of Claude. */
internal object MessagesWire : Wire {
    override fun call(request: AiRequest, model: String, secret: Secret, web: Boolean): Call {
        val messages = JSONArray()
        request.turns.forEachIndexed { index, turn ->
            val picture = request.picture?.takeIf { index == request.turns.lastIndex }
            val content: Any = if (picture == null) turn.text else JSONArray()
                .put(
                    JSONObject().put("type", "image")
                        .put("source", JSONObject().put("type", "base64").put("media_type", "image/jpeg").put("data", Base64.getEncoder().encodeToString(picture))),
                )
                .put(JSONObject().put("type", "text").put("text", turn.text))
            messages.put(JSONObject().put("role", if (turn.fromUser) "user" else "assistant").put("content", content))
        }
        val body = JSONObject().put("model", model).put("system", request.instructions).put("messages", messages).put("max_tokens", request.budget.tokens).put("stream", true)
            .put("output_config", JSONObject().put("effort", request.budget.effort))
        val tools = JSONArray()
        for (tool in request.tools) tools.put(JSONObject().put("name", tool.name).put("description", tool.description).put("input_schema", JSONObject(tool.parameters)))
        if (web) tools.put(JSONObject().put("type", "web_search_20250305").put("name", "web_search").put("max_uses", MAX_SEARCHES))
        if (tools.length() > 0) body.put("tools", tools)
        return Call.json(Provider.CLAUDE.api, "/v1/messages", body, headers(Provider.CLAUDE, secret) + STREAM)
    }

    override fun reader(): Reader = object : Reader() {
        private var tool: String? = null
        private val arguments = StringBuilder()
        private val calls = mutableSetOf<String>()
        private val waiting = mutableListOf<Pair<String, String>>()
        private var stop = ""

        override fun read(event: JSONObject, out: (AiEvent) -> Unit) {
            when (event.optString("type")) {
                "message_start" -> event.optJSONObject("message")?.optJSONObject("usage")?.let { inputTokens = it.optInt("input_tokens") }
                "content_block_start" -> event.optJSONObject("content_block")?.let { block ->
                    tool = null
                    arguments.clear()
                    when (block.optString("type")) {
                        "text" -> said(block.optString("text"), out)
                        "tool_use" -> if (calls.add(block.optString("id"))) tool = block.optString("name")
                        "server_tool_use", "web_search_tool_result" -> searches(out)
                    }
                }
                "content_block_delta" -> event.optJSONObject("delta")?.let { delta(it, out) }
                "content_block_stop" -> {
                    tool?.let { waiting += it to arguments.toString().ifEmpty { "{}" } }
                    tool = null
                }
                "message_delta" -> {
                    stop = event.optJSONObject("delta")?.optString("stop_reason").orEmpty().ifEmpty { stop }
                    event.optJSONObject("usage")?.let {
                        outputTokens = it.optInt("output_tokens")
                        inputTokens = it.optInt("input_tokens", inputTokens)
                    }
                }
                "message_stop" -> when (stop) {
                    "tool_use" -> {
                        // Only an answer that ends like this has whole calls in it.
                        waiting.forEach { (name, written) -> proposes(name, written, out) }
                        ended = true
                    }
                    "end_turn", "stop_sequence" -> ended = true
                    "refusal" -> declined = true
                    else -> cut = true
                }
                "error" -> failure = event
            }
        }

        private fun delta(delta: JSONObject, out: (AiEvent) -> Unit) {
            when (delta.optString("type")) {
                "text_delta" -> said(delta.optString("text"), out)
                "input_json_delta" -> if (tool != null) {
                    val part = delta.optString("partial_json")
                    arguments.append(part)
                    wrote(part.length, out)
                }
                "citations_delta" -> delta.optJSONObject("citation")?.let { source(it.optString("title"), it.optString("url"), out) }
            }
        }
    }

    private const val MAX_SEARCHES = 3
}

/** Without compression, so that each piece arrives when it is written. */
private val STREAM = mapOf("Accept" to "text/event-stream", "Accept-Encoding" to "identity")
