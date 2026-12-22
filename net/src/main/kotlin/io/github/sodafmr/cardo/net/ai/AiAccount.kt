package io.github.sodafmr.cardo.net.ai

import android.content.Context
import android.content.SharedPreferences
import io.github.sodafmr.cardo.net.Gate
import io.github.sodafmr.cardo.net.NetChoices
import java.time.Clock
import java.time.LocalDate
import java.time.YearMonth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.transformWhile
import kotlinx.coroutines.withContext

/** The connected account, and what Cardo counted of its use. Null values mean that nobody knows. */
data class Connection(
    val provider: Provider,
    /** The address of the account, when the provider gives one. */
    val who: String?,
    val model: AiModel?,
    /** Only a new sign-in, or another key, makes it work again. */
    val ended: Boolean,
    val requestsToday: Int,
    val dailyLimit: Int,
    val requestsThisMonth: Int,
    val tokensThisMonth: Long,
    /** US dollars, worked out by Cardo from the prices of the model. */
    val estimateThisMonth: Double?,
) {
    override fun toString() = "Connection(${provider.name})"
}

/** What the provider itself says about the use of the account, in US dollars. */
data class ReportedUse(val thisMonth: Double, val limit: Double?, val left: Double?)

/**
 * The user's own account with an AI, one at a time: connecting, asking, and what it used. Every request is signed with
 * that account and goes from the phone straight to its provider. Cardo has no part in the bill.
 */
class AiAccount internal constructor(private val calls: Calls, private val vault: Vault, private val saved: SharedPreferences, private val clock: Clock) {
    constructor(context: Context, choices: NetChoices, version: String) : this(
        Calls(Gate(choices), "Cardo/$version (https://github.com/SodaFMR/cardo)"), Vault(context), context.getSharedPreferences("ai", Context.MODE_PRIVATE), Clock.systemDefaultZone(),
    )

    private val plan = PlanAccount(calls, vault) { clock.instant().epochSecond }
    private val keys = Provider.entries.filter { it != Provider.CHATGPT }.associateWith { KeyAccount(it, calls, vault) }
    private val current = MutableStateFlow(stored())

    /** Null while no account is connected. */
    val connection: StateFlow<Connection?> = current.asStateFlow()

    /** Connects in the browser. [browse] opens an address, and [page] is what the browser shows at the end. */
    suspend fun signIn(provider: Provider, browse: (String) -> Unit, page: (Boolean) -> String): SignIn = withContext(Dispatchers.IO) {
        connected(provider, if (provider == Provider.CHATGPT) plan.signIn(browse, page) else keys.getValue(provider).signIn(browse, page))
    }

    suspend fun useKey(provider: Provider, key: Secret): SignIn = withContext(Dispatchers.IO) { connected(provider, keys.getValue(provider).connect(key)) }

    private suspend fun connected(provider: Provider, result: SignIn): SignIn {
        if (result !is SignIn.Done) return result
        val before = saved.getString(PROVIDER, null)
        if (before != provider.name) {
            before?.let { name -> Provider.entries.firstOrNull { it.name == name } }?.let { forget(it) }
            saved.edit().remove(MODEL).remove(MODEL_NAME).remove(PRICE_IN).remove(PRICE_OUT).remove(ENDED).putString(PROVIDER, provider.name).putString(WHO, result.who).apply()
        } else {
            saved.edit().putString(WHO, result.who).remove(ENDED).apply()
        }
        publish()
        if (saved.getString(MODEL, null) == null) models().firstOrNull()?.let(::choose)
        return result
    }

    /** Ends the session with the provider where that is possible, and forgets everything about it here. True when the provider confirmed it, or had nothing to end. */
    suspend fun disconnect(): Boolean = withContext(Dispatchers.IO) {
        val provider = current.value?.provider ?: return@withContext true
        val confirmed = forget(provider)
        val limit = saved.getInt(LIMIT, DAILY)
        saved.edit().clear().putInt(LIMIT, limit).commit()
        publish()
        confirmed
    }

    private suspend fun forget(provider: Provider): Boolean = if (provider == Provider.CHATGPT) plan.disconnect() else true.also { keys.getValue(provider).disconnect() }

