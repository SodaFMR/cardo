package io.github.sodafmr.cardo.net.ai

import io.github.sodafmr.cardo.net.FakeServer
import io.github.sodafmr.cardo.net.NetMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlanAccountTest {
    private val bench = Bench()
    private val openAi = FakeOpenAi(bench)
    private val plan = PlanAccount(bench.calls, bench.vault) { bench.now.epochSecond }

    @After
    fun close() = bench.close()

    private fun signIn(browse: (String) -> Unit = openAi.agrees) = runBlocking { plan.signIn(browse) { "done" } }

    @Test
    fun `the first sign-in asks for a new registration and keeps the client that OpenAI issues`() {
        assertEquals(SignIn.Done("someone@example.com"), signIn())
        val asked = openAi.authorized.single()
        assertEquals("dynamic_agent_client", asked["client_id"])
        assertEquals("Cardo", asked["agent_name_hint"])
        assertTrue(asked.getValue("ext_agent_host_id").startsWith("urn:uuid:"))
        assertEquals("openid profile email offline_access resource.invoke chatgpt.tokens.use.direct", asked["scope"])
        assertEquals("https://api.openai.com/v1", asked["resource"])
        assertEquals("S256", asked["code_challenge_method"])
        assertTrue(Regex("http://127\\.0\\.0\\.1:\\d+/auth/callback").matches(asked.getValue("redirect_uri")))
        val exchange = openAi.exchanges.single()
        assertEquals("oaiapp_test", exchange["client_id"])
        assertEquals("code-1", exchange["code"])
        assertEquals(asked["redirect_uri"], exchange["redirect_uri"])
        assertEquals(asked["resource"], exchange["resource"])
        assertEquals(asked["code_challenge"], url64(java.security.MessageDigest.getInstance("SHA-256").digest(exchange.getValue("code_verifier").toByteArray())))
        assertFalse("client_secret" in exchange)
        assertEquals("access-1", runBlocking { plan.access() }.reveal())
    }

    @Test
    fun `a later sign-in keeps the registration, the phone and the path, and says who it is`() {
        signIn()
        openAi.issued = null
        assertTrue(signIn() is SignIn.Done)
        val (first, second) = openAi.authorized
        assertEquals("oaiapp_test", second["client_id"])
        assertEquals(first["ext_agent_host_id"], second["ext_agent_host_id"])
        assertEquals("someone@example.com", second["login_hint"])
        assertTrue("id_token_hint" in second)
        assertFalse("agent_name_hint" in second)
        for (value in listOf("state", "nonce", "code_challenge")) assertNotEquals(first[value], second[value])
    }

    @Test
    fun `a later sign-in with another client or another person is not kept`() {
        signIn()
        openAi.issued = "oaiapp_other"
        assertEquals(SignIn.NotTrusted, signIn())
        openAi.issued = "oaiapp_test"
        openAi.claims = { it.put("sub", "user-2") }
        assertEquals(SignIn.NotTrusted, signIn())
        assertEquals("access-1", runBlocking { plan.access() }.reveal())
    }

    @Test
    fun `an answer that cannot be checked is not kept`() {
        val wrong = listOf<FakeOpenAi.() -> Unit>(
            { claims = { it.put("nonce", "another") } },
            { claims = { it.put("aud", "oaiapp_other") } },
            { claims = { it.put("iss", "https://auth.example.com") } },
            { claims = { it.put("exp", bench.now.epochSecond - 3600) } },
            { claims = {}; algorithm = "none" },
            { algorithm = "RS256"; signedByStranger = true },
            { signedByStranger = false; issued = null },
            { issued = "dynamic_agent_client" },
        )
        for ((index, change) in wrong.withIndex()) {
            openAi.change()
            assertEquals("case $index", SignIn.NotTrusted, signIn())
            assertNull(bench.vault.read(Provider.CHATGPT))
        }
    }

    @Test
    fun `a sign-in without the permission to use the plan is told apart`() {
        openAi.scope = "openid profile email"
        assertEquals(SignIn.NoPermission, signIn())
        assertNull(bench.vault.read(Provider.CHATGPT))
    }

    @Test
    fun `no in the browser ends the attempt without an exchange`() {
        assertEquals(SignIn.Cancelled, signIn { address -> openAi.callback(address) { mapOf("error" to "access_denied", "state" to it.getValue("state")) } })
        assertEquals(emptyList<Any>(), openAi.exchanges)
    }

    @Test
    fun `an answer with another state changes nothing, and the right one still counts`() {
        val result = signIn { address ->
            val back = FakeOpenAi.form(address.substringAfter('?')).getValue("redirect_uri")
            kotlin.concurrent.thread {
                assertEquals(404, FakeOpenAi.status("$back?code=evil&state=guess&client_id=oaiapp_evil"))
                assertEquals(404, FakeOpenAi.status("$back?error=access_denied"))
                assertEquals(404, FakeOpenAi.status(back.replace("/auth/callback", "/other") + "?code=evil"))
                openAi.agrees(address)
            }
        }
        assertTrue(result is SignIn.Done)
        assertEquals("code-1", openAi.exchanges.single()["code"])
    }

    @Test
    fun `the listener is gone after the sign-in`() {
        signIn()
        val back = openAi.authorized.single().getValue("redirect_uri")
        assertTrue(runCatching { FakeOpenAi.status(back) }.isFailure)
    }

    @Test
    fun `a token is renewed once for everybody, and the new one is kept`() = runBlocking {
        signIn()
        bench.now = bench.now.plusSeconds(3_550)
        val tokens = List(8) { async(Dispatchers.IO) { plan.access().reveal() } }.awaitAll()
        assertEquals(setOf("access-2"), tokens.toSet())
        val renewal = openAi.exchanges.last()
        assertEquals(mapOf("grant_type" to "refresh_token", "client_id" to "oaiapp_test", "refresh_token" to "refresh-1", "resource" to "https://api.openai.com/v1"), renewal)
        assertEquals(2, openAi.exchanges.size)
        assertEquals("access-2", PlanAccount(bench.calls, bench.vault) { bench.now.epochSecond }.access().reveal())
    }

    @Test
    fun `a renewal goes on when the user cancels what needed it`() = runBlocking {
        signIn()
        bench.now = bench.now.plusSeconds(3_550)
        openAi.refresh = {
            Thread.sleep(300)
            null
        }
        val work = launch(Dispatchers.IO) { plan.access() }
        kotlinx.coroutines.delay(100)
        work.cancel()
        work.join()
        assertEquals("access-2", plan.access().reveal())
        assertEquals(2, openAi.exchanges.size)
    }

    @Test
    fun `a session that is over asks to sign in again and keeps the registration`() {
        signIn()
        bench.now = bench.now.plusSeconds(4_000)
        openAi.refresh = { FakeServer.Answer("""{"error":"invalid_grant"}""".toByteArray(), status = 400) }
        repeat(2) { assertEquals(AiFailure.SIGN_IN_AGAIN, reason { plan.access() }) }
        assertEquals(2, openAi.exchanges.size)
        assertTrue(signIn() is SignIn.Done)
        assertEquals("oaiapp_test", openAi.authorized.last()["client_id"])
    }

    @Test
    fun `trouble at OpenAI does not end the session`() {
        signIn()
        bench.now = bench.now.plusSeconds(4_000)
        openAi.refresh = { FakeServer.Answer("oops".toByteArray(), status = 503) }
        assertEquals(AiFailure.BUSY, reason { plan.access() })
        openAi.refresh = { null }
        assertEquals("access-2", runBlocking { plan.access() }.reveal())
    }

    @Test
    fun `disconnecting revokes the session and forgets everything`() {
        signIn()
        val phone = openAi.authorized.single()["ext_agent_host_id"]
        assertTrue(runBlocking { plan.disconnect() })
        val sent = bench.server.bodies[bench.server.requests.indexOfFirst { "/oauth/revoke" in it }]
        assertEquals(mapOf("token" to "refresh-1", "token_type_hint" to "refresh_token", "client_id" to "oaiapp_test"), FakeOpenAi.form(sent))
        assertEquals(emptyList<String>(), bench.folder.list().orEmpty().toList())
        assertEquals(AiFailure.SIGN_IN_AGAIN, reason { plan.access() })
        signIn()
        assertNotEquals(phone, openAi.authorized.last()["ext_agent_host_id"])
    }

    @Test
    fun `disconnecting during a renewal leaves nothing behind`() = runBlocking {
        signIn()
        bench.now = bench.now.plusSeconds(3_550)
        openAi.refresh = {
            Thread.sleep(300)
            null
        }
        val work = launch(Dispatchers.IO) { plan.access() }
        kotlinx.coroutines.delay(100)
        assertTrue(plan.disconnect())
        work.join()
        assertNull(plan.session())
        assertNull(bench.vault.read(Provider.CHATGPT))
        // The one that is revoked is the newest.
        val sent = bench.server.bodies[bench.server.requests.indexOfFirst { "/oauth/revoke" in it }]
        assertEquals("refresh-2", FakeOpenAi.form(sent)["token"])
    }

    @Test
    fun `disconnecting without a connection still forgets everything, and says that OpenAI did not confirm it`() {
        signIn()
        bench.choices.mode = NetMode.OFFLINE
        assertFalse(runBlocking { plan.disconnect() })
        assertNull(bench.vault.read(Provider.CHATGPT))
    }

    @Test
    fun `the file holds nothing that can be read, and only opens for its own account`() {
        signIn()
        val file = bench.folder.listFiles()!!.single()
        val text = file.readBytes().toString(Charsets.ISO_8859_1)
        for (secret in listOf("access-1", "refresh-1", "oaiapp_test", "someone@example.com")) assertFalse(secret in text)
        file.copyTo(java.io.File(bench.folder, "openai"))
        assertNull(bench.vault.read(Provider.OPENAI))
    }

    @Test
    fun `nothing prints what it holds`() {
        signIn()
        val session = checkNotNull(plan.session())
        for (thing in listOf(session, session.access, Attempt(), SignIn.Done("someone@example.com"), Identity("user-1", "someone@example.com"), Call.json(Provider.OPENAI.api, "/x", JSONObject().put("a", "secret"), headers(Provider.OPENAI, FAKE_KEY)))) {
            val text = thing.toString()
            for (secret in listOf("access-1", "refresh", "someone", "secret", "user-1", FAKE_KEY.reveal())) assertFalse("$text holds $secret", secret in text)
        }
    }

    private fun reason(work: suspend () -> Unit): AiFailure? = try {
        runBlocking { work() }
        null
    } catch (e: AiException) {
        e.reason
    }
}
