package io.github.sodafmr.cardo.net

import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL

/** Which modes may use a host. */
enum class Channel(val modes: Set<NetMode>) {
    ANSWERS(setOf(NetMode.ONLINE_ANSWERS, NetMode.YOUR_AI)),

    /** The user's own account with an AI. */
    AI(setOf(NetMode.YOUR_AI)),
}

/** Every host Cardo can talk to. The network security file of the app and `gradle/privacy/hosts.txt` list the same ones. */
enum class NetHost(val host: String, val channel: Channel = Channel.ANSWERS) {
    FORECAST("api.open-meteo.com"),
    PLACES("geocoding-api.open-meteo.com"),
    WIKIPEDIA_EN("en.wikipedia.org"),
    WIKIPEDIA_ES("es.wikipedia.org"),
    WIKIDATA("www.wikidata.org"),
    RATES("www.ecb.europa.eu"),
    OPENAI("api.openai.com", Channel.AI),
    OPENAI_SIGN_IN("auth.openai.com", Channel.AI),
    CLAUDE("api.anthropic.com", Channel.AI),
    OPENROUTER("openrouter.ai", Channel.AI),
}

/** Thrown before anything is opened when the user's choice does not allow it. */
internal class NotAllowed : IOException("not allowed by the chosen mode")

/** The only way out: it reads what the user chose each time and opens nothing that the choice does not cover. */
internal class Gate(private val choices: NetChoices, private val connect: (NetHost, String) -> HttpURLConnection = ::openHttps) {
    fun open(host: NetHost, path: String): HttpURLConnection {
        if (refusal(host) != null) throw NotAllowed()
        return connect(host, path)
    }

    /** Why [host] may not be used right now; null when it may. */
    fun refusal(host: NetHost): NetAnswer? {
        val mode = choices.mode
        return when {
            mode == null -> NetAnswer.NeedsConsent
            mode !in host.channel.modes -> NetAnswer.Off
            !choices.accepts(host.host) -> NetAnswer.NeedsConsent
            else -> null
        }
    }
}

/** The only call to `openConnection` in the app; the build fails when there is another one. */
private fun openHttps(host: NetHost, path: String): HttpURLConnection = URL("https://${host.host}$path").openConnection() as HttpURLConnection