    /** The models of the account; empty when the provider does not say. */
    suspend fun models(): List<AiModel> = withContext(Dispatchers.IO) {
        val provider = current.value?.provider ?: return@withContext emptyList()
        try {
            val path = when (provider) {
                Provider.OPENROUTER -> "/api/v1/models"
                Provider.CLAUDE -> "/v1/models?limit=100"
                else -> KeyAccount.MODELS
            }
            val reply = calls.send(Call.get(provider.api, path, headers(provider, secret(provider, null))))
            if (reply.status == 200) modelsOf(provider, reply.json) else emptyList()
        } catch (e: AiException) {
            if (e.reason == AiFailure.SIGN_IN_AGAIN) end()
            emptyList()
        }
    }

    fun choose(model: AiModel) {
        saved.edit().putString(MODEL, model.id).putString(MODEL_NAME, model.name).putString(PRICE_IN, model.inputPrice?.toString()).putString(PRICE_OUT, model.outputPrice?.toString()).apply()
        publish()
    }

    fun limitTo(requestsPerDay: Int) {
        saved.edit().putInt(LIMIT, requestsPerDay.coerceIn(1, 1_000)).apply()
        publish()
    }

    /** Null for the providers that only show it on their own page. */
    suspend fun reportedUse(): ReportedUse? = withContext(Dispatchers.IO) {
        if (current.value?.provider != Provider.OPENROUTER) return@withContext null
        try {
            val reply = calls.send(Call.get(Provider.OPENROUTER.api, KeyAccount.KEY_INFO, headers(Provider.OPENROUTER, secret(Provider.OPENROUTER, null))))
            val data = reply.json.optJSONObject("data")?.takeIf { reply.status == 200 } ?: return@withContext null
            fun money(name: String) = if (data.isNull(name)) null else data.optDouble(name).takeUnless { it.isNaN() }
            ReportedUse(money("usage_monthly") ?: return@withContext null, money("limit"), money("limit_remaining"))
        } catch (_: AiException) {
            null
        }
    }

    /** Asks the connected AI. The flow ends with one [AiEvent.Done] or [AiEvent.Failed] and throws nothing; whoever stops collecting closes the connection. */
    fun ask(request: AiRequest): Flow<AiEvent> = flow {
        val now = current.value
        val model = now?.model
        when {
            now == null || now.ended -> return@flow emit(AiEvent.Failed(AiFailure.SIGN_IN_AGAIN, sent = false))
            model == null -> return@flow emit(AiEvent.Failed(AiFailure.NO_MODEL, sent = false))
            !counted() -> return@flow emit(AiEvent.Failed(AiFailure.DAILY_LIMIT, sent = false))
        }
        val wire = Wire.of(now.provider)
        var web = request.web
        var refused: Secret? = null
        var tries = 0
        var sent = false
        while (true) {
            val reader = wire.reader()
            // What the AI proposes waits here until its answer is whole.
            val proposed = mutableListOf<AiEvent.Proposed>()
            var reply: Reply? = null
            var secret: Secret? = null
            val problem = try {
                secret = secret(now.provider, refused)
                calls.stream(wire.call(request, model.id, secret, web), request.budget.limits).transformWhile { streamed ->
                    when (streamed) {
                        is Streamed.Refused -> {
                            reply = streamed.reply
                            false
                        }
                        is Streamed.Event -> {
                            val out = mutableListOf<AiEvent>()
                            val more = reader.take(streamed.data) { event -> if (event is AiEvent.Proposed) proposed += event else out += event }
                            out.forEach { emit(it) }
                            more
                        }
                    }
                }.collect { emit(it) }
                sent = true
                reply?.let { failureOf(now.provider, it) } ?: reader.failure?.let { failureOf(now.provider, 0, it) } ?: AiFailure.DECLINED.takeIf { reader.declined }
            } catch (e: CancellationException) {
                throw e
            } catch (e: NeverSent) {
                if (tries++ == 0) {
                    delay(AGAIN_MILLIS)
                    continue
                }
                e.reason
            } catch (e: AiException) {
                // Without a key, or with the internet switched off in Cardo, no connection was opened.
                if (secret != null && e.reason != AiFailure.OFF) sent = true
                e.reason
            }
            val answer = reply
            if (answer != null && !reader.hasText) {
                if (problem == AiFailure.SIGN_IN_AGAIN && now.provider == Provider.CHATGPT && refused == null) {
                    refused = secret
                    continue
                }
                // The account or the model may not look things up. The question still has an answer without it.
                if (web && answer.status in setOf(400, 403) && problem in setOf(AiFailure.BAD_ANSWER, AiFailure.NOT_ELIGIBLE)) {
                    web = false
                    continue
                }
            }
            add(model, reader.inputTokens, reader.outputTokens)
            if (problem == AiFailure.SIGN_IN_AGAIN) end()
            if (reader.hasText) emit(AiEvent.Text(reader.text()))
            when {
                problem == null && reader.ended -> {
                    proposed.forEach { emit(it) }
                    emit(AiEvent.Done(complete = true))
                }
                reader.hasText && problem != AiFailure.DECLINED -> emit(AiEvent.Done(complete = false))
                else -> emit(AiEvent.Failed(problem ?: AiFailure.BAD_ANSWER, sent))
            }
            return@flow
        }
    }.flowOn(Dispatchers.IO)

