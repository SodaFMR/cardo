package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.FakeServer
import io.github.sodafmr.cardo.net.FakeServer.Answer
import io.github.sodafmr.cardo.net.FakeServer.Stream
import io.github.sodafmr.cardo.net.NetMode
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.json.JSONArray
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Whole conversations with each provider, played by a server that writes what the providers' pages show. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class AiAccountTest {
    private val bench = Bench()
    private val server = bench.server
    private val openAi = FakeOpenAi(bench)

    @After
    fun close() = bench.close()

    // ---- the streams -------------------------------------------------------------------------------------------------

    private fun sse(vararg events: String) = events.asSequence().map { "event: x\ndata: $it\n\n" }

    private fun said(text: String) = """{"type":"response.output_text.delta","item_id":"msg_1","output_index":0,"content_index":0,"delta":${JSONObject.quote(text)}}"""

    private val completed = """{"type":"response.completed","response":{"id":"resp_1","status":"completed","usage":{"input_tokens":120,"output_tokens":30,"total_tokens":150}}}"""

    private fun called(id: String, name: String, arguments: String) =
        """{"type":"response.output_item.done","output_index":1,"item":{"type":"function_call","id":"fc_$id","call_id":"$id","name":"$name","arguments":${JSONObject.quote(arguments)}}}"""

    private fun claude(vararg blocks: Pair<String, List<String>>, stop: String) = sse(
        """{"type":"message_start","message":{"id":"msg_1","type":"message","role":"assistant","content":[],"stop_reason":null,"usage":{"input_tokens":472,"output_tokens":2}}}""",
        """{"type":"ping"}""",
        *blocks.flatMapIndexed { index, (start, deltas) ->
            listOf("""{"type":"content_block_start","index":$index,"content_block":$start}""") + deltas.map { """{"type":"content_block_delta","index":$index,"delta":$it}""" } + """{"type":"content_block_stop","index":$index}"""
        }.toTypedArray(),
        """{"type":"message_delta","delta":{"stop_reason":"$stop","stop_sequence":null},"usage":{"output_tokens":89}}""",
        """{"type":"message_stop"}""",
    )

    // ---- the accounts ------------------------------------------------------------------------------------------------

    private fun plan(): AiAccount = bench.account().also { runBlocking { assertTrue(it.signIn(Provider.CHATGPT, openAi.agrees) { "" } is SignIn.Done) } }

    private fun withKey(provider: Provider): AiAccount {
        when (provider) {
            Provider.CLAUDE -> server.on("anthropic.com/v1/models", Answer("""{"data":[{"type":"model","id":"claude-opus-5-6","display_name":"Claude Opus 5.6","capabilities":{"effort":{"supported":true}}},{"type":"model","id":"claude-sonnet-5-6","display_name":"Claude Sonnet 5.6","capabilities":{"effort":{"supported":true}}},{"type":"model","id":"claude-haiku-4-5","display_name":"Claude Haiku 4.5","capabilities":{"effort":{"supported":false}}}]}""".toByteArray()))
            Provider.OPENROUTER -> {
                server.on("/api/v1/key", Answer("""{"data":{"label":"Cardo","limit":5,"limit_remaining":3.5,"usage":1.5,"usage_monthly":1.25,"is_free_tier":false}}""".toByteArray()))
                server.on("/api/v1/models", Answer("""{"data":[{"id":"acme/one","name":"One","supported_parameters":["tools"],"pricing":{"prompt":"0.000001","completion":"0.000002"}},{"id":"openai/gpt-6.2-sol","name":"GPT-6.2 Sol","supported_parameters":["tools"],"pricing":{"prompt":"0.000002","completion":"0.00001"}},{"id":"acme/mute","name":"Mute","supported_parameters":[],"pricing":{}}]}""".toByteArray()))
            }
            else -> {
                server.forget("api.openai.com/v1/models")
                server.on("api.openai.com/v1/models", Answer("""{"object":"list","data":[{"id":"gpt-6-luna","object":"model"},{"id":"gpt-realtime-2.1"},{"id":"gpt-6.2-sol"},{"id":"text-embedding-3-small"}]}""".toByteArray()))
            }
        }
        return bench.account().also { runBlocking { assertTrue(it.useKey(provider, FAKE_KEY) is SignIn.Done) } }
    }

    private fun ask(account: AiAccount, request: AiRequest = question): List<AiEvent> = runBlocking { withTimeout(15_000) { account.ask(request).toList() } }

    private fun List<AiEvent>.text() = filterIsInstance<AiEvent.Text>().lastOrNull()?.soFar?.shown

    private val note = AiTool("create_note", "Writes a note.", """{"type":"object","additionalProperties":false,"properties":{"text":{"type":"string"}},"required":["text"]}""")
    private val question = AiRequest("Be brief.", listOf(AiTurn(true, "Hello"), AiTurn(false, "Hi."), AiTurn(true, "Why is the sky blue?")), listOf(note))

    private fun lastBody(part: String): JSONObject = JSONObject(server.bodies[server.requests.indexOfLast { part in it }])

    private fun lastHeaders(part: String) = server.headers[server.requests.indexOfLast { part in it }]

    // ---- an answer from each provider ----------------------------------------------------------------------------------

    @Test
    fun `the plan answers, and the request has only what the plan accepts`() {
        val account = plan()
        server.on("/v1/responses", Stream(sse("""{"type":"response.created","response":{}}""", said("Blue light "), said("scatters more. "), said("That is why."), completed)))
        val events = ask(account)
        assertEquals("Blue light scatters more. That is why.", events.text())
        assertEquals(AiEvent.Done(complete = true), events.last())
        val body = lastBody("/v1/responses")
        assertEquals(setOf("model", "instructions", "input", "store", "stream", "reasoning", "tools"), body.keys().asSequence().toSet())
        assertEquals("gpt-6.2-sol", body.getString("model"))
        assertFalse(body.getBoolean("store"))
        assertTrue(body.getBoolean("stream"))
        val group = body.getJSONArray("tools").getJSONObject(0)
        assertEquals("namespace", group.getString("type"))
        assertEquals("create_note", group.getJSONArray("tools").getJSONObject(0).getString("name"))
        assertEquals(listOf("user", "assistant", "user"), body.getJSONArray("input").objects().map { it.getString("role") })
        assertEquals("Bearer access-1", lastHeaders("/v1/responses")["authorization"])
        assertEquals("Cardo/test", lastHeaders("/v1/responses")["user-agent"])
        val now = checkNotNull(account.connection.value)
        assertEquals("1, 1, 150", listOf(now.requestsToday, now.requestsThisMonth, now.tokensThisMonth).joinToString())
        assertNull(now.estimateThisMonth)
    }

    @Test
    fun `an OpenAI key answers, with plain functions and a limit of tokens`() {
        val account = withKey(Provider.OPENAI)
        server.on("/v1/responses", Stream(sse(said("Because."), completed)))
        assertEquals("Because.", ask(account).text())
        val body = lastBody("/v1/responses")
        assertEquals("function", body.getJSONArray("tools").getJSONObject(0).getString("type"))
        assertTrue(body.getInt("max_output_tokens") > 0)
        assertEquals("Bearer ${FAKE_KEY.reveal()}", lastHeaders("/v1/responses")["authorization"])
        // 120 tokens at 2 dollars a million and 30 at 10.
        assertEquals(0.00054, checkNotNull(account.connection.value?.estimateThisMonth), 0.000001)
    }

    @Test
    fun `OpenRouter answers with both names of its events`() {
        val account = withKey(Provider.OPENROUTER)
        assertEquals("openai/gpt-6.2-sol", account.connection.value?.model?.id)
        server.on("/api/v1/responses", Stream(sse(
            """{"type":"response.content_part.delta","delta":"Because."}""",
            """{"type":"response.done","response":{"status":"completed","usage":{"input_tokens":12,"output_tokens":45}}}""",
        )))
        val events = ask(account)
        assertEquals("Because.", events.text())
        assertEquals(AiEvent.Done(true), events.last())
        assertEquals(ReportedUse(1.25, 5.0, 3.5), runBlocking { account.reportedUse() })
    }

    @Test
    fun `Claude answers and proposes`() {
        val account = withKey(Provider.CLAUDE)
        assertEquals("claude-sonnet-5-6", account.connection.value?.model?.id)
        server.on("/v1/messages", Stream(claude(
            """{"type":"thinking","thinking":"","signature":""}""" to listOf("""{"type":"thinking_delta","thinking":"hidden"}""", """{"type":"signature_delta","signature":"abc"}"""),
            """{"type":"text","text":""}""" to listOf("""{"type":"text_delta","text":"I can "}""", """{"type":"text_delta","text":"note it."}"""),
            """{"type":"tool_use","id":"toolu_1","name":"create_note","input":{}}""" to listOf("""{"type":"input_json_delta","partial_json":""}""", """{"type":"input_json_delta","partial_json":"{\"text\":"}""", """{"type":"input_json_delta","partial_json":"\"milk\"}"}"""),
            stop = "tool_use",
        )))
        val events = ask(account)
        assertEquals("I can note it.", events.text())
        val proposed = events.filterIsInstance<AiEvent.Proposed>().single()
        assertEquals("create_note" to """{"text":"milk"}""", proposed.tool to proposed.arguments)
        assertEquals(AiEvent.Done(true), events.last())
        val headers = lastHeaders("/v1/messages")
        assertEquals(FAKE_KEY.reveal(), headers["x-api-key"])
        assertEquals("2026-10-21", headers["anthropic-version"])
        assertFalse("authorization" in headers)
        val body = lastBody("/v1/messages")
        assertEquals("low", body.getJSONObject("output_config").getString("effort"))
        assertFalse("temperature" in body.keys().asSequence())
        assertEquals(561L, account.connection.value?.tokensThisMonth)
    }

    @Test
    fun `a picture goes with the last words only`() {
        val picture = AiRequest("", listOf(AiTurn(true, "One"), AiTurn(false, "Two"), AiTurn(true, "What is this?")), picture = byteArrayOf(1, 2, 3))
        val account = withKey(Provider.CLAUDE)
        server.on("/v1/messages", Stream(claude("""{"type":"text","text":""}""" to listOf("""{"type":"text_delta","text":"A cat."}"""), stop = "end_turn")))
        ask(account, picture)
        val messages = lastBody("/v1/messages").getJSONArray("messages")
        assertEquals("One", messages.getJSONObject(0).get("content"))
        val source = messages.getJSONObject(2).getJSONArray("content").getJSONObject(0).getJSONObject("source")
        assertEquals(listOf("base64", "image/jpeg", "AQID"), listOf(source.getString("type"), source.getString("media_type"), source.getString("data")))
    }

    @Test
    fun `looking on the web is told, with its pages`() {
        val account = plan()
        server.on("/v1/responses", Stream(sse(
            """{"type":"response.output_item.added","item":{"type":"web_search_call","id":"ws_1","status":"in_progress"}}""", said("It rained. "),
            """{"type":"response.output_item.done","item":{"type":"message","content":[{"type":"output_text","text":"It rained.","annotations":[{"type":"url_citation","url":"https://example.com/rain","title":"Rain"},{"type":"url_citation","url":"javascript:alert(1)","title":"Bad"}]}]}}""", completed,
        )))
        val events = ask(account, AiRequest("", listOf(AiTurn(true, "Did it rain?")), web = true))
        assertTrue(AiEvent.Searching in events)
        assertEquals(listOf("https://example.com/rain"), events.filterIsInstance<AiEvent.Source>().map { it.url })
        assertEquals("web_search", lastBody("/v1/responses").getJSONArray("tools").getJSONObject(0).getString("type"))
    }

    // ---- when it does not work ---------------------------------------------------------------------------------------

    @Test
    fun `a refused token is renewed once, and then the user signs in again`() {
        val account = plan()
        val refusal = Answer("""{"error":{"message":"x","type":"invalid_request_error","code":"invalid_api_key"}}""".toByteArray(), status = 401)
        var tries = 0
        server.onBody("/v1/responses") { if (tries++ == 0) refusal else Stream(sse(said("Yes."), completed)) }
        assertEquals("Yes.", ask(account).text())
        assertEquals("Bearer access-2", lastHeaders("/v1/responses")["authorization"])
        server.forget("/v1/responses")
        server.on("/v1/responses", refusal)
        assertEquals(listOf(AiEvent.Failed(AiFailure.SIGN_IN_AGAIN)), ask(account))
        assertEquals(true, account.connection.value?.ended)
        val before = server.requests.size
        assertEquals(listOf(AiEvent.Failed(AiFailure.SIGN_IN_AGAIN, sent = false)), ask(account))
        assertEquals(before, server.requests.size)
        plan()
        assertEquals(false, bench.account().connection.value?.ended)
    }

    @Test
    fun `each refusal says what happened`() {
        val account = plan()
        fun error(code: String) = """{"error":{"message":"m","type":"t","code":"$code"}}"""
        val cases = listOf(
            Triple(403, error("subscription_sharing_user_not_eligible"), AiFailure.NOT_ELIGIBLE), Triple(429, error("subscription_sharing_usage_limit_exceeded"), AiFailure.LIMIT_REACHED),
            Triple(503, error("subscription_sharing_usage_unavailable"), AiFailure.BUSY), Triple(403, """{"detail":"no"}""", AiFailure.NOT_ELIGIBLE), Triple(503, "", AiFailure.BUSY),
            Triple(429, error("credit_balance_exhausted"), AiFailure.NO_CREDIT), Triple(429, error("project_spend_limit_exceeded"), AiFailure.LIMIT_REACHED), Triple(429, error("rate_limit_exceeded"), AiFailure.BUSY),
            Triple(404, error("model_not_found"), AiFailure.NO_MODEL), Triple(400, error("anything"), AiFailure.BAD_ANSWER), Triple(302, "", AiFailure.BAD_ANSWER), Triple(200, "<html>", AiFailure.BAD_ANSWER),
        )
        for ((status, body, reason) in cases) {
            server.forget("/v1/responses")
            server.on("/v1/responses", Answer(body.toByteArray(), status = status, headers = listOf("Location: http://127.0.0.1:1/evil")))
            assertEquals("$status $body", listOf(AiEvent.Failed(reason)), ask(account))
        }
    }

    @Test
    fun `Claude and OpenRouter say it in their own way`() {
        assertEquals(AiFailure.LIMIT_REACHED, failureOf(Provider.CLAUDE, Reply(429, """{"type":"error","error":{"type":"rate_limit_error","message":"m","details":{"error_code":"enforced_spend_limit_reached"}}}""")))
        assertEquals(AiFailure.BUSY, failureOf(Provider.CLAUDE, Reply(429, """{"type":"error","error":{"type":"rate_limit_error","message":"m"}}""")))
        assertEquals(AiFailure.LIMIT_REACHED, failureOf(Provider.CLAUDE, Reply(400, """{"type":"error","error":{"type":"invalid_request_error","message":"You have reached your specified API usage limits. You will regain access"}}""")))
        assertEquals(AiFailure.BAD_ANSWER, failureOf(Provider.CLAUDE, Reply(400, """{"type":"error","error":{"type":"invalid_request_error","message":"m"}}""")))
        assertEquals(AiFailure.NO_CREDIT, failureOf(Provider.CLAUDE, Reply(402, """{"type":"error","error":{"type":"billing_error","message":"m"}}""")))
        assertEquals(AiFailure.BUSY, failureOf(Provider.CLAUDE, Reply(529, """{"type":"error","error":{"type":"overloaded_error","message":"m"}}""")))
        assertEquals(AiFailure.NO_CREDIT, failureOf(Provider.OPENROUTER, Reply(402, """{"error":{"code":402,"message":"m"}}""")))
        assertEquals(AiFailure.LIMIT_REACHED, failureOf(Provider.OPENROUTER, Reply(403, """{"error":{"code":403,"message":"m"}}""")))
        assertEquals(AiFailure.DECLINED, failureOf(Provider.OPENROUTER, Reply(403, """{"error":{"code":403,"message":"m","metadata":{"error_type":"content_policy_violation"}}}""")))
        assertEquals(AiFailure.SIGN_IN_AGAIN, failureOf(Provider.OPENROUTER, 0, JSONObject("""{"error":{"code":"server_error","message":"m"},"error_type":"authentication"}""")))
    }

    @Test
    fun `an error in the middle keeps the text and drops the proposals`() {
        val account = plan()
        server.on("/v1/responses", Stream(sse(said("Part of "), called("1", "create_note", """{"text":"x"}"""), """{"type":"response.failed","response":{"error":{"code":"subscription_sharing_usage_limit_exceeded","message":"m"}}}""")))
        val events = ask(account)
        assertEquals("Part of", events.text())
        assertEquals(AiEvent.Done(complete = false), events.last())
        assertEquals(emptyList<Any>(), events.filterIsInstance<AiEvent.Proposed>())
        server.forget("/v1/responses")
        server.on("/v1/responses", Stream(sse("""{"type":"response.failed","response":{"error":{"code":"subscription_sharing_usage_limit_exceeded","message":"m"}}}""")))
        assertEquals(listOf(AiEvent.Failed(AiFailure.LIMIT_REACHED)), ask(account))
    }

    @Test
    fun `a stream that breaks off or is cut is not a whole answer`() {
        val account = plan()
        for (end in listOf(emptyList(), listOf("""{"type":"response.incomplete","response":{"incomplete_details":{"reason":"max_output_tokens"}}}"""))) {
            server.forget("/v1/responses")
            server.on("/v1/responses", Stream(sse(said("Half an "), called("1", "create_note", "{}"), *end.toTypedArray())))
            assertEquals(AiEvent.Done(complete = false), ask(account).last())
        }
        val key = withKey(Provider.CLAUDE)
        server.on("/v1/messages", Stream(claude("""{"type":"tool_use","id":"toolu_1","name":"create_note","input":{}}""" to listOf("""{"type":"input_json_delta","partial_json":"{\"text\":"}"""), stop = "max_tokens")))
        assertEquals(listOf(AiEvent.Failed(AiFailure.BAD_ANSWER)), ask(key))
    }

    @Test
    fun `an answer that is refused says so`() {
        val account = withKey(Provider.CLAUDE)
        server.on("/v1/messages", Stream(claude(stop = "refusal")))
        assertEquals(listOf(AiEvent.Failed(AiFailure.DECLINED)), ask(account))
        val plan = plan()
        server.on("/v1/responses", Stream(sse("""{"type":"response.refusal.delta","delta":"I can't"}""")))
        assertEquals(listOf(AiEvent.Failed(AiFailure.DECLINED)), ask(plan))
    }

    @Test
    fun `the web is left out when the account may not use it`() {
        val account = plan()
        server.onBody("/v1/responses") { body ->
            if ("web_search" in body) Answer("""{"error":{"code":"subscription_sharing_unsupported_capability","param":"tools"}}""".toByteArray(), status = 400) else Stream(sse(said("Anyway."), completed))
        }
        assertEquals("Anyway.", ask(account, AiRequest("", listOf(AiTurn(true, "News?")), web = true)).text())
    }

    // ---- hostile answers ---------------------------------------------------------------------------------------------

    @Test
    fun `broken events end the answer`() {
        val account = plan()
        server.on("/v1/responses", Stream(sequenceOf("data: {\"type\":\n\n", "data: [1,2]\n\n")))
        assertEquals(listOf(AiEvent.Failed(AiFailure.BAD_ANSWER)), ask(account))
    }

    @Test
    fun `events nobody knows and fields of another kind are skipped`() {
        val account = plan()
        server.on("/v1/responses", Stream(sse(
            """{"type":"response.brand.new","delta":{"a":1}}""", """{}""", """{"type":7}""", """{"type":"response.output_item.done","item":"text"}""",
            """{"type":"response.output_item.done","item":{"type":"message","content":{"no":"list"}}}""", """{"type":"response.output_text.delta"}""", said("Fine."), completed,
        ) + sequenceOf("data: [DONE]\n\n")))
        assertEquals("Fine.", ask(account).text())
    }

    @Test
    fun `an endless answer is closed`() {
        val account = plan()
        server.on("/v1/responses", Stream(generateSequence { "data: ${said("word ".repeat(40))}\n\n" }))
        val events = ask(account)
        assertEquals(AiEvent.Done(complete = false), events.last())
        assertTrue(checkNotNull(events.text()).length <= ModelText.MAX_LENGTH)
        assertEquals(1, server.abandoned)
    }

    @Test
    fun `endless noise without an answer is closed too`() {
        val account = plan()
        for (noise in listOf("x".repeat(8_000), ": comment\n", "data: {\"type\":\"response.in_progress\"}\n\n", "data: {\"a\":" + "[".repeat(200_000) + "\n\n")) {
            server.forget("/v1/responses")
            server.on("/v1/responses", Stream(generateSequence { noise }))
            assertEquals(noise.take(12), listOf(AiEvent.Failed(AiFailure.BAD_ANSWER)), ask(account))
        }
    }

    @Test
    fun `the same call twice counts once, and a flood of calls is no answer`() {
        val account = plan()
        server.on("/v1/responses", Stream(sse(called("1", "create_note", """{"text":"a"}"""), called("1", "create_note", """{"text":"a"}"""), completed)))
        assertEquals(1, ask(account).filterIsInstance<AiEvent.Proposed>().size)
        server.forget("/v1/responses")
        server.on("/v1/responses", Stream(sse(*Array(40) { called("$it", "create_note", "{}") }, completed)))
        assertEquals(listOf(AiEvent.Failed(AiFailure.BAD_ANSWER)), ask(account))
    }

    @Test
    fun `whoever stops listening closes the connection`() {
        val account = plan()
        server.on("/v1/responses", Stream(generateSequence { "data: ${said("one ")}\n\n" }, pauseMillis = 20))
        runBlocking { account.ask(question).first { it is AiEvent.Text } }
        val end = System.currentTimeMillis() + 5_000
        while (server.abandoned == 0 && System.currentTimeMillis() < end) Thread.sleep(20)
        assertEquals(1, server.abandoned)
    }

    // ---- the user's own limits ---------------------------------------------------------------------------------------

    @Test
    fun `nothing leaves when the user has it switched off`() {
        val account = plan()
        val before = server.requests.size
        for (mode in listOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS, null)) {
            bench.choices.mode = mode
            assertEquals(listOf(AiEvent.Failed(AiFailure.OFF, sent = false)), ask(account))
        }
        bench.choices.mode = NetMode.YOUR_AI
        bench.choices.accepted = setOf("auth.openai.com")
        assertEquals(listOf(AiEvent.Failed(AiFailure.OFF, sent = false)), ask(account))
        assertEquals(before, server.requests.size)
    }

    @Test
    fun `the limit of a day holds until the next day`() {
        val account = plan()
        server.on("/v1/responses", Stream(sse(said("Yes."), completed)))
        account.limitTo(2)
        repeat(2) { assertEquals("Yes.", ask(account).text()) }
        val before = server.requests.size
        assertEquals(listOf(AiEvent.Failed(AiFailure.DAILY_LIMIT, sent = false)), ask(account))
        assertEquals(before, server.requests.size)
        bench.now = bench.now.plusSeconds(86_400)
        assertEquals("Yes.", ask(account).text())
    }

    @Test
    fun `another account takes the place of the one before, which is forgotten`() {
        plan()
        val account = withKey(Provider.OPENAI)
        assertEquals(Provider.OPENAI, account.connection.value?.provider)
        assertNull(bench.vault.read(Provider.CHATGPT))
        assertTrue(server.requests.any { "/oauth/revoke" in it })
        assertTrue(runBlocking { account.disconnect() })
        assertNull(account.connection.value)
        assertNull(bench.vault.read(Provider.OPENAI))
        assertNull(bench.account().connection.value)
    }

    @Test
    fun `a key that does not work is not kept`() {
        server.forget("api.openai.com/v1/models")
        server.on("api.openai.com/v1/models", Answer("""{"error":{"code":"invalid_api_key"}}""".toByteArray(), status = 401))
        val account = bench.account()
        assertEquals(SignIn.Failed(AiFailure.SIGN_IN_AGAIN), runBlocking { account.useKey(Provider.OPENAI, FAKE_KEY) })
        assertEquals(SignIn.Failed(AiFailure.SIGN_IN_AGAIN), runBlocking { account.useKey(Provider.OPENAI, Secret("two words\nand a line")) })
        assertNull(account.connection.value)
        assertNull(bench.vault.read(Provider.OPENAI))
    }

    @Test
    fun `OpenRouter's sign-in makes a key with a limit`() {
        withKey(Provider.OPENROUTER).also { runBlocking { it.disconnect() } }
        server.onBody("/api/v1/auth/keys") { Answer("""{"key":"${FAKE_KEY.reveal()}"}""".toByteArray()) }
        var asked = emptyMap<String, String>()
        val account = bench.account()
        val result = runBlocking {
            account.signIn(Provider.OPENROUTER, { address ->
                asked = FakeOpenAi.form(address.substringAfter('?'))
                FakeOpenAi.visit(asked.getValue("callback_url") + "?code=abc&state=" + asked["state"])
            }) { "" }
        }
        assertEquals(SignIn.Done(null), result)
        assertEquals(listOf("S256", "5", "Cardo"), listOf(asked["code_challenge_method"], asked["limit"], asked["key_label"]))
        val sent = JSONObject(server.bodies[server.requests.indexOfLast { "/auth/keys" in it }])
        assertEquals("abc", sent.getString("code"))
        assertEquals(Provider.OPENROUTER, account.connection.value?.provider)
        val refused = runBlocking {
            account.signIn(Provider.OPENROUTER, { address -> FakeOpenAi.visit(FakeOpenAi.form(address.substringAfter('?')).getValue("callback_url") + "?error=access_denied") }) { "" }
        }
        assertEquals(SignIn.Cancelled, refused)
        assertEquals(Provider.OPENROUTER, account.connection.value?.provider)
    }

    @Test
    fun `the models that cannot talk are left out`() {
        assertEquals(listOf("gpt-6.2-sol", "gpt-6-luna"), runBlocking { withKey(Provider.OPENAI).models() }.map { it.id })
        assertEquals(listOf("claude-sonnet-5-6", "claude-opus-5-6"), runBlocking { withKey(Provider.CLAUDE).models() }.map { it.id })
        assertEquals(listOf("openai/gpt-6.2-sol", "acme/one"), runBlocking { withKey(Provider.OPENROUTER).models() }.map { it.id })
        assertEquals(emptyList<AiModel>(), modelsOf(Provider.CHATGPT, JSONObject().put("models", JSONArray().put("text"))))
    }
}