    private suspend fun secret(provider: Provider, refused: Secret?): Secret =
        if (provider == Provider.CHATGPT) plan.access(refused) else keys.getValue(provider).key() ?: throw AiException(AiFailure.SIGN_IN_AGAIN)

    // ---- what was used ---------------------------------------------------------------------------------------------

    /** One more request today, or false when the user's own limit is reached. */
    @Synchronized
    private fun counted(): Boolean {
        val today = LocalDate.now(clock).toString()
        val month = YearMonth.now(clock).toString()
        val count = if (saved.getString(DAY, null) == today) saved.getInt(TODAY, 0) else 0
        if (count >= saved.getInt(LIMIT, DAILY)) return false
        val edit = saved.edit().putString(DAY, today).putInt(TODAY, count + 1)
        if (saved.getString(MONTH, null) != month) edit.putString(MONTH, month).putInt(REQUESTS, 1).putLong(TOKENS, 0).putLong(COST, 0) else edit.putInt(REQUESTS, saved.getInt(REQUESTS, 0) + 1)
        edit.apply()
        publish()
        return true
    }

    @Synchronized
    private fun add(model: AiModel, input: Int, output: Int) {
        if (input <= 0 && output <= 0) return
        // A price for a million tokens in dollars is a price for one token in millionths of a dollar.
        val cost = input * (model.inputPrice ?: 0.0) + output * (model.outputPrice ?: 0.0)
        saved.edit().putLong(TOKENS, saved.getLong(TOKENS, 0) + input + output).putLong(COST, saved.getLong(COST, 0) + cost.toLong()).apply()
        publish()
    }

    private fun end() {
        saved.edit().putBoolean(ENDED, true).apply()
        publish()
    }

    private fun publish() {
        current.value = stored()
    }

    private fun stored(): Connection? {
        val provider = saved.getString(PROVIDER, null)?.let { name -> Provider.entries.firstOrNull { it.name == name } } ?: return null
        val model = saved.getString(MODEL, null)?.let { id ->
            AiModel(id, saved.getString(MODEL_NAME, null) ?: id, saved.getString(PRICE_IN, null)?.toDoubleOrNull(), saved.getString(PRICE_OUT, null)?.toDoubleOrNull())
        }
        val sameDay = saved.getString(DAY, null) == LocalDate.now(clock).toString()
        val sameMonth = saved.getString(MONTH, null) == YearMonth.now(clock).toString()
        return Connection(
            provider, saved.getString(WHO, null), model, saved.getBoolean(ENDED, false), if (sameDay) saved.getInt(TODAY, 0) else 0, saved.getInt(LIMIT, DAILY),
            if (sameMonth) saved.getInt(REQUESTS, 0) else 0, if (sameMonth) saved.getLong(TOKENS, 0) else 0,
            if (provider != Provider.CHATGPT && model?.inputPrice != null) (if (sameMonth) saved.getLong(COST, 0) else 0) / 1_000_000.0 else null,
        )
    }

    companion object {
        const val DAILY = 100
        private const val AGAIN_MILLIS = 400L
        private const val PROVIDER = "provider"
        private const val WHO = "who"
        private const val MODEL = "model"
        private const val MODEL_NAME = "modelName"
        private const val PRICE_IN = "priceIn"
        private const val PRICE_OUT = "priceOut"
        private const val ENDED = "ended"
        private const val LIMIT = "limit"
        private const val DAY = "day"
        private const val TODAY = "today"
        private const val MONTH = "month"
        private const val REQUESTS = "requests"
        private const val TOKENS = "tokens"
        private const val COST = "cost"
    }
}
