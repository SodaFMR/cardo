package io.github.sodafmr.cardo.ai

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import io.github.sodafmr.cardo.CardoApp
import io.github.sodafmr.cardo.R
import io.github.sodafmr.cardo.net.NetMode
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.AiModel
import io.github.sodafmr.cardo.net.ai.Connection
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.net.ai.ReportedUse
import io.github.sodafmr.cardo.net.ai.Secret
import io.github.sodafmr.cardo.net.ai.SignIn
import io.github.sodafmr.cardo.ui.components.CROSSFADE_MS
import io.github.sodafmr.cardo.ui.components.ActionTile
import io.github.sodafmr.cardo.ui.components.CardShape
import io.github.sodafmr.cardo.ui.components.CardoField
import io.github.sodafmr.cardo.ui.components.CardoScreen
import io.github.sodafmr.cardo.ui.components.CardoSheet
import io.github.sodafmr.cardo.ui.components.ChoiceMark
import io.github.sodafmr.cardo.ui.components.PillButton
import io.github.sodafmr.cardo.ui.components.PillLook
import io.github.sodafmr.cardo.ui.components.RowGlyph
import io.github.sodafmr.cardo.ui.components.ScreenMargin
import io.github.sodafmr.cardo.ui.components.SectionHeader
import io.github.sodafmr.cardo.ui.components.SheetColumn
import io.github.sodafmr.cardo.ui.components.SheetDelete
import io.github.sodafmr.cardo.ui.components.TileGroup
import io.github.sodafmr.cardo.ui.components.TileText
import io.github.sodafmr.cardo.ui.components.cardoTile
import io.github.sodafmr.cardo.ui.components.pressableTile
import io.github.sodafmr.cardo.ui.icons.CardoIcons
import io.github.sodafmr.cardo.ui.settings.ConfirmDialog
import io.github.sodafmr.cardo.ui.settings.DialogOption
import io.github.sodafmr.cardo.ui.settings.OptionDialog
import io.github.sodafmr.cardo.ui.settings.ValueTile
import io.github.sodafmr.cardo.ui.theme.CardoType
import io.github.sodafmr.cardo.ui.theme.LocalReducedMotion
import io.github.sodafmr.cardo.ui.theme.Space
import java.text.NumberFormat
import java.util.Locale
import kotlinx.coroutines.launch

internal object YourAiTags {
    const val SCROLLER = "your_ai_scroller"
    const val PLAN = "your_ai_plan"
    const val OTHERS = "your_ai_others"
    const val CANCEL = "your_ai_cancel"
    const val KEY = "your_ai_key"
    const val KEY_CONNECT = "your_ai_key_connect"
    const val TROUBLE = "your_ai_trouble"
    const val MODEL = "your_ai_model"
    const val MODEL_SEARCH = "your_ai_model_search"
    const val LIMIT = "your_ai_limit"
    const val USE_IT = "your_ai_use_it"
    const val USAGE = "your_ai_usage"
    const val GOT_IT = "your_ai_got_it"
    const val DOT = "your_ai_dot"
    const val DOT_FIELD = "your_ai_dot_field"
    const val DOT_SAVE = "your_ai_dot_save"
    const val DISCONNECT = "your_ai_disconnect"
    fun provider(provider: Provider) = "your_ai_${provider.name.lowercase()}"
}

/** Everything the account screen shows. A key that is being typed is not in here, because this may be kept. */
internal data class YourAiState(
    val connection: Connection? = null,
    val connecting: Connecting? = null,
    /** Cardo asks the account; false while the user chose to keep everything on the phone or to use the free services only. */
    val inUse: Boolean = true,
    val knowsWhoPays: Boolean = true,
    val reported: ReportedUse? = null,
    val dot: String? = null,
    /** The last disconnection could not be confirmed. */
    val notRevoked: Boolean = false,
)

internal interface YourAiCalls {
    fun signIn(provider: Provider)

    fun useKey(provider: Provider, key: Secret)

    fun cancel()

    fun forgetFailure()

    fun disconnect()

    fun use()

    fun gotIt()

    suspend fun models(): List<AiModel>

    fun choose(model: AiModel)

    fun limitTo(requestsPerDay: Int)

    fun keepDot(address: String?)

    fun openPage(url: String)
}

/** The account screen on the real account. */
@Composable
internal fun YourAiScreen(app: CardoApp, ai: CardoAi, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    val connection by ai.account.connection.collectAsState()
    val connecting by ai.connecting.collectAsState()
    var inUse by remember { mutableStateOf(app.choices.mode == NetMode.YOUR_AI) }
    var knows by remember { mutableStateOf(ai.knowsWhoPays) }
    var dot by remember { mutableStateOf(ai.dotAddress) }
    var notRevoked by remember { mutableStateOf(false) }
    var reported by remember { mutableStateOf<ReportedUse?>(null) }
    // The language of Cardo wraps the context of Compose; the view still has the activity.
    val activity = LocalView.current.context
    LaunchedEffect(connection?.provider, connection?.ended) {
        inUse = app.choices.mode == NetMode.YOUR_AI
        reported = if (inUse && connection?.ended == false) ai.account.reportedUse() else null
    }
    val calls = remember(ai, activity) {
        object : YourAiCalls {
            override fun signIn(provider: Provider) {
                notRevoked = false
                ai.connect(provider) { address -> activity.startActivity(ai.browser(address)) }
            }

            override fun useKey(provider: Provider, key: Secret) {
                notRevoked = false
                ai.connect(provider, key)
            }

            override fun cancel() = ai.cancelConnecting()

            override fun forgetFailure() = ai.forgetFailure()

            override fun disconnect() {
                scope.launch { notRevoked = !ai.disconnect() }
            }

            override fun use() {
                app.decide(NetMode.YOUR_AI)
                inUse = true
            }

            override fun gotIt() {
                ai.knowsWhoPays = true
                knows = true
            }

            override suspend fun models() = ai.account.models()

            override fun choose(model: AiModel) = ai.account.choose(model)

            override fun limitTo(requestsPerDay: Int) = ai.account.limitTo(requestsPerDay)

            override fun keepDot(address: String?) {
                ai.dotAddress = address
                dot = address
            }

            override fun openPage(url: String) {
                try {
                    activity.startActivity(Intent(Intent.ACTION_VIEW, url.toUri()))
                } catch (_: ActivityNotFoundException) {
                    // A phone without a browser cannot show the page.
                }
            }
        }
    }
    YourAiPage(YourAiState(connection, connecting, inUse, knows, reported, dot, notRevoked), calls, onBack)
}

/** The account screen: how to connect, or the account that is connected. */
@Composable
internal fun YourAiPage(state: YourAiState, calls: YourAiCalls, onBack: () -> Unit) {
    var entering by rememberSaveable { mutableStateOf<Provider?>(null) }
    // The key was good: what comes next is the account.
    LaunchedEffect(state.connection) { if (state.connection?.ended == false) entering = null }
    val asked = entering
    if (asked != null) {
        val leave = {
            calls.cancel()
            entering = null
        }
        BackHandler(onBack = leave)
        KeyPage(asked, state.connecting?.takeIf { it.provider == asked }, calls, leave)
        return
    }
    CardoScreen(stringResource(R.string.ai_title), onBack) {
        Column(Modifier.fillMaxSize().testTag(YourAiTags.SCROLLER).verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin).padding(bottom = Space.Page)) {
            val browser = state.connecting as? Connecting.InBrowser
            when {
                browser != null -> Waiting(browser.provider, calls::cancel)
                state.connection != null && !state.connection.ended -> Connected(state, state.connection, calls)
                else -> Choices(state, calls) { entering = it }
            }
        }
    }
}

// ---- not connected -------------------------------------------------------------------------------------------------

@Composable
private fun Choices(state: YourAiState, calls: YourAiCalls, onKey: (Provider) -> Unit) {
    val ended = state.connection
    if (ended != null) {
        NoticeCard(stringResource(R.string.ai_ended), stringResource(R.string.ai_ended_body, ended.provider.label)) {
            PillButton(stringResource(R.string.ai_connect_again), { if (ended.provider.takesKey) onKey(ended.provider) else calls.signIn(ended.provider) })
        }
        Spacer(Modifier.height(Space.XL))
    } else {
        Text(stringResource(R.string.ai_intro), style = CardoType.Body, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(horizontal = Space.XS))
        Spacer(Modifier.height(Space.XL))
    }
    if (state.notRevoked) {
        NoticeCard(null, stringResource(R.string.ai_not_revoked))
        Spacer(Modifier.height(Space.XL))
    }
    TileGroup {
        tile { TextTile(stringResource(R.string.ai_who_pays_title), stringResource(R.string.ai_who_pays), it) }
        tile { TextTile(stringResource(R.string.ai_what_is_sent_title), stringResource(R.string.ai_what_is_sent), it) }
    }
    Spacer(Modifier.height(Space.XXL))
    val failed = state.connecting as? Connecting.Failed
    if (failed != null && !failed.provider.takesKey) {
        Trouble(failed)
        Spacer(Modifier.height(Space.M))
    }
    // "Connect again" already does this for a plan that ended.
    if (ended?.provider != Provider.CHATGPT) {
        PillButton(stringResource(R.string.ai_plan_button), { calls.signIn(Provider.CHATGPT) }, Modifier.testTag(YourAiTags.PLAN), if (ended == null) PillLook.Filled else PillLook.Tonal)
        Text(
            stringResource(R.string.ai_plan_note),
            style = CardoType.Small,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = Space.XS, end = Space.XS, top = Space.M, bottom = Space.XXL),
        )
    }
    var open by rememberSaveable { mutableStateOf(false) }
    Others(open) { open = !open }
    Fold(open) {
        Column {
            Spacer(Modifier.height(Space.M))
            TileGroup {
                tile { ActionTile(CardoIcons.OpenInNew, stringResource(R.string.ai_openrouter), stringResource(R.string.ai_openrouter_body), it, { calls.signIn(Provider.OPENROUTER) }, Modifier.testTag(YourAiTags.provider(Provider.OPENROUTER))) }
                tile { ActionTile(CardoIcons.Keyboard, stringResource(R.string.ai_openai_key), stringResource(R.string.ai_openai_key_body), it, { onKey(Provider.OPENAI) }, Modifier.testTag(YourAiTags.provider(Provider.OPENAI))) }
                tile { ActionTile(CardoIcons.Keyboard, stringResource(R.string.ai_claude_key), stringResource(R.string.ai_claude_key_body), it, { onKey(Provider.CLAUDE) }, Modifier.testTag(YourAiTags.provider(Provider.CLAUDE))) }
            }
        }
    }
}

@Composable
private fun Others(open: Boolean, onClick: () -> Unit) {
    val turn by animateFloatAsState(if (open) 90f else 0f, tween(if (LocalReducedMotion.current) 0 else CROSSFADE_MS), label = "turn")
    Row(
        Modifier
            .fillMaxWidth()
            .testTag(YourAiTags.OTHERS)
            .pressableTile(CardShape) { clickable(it, indication = null, role = Role.Button, onClick = onClick) }
            .semantics(mergeDescendants = true) {}
            .heightIn(min = 68.dp)
            .padding(start = Space.XL, end = Space.L, top = Space.M, bottom = Space.M),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        TileText(stringResource(R.string.ai_others), stringResource(R.string.ai_others_body), Modifier.weight(1f))
        Spacer(Modifier.width(Space.S))
        Icon(CardoIcons.ChevronForward, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(20.dp).rotate(turn))
    }
}

@Composable
private fun Fold(open: Boolean, content: @Composable () -> Unit) {
    val reduced = LocalReducedMotion.current
    AnimatedVisibility(
        open,
        enter = if (reduced) fadeIn(tween(CROSSFADE_MS)) else fadeIn() + expandVertically(),
        exit = if (reduced) fadeOut(tween(CROSSFADE_MS)) else fadeOut() + shrinkVertically(),
    ) { content() }
}

@Composable
private fun Waiting(provider: Provider, onCancel: () -> Unit) = NoticeCard(stringResource(R.string.ai_browser_title), stringResource(R.string.ai_browser_body, provider.label)) {
    PillButton(stringResource(R.string.ai_cancel), onCancel, Modifier.testTag(YourAiTags.CANCEL), PillLook.Tonal)
}

@Composable
private fun Trouble(failed: Connecting.Failed) = Text(
    troubleOf(failed),
    style = CardoType.Body,
    color = MaterialTheme.colorScheme.error,
    modifier = Modifier.fillMaxWidth().testTag(YourAiTags.TROUBLE).padding(horizontal = Space.XS).semantics { liveRegion = LiveRegionMode.Polite },
)

@Composable
private fun troubleOf(failed: Connecting.Failed): String {
    val who = failed.provider.label
    return when (val result = failed.result) {
        SignIn.NoPermission -> stringResource(R.string.ai_failed_no_permission)
        SignIn.NotTrusted -> stringResource(R.string.ai_failed_not_trusted, who)
        is SignIn.Failed -> when (result.reason) {
            AiFailure.NO_CONNECTION, AiFailure.TIMEOUT -> stringResource(R.string.ai_failed_unreachable, who)
            AiFailure.SIGN_IN_AGAIN -> stringResource(if (failed.provider.takesKey) R.string.ai_failed_refused else R.string.ai_failed_other, who)
            AiFailure.NOT_ELIGIBLE -> stringResource(R.string.ai_trouble_not_eligible, who)
            AiFailure.NO_CREDIT -> stringResource(R.string.ai_trouble_credit, who)
            AiFailure.LIMIT_REACHED -> stringResource(R.string.ai_trouble_limit, who)
            else -> stringResource(R.string.ai_failed_other, who)
        }
        null -> stringResource(R.string.ai_failed_no_browser)
        is SignIn.Done, SignIn.Cancelled -> ""
    }
}

// ---- a key ---------------------------------------------------------------------------------------------------------

/** Where a key is pasted. The key is only in this screen while it is typed, and Android keeps the screen out of pictures and recordings. */
@Composable
private fun KeyPage(provider: Provider, connecting: Connecting?, calls: YourAiCalls, onBack: () -> Unit) {
    // Not in the saved state on purpose: a turn of the phone empties the field.
    var key by remember { mutableStateOf("") }
    val checking = connecting is Connecting.Checking
    val failed = connecting as? Connecting.Failed
    val connect = { if (key.isNotBlank() && !checking) calls.useKey(provider, Secret(key.trim())) }
    PrivateWindow()
    CardoScreen(stringResource(if (provider == Provider.CLAUDE) R.string.ai_claude_key else R.string.ai_openai_key), onBack) {
        Column(Modifier.fillMaxSize().imePadding().verticalScroll(rememberScrollState()).padding(horizontal = ScreenMargin).padding(bottom = Space.Page)) {
            Text(
                stringResource(if (provider == Provider.CLAUDE) R.string.ai_claude_key_body else R.string.ai_openai_key_body),
                style = CardoType.Body,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = Space.XS),
            )
            Spacer(Modifier.height(Space.XXL))
            CardoField(
                value = key,
                onValueChange = {
                    key = it
                    if (failed != null) calls.forgetFailure()
                },
                fieldModifier = Modifier.testTag(YourAiTags.KEY),
                label = stringResource(R.string.ai_key_field, provider.label),
                problem = failed?.let { troubleOf(it) },
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Password, imeAction = ImeAction.Done),
                keyboardActions = KeyboardActions(onDone = { connect() }),
                visualTransformation = PasswordVisualTransformation(),
            )
            Text(
                stringResource(R.string.ai_key_note, provider.label),
                style = CardoType.Small,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = Space.XS, end = Space.XS, top = Space.M, bottom = Space.XL),
            )
            PillButton(
                if (checking) stringResource(R.string.ai_checking, provider.label) else stringResource(R.string.ai_key_connect),
                connect,
                Modifier.testTag(YourAiTags.KEY_CONNECT),
                look = if (key.isBlank() || checking) PillLook.Disabled else PillLook.Filled,
            )
            Spacer(Modifier.height(Space.XXL))
            TileGroup {
                provider.keysPage?.let { page -> tile { LinkTile(stringResource(R.string.ai_key_where), page, it, calls) } }
                tile { LinkTile(stringResource(R.string.ai_key_limits), provider.usagePage, it, calls) }
            }
        }
    }
}

/** Keeps this window out of screenshots, recordings and the list of recent apps while it is shown. */
@Composable
private fun PrivateWindow() {
    val window = LocalView.current.context.activity()?.window ?: return
    DisposableEffect(window) {
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
}

private tailrec fun Context.activity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.activity()
    else -> null
}

// ---- connected -----------------------------------------------------------------------------------------------------

@Composable
private fun Connected(state: YourAiState, connection: Connection, calls: YourAiCalls) {
    val provider = connection.provider
    val plan = provider == Provider.CHATGPT
    var sheet by rememberSaveable { mutableStateOf<Sheet?>(null) }
    if (!state.inUse) {
        NoticeCard(stringResource(R.string.ai_switched_off), stringResource(R.string.ai_switched_off_body)) {
            PillButton(stringResource(R.string.ai_use_it), calls::use, Modifier.testTag(YourAiTags.USE_IT))
        }
        Spacer(Modifier.height(Space.XL))
    } else if (plan && !state.knowsWhoPays) {
        NoticeCard(stringResource(R.string.ai_using_plan_notice), stringResource(R.string.ai_using_plan_notice_body)) {
            PillButton(stringResource(R.string.ai_got_it), calls::gotIt, Modifier.testTag(YourAiTags.GOT_IT))
        }
        Spacer(Modifier.height(Space.XL))
    }
    TileGroup {
        tile { shape ->
            Row(
                Modifier.fillMaxWidth().cardoTile(shape).semantics(mergeDescendants = true) {}.heightIn(min = 68.dp).padding(horizontal = Space.XL, vertical = Space.L),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowGlyph(CardoIcons.CheckCircle, tint = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(Space.L))
                val how = if (plan) stringResource(R.string.ai_using_plan) else stringResource(R.string.ai_using_key, provider.label)
                TileText(provider.label, listOfNotNull(connection.who, how).joinToString("\n"), Modifier.weight(1f))
            }
        }
        tile { ValueTile(stringResource(R.string.ai_model), connection.model?.name ?: stringResource(R.string.ai_model_none), it, { sheet = Sheet.MODEL }, Modifier.testTag(YourAiTags.MODEL), quiet = connection.model == null) }
    }

    SectionHeader(stringResource(R.string.ai_use_title))
    TileGroup {
        tile { TextTile(stringResource(R.string.ai_use_today), stringResource(R.string.ai_use_today_value, connection.requestsToday, connection.dailyLimit), it) }
        tile { TextTile(stringResource(R.string.ai_use_month), monthOf(connection, state.reported), it) }
        tile { ValueTile(stringResource(R.string.ai_limit), whole(connection.dailyLimit.toLong()), it, { sheet = Sheet.LIMIT }, Modifier.testTag(YourAiTags.LIMIT)) }
        tile { LinkTile(stringResource(R.string.ai_manage_usage), provider.usagePage, it, calls, Modifier.testTag(YourAiTags.USAGE)) }
    }

    if (plan || state.dot != null) {
        SectionHeader(stringResource(R.string.ai_dot))
        TileGroup {
            tile { ValueTile(stringResource(R.string.ai_dot_field), state.dot ?: stringResource(R.string.ai_dot_body), it, { sheet = Sheet.DOT }, Modifier.testTag(YourAiTags.DOT), quiet = state.dot == null) }
        }
    }

    SectionHeader(stringResource(R.string.ai_what_is_sent_title))
    TileGroup { tile { TextTile(null, stringResource(R.string.ai_what_is_sent), it) } }
    Spacer(Modifier.height(Space.XXL))
    PillButton(stringResource(R.string.ai_disconnect), { sheet = Sheet.DISCONNECT }, Modifier.testTag(YourAiTags.DISCONNECT), PillLook.Tonal)

    val close = { sheet = null }
    when (sheet) {
        Sheet.MODEL -> CardoSheet(close) { slideAway ->
            var models by remember { mutableStateOf<List<AiModel>?>(null) }
            LaunchedEffect(Unit) { models = calls.models() }
            ModelList(provider, models, connection.model?.id) { model ->
                calls.choose(model)
                slideAway()
            }
        }
        Sheet.LIMIT -> OptionDialog(
            stringResource(R.string.ai_limit),
            (LIMITS + connection.dailyLimit).distinct().sorted().map { DialogOption(it, whole(it.toLong())) },
            connection.dailyLimit,
            { chosen ->
                calls.limitTo(chosen)
                close()
            },
            close,
        )
        Sheet.DOT -> CardoSheet(close) { slideAway ->
            DotEditor(state.dot) { address ->
                calls.keepDot(address)
                slideAway()
            }
        }
        Sheet.DISCONNECT -> ConfirmDialog(
            stringResource(R.string.ai_disconnect_title, provider.label),
            if (plan) stringResource(R.string.ai_disconnect_plan) else stringResource(R.string.ai_disconnect_key, hostOf(provider.keysPage ?: provider.usagePage)),
            stringResource(R.string.ai_disconnect),
            {
                close()
                calls.disconnect()
            },
            close,
        )
        null -> Unit
    }
}

private enum class Sheet { MODEL, LIMIT, DOT, DISCONNECT }

private val LIMITS = listOf(25, 50, 100, 200, 500)

@Composable
private fun monthOf(connection: Connection, reported: ReportedUse?): String {
    val lines = mutableListOf(stringResource(R.string.ai_use_month_value, whole(connection.requestsThisMonth.toLong()), whole(connection.tokensThisMonth)))
    connection.estimateThisMonth?.let { lines += stringResource(R.string.ai_use_estimate, dollars(it)) }
    if (reported != null) {
        lines += stringResource(R.string.ai_use_reported, connection.provider.label, dollars(reported.thisMonth))
        val (limit, left) = reported.limit to reported.left
        if (limit != null && left != null) lines += stringResource(R.string.ai_use_left, dollars(left), dollars(limit))
    }
    return lines.joinToString("\n")
}

/** The models of the account, with a search when there are more than fit on a screen or two. */
@Composable
internal fun ModelList(provider: Provider, models: List<AiModel>?, chosen: String?, onChoose: (AiModel) -> Unit) {
    val colors = MaterialTheme.colorScheme
    var search by rememberSaveable { mutableStateOf("") }
    val shown = remember(models, search) { models.orEmpty().filter { search.isBlank() || it.name.contains(search.trim(), true) || it.id.contains(search.trim(), true) } }
    Column(Modifier.fillMaxWidth().navigationBarsPadding().imePadding().padding(start = Space.XL, end = Space.XL, bottom = Space.L)) {
        Text(stringResource(R.string.ai_model), style = CardoType.Subtitle, color = colors.onSurface, modifier = Modifier.padding(bottom = Space.L).semantics { heading() })
        when {
            models == null -> Text(stringResource(R.string.ai_checking, provider.label), style = CardoType.Body, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = Space.XL))
            models.isEmpty() -> Text(stringResource(R.string.ai_models_none, provider.label), style = CardoType.Body, color = colors.onSurfaceVariant, modifier = Modifier.padding(bottom = Space.XL))
            else -> {
                if (models.size > SEARCH_FROM) {
                    CardoField(search, { search = it }, Modifier.padding(bottom = Space.M), Modifier.testTag(YourAiTags.MODEL_SEARCH), hint = stringResource(R.string.ai_model_search), description = stringResource(R.string.ai_model_search))
                }
                LazyColumn(Modifier.fillMaxWidth().weight(1f, fill = false)) {
                    items(shown, key = { it.id }) { model ->
                        Row(
                            Modifier.fillMaxWidth().selectable(model.id == chosen, role = Role.RadioButton) { onChoose(model) }.heightIn(min = 56.dp).padding(vertical = Space.S),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            val (price, answer) = model.inputPrice to model.outputPrice
                            TileText(model.name, if (price != null && answer != null) stringResource(R.string.ai_model_price, dollars(price), dollars(answer)) else null, Modifier.weight(1f))
                            Spacer(Modifier.width(Space.M))
                            ChoiceMark(model.id == chosen)
                        }
                    }
                }
            }
        }
    }
}

private const val SEARCH_FROM = 12

/** The address of the user's dot. Only addresses of dots are kept, so a slip never sends a request to somebody else. */
@Composable
internal fun DotEditor(value: String?, onSave: (String?) -> Unit) {
    var text by rememberSaveable { mutableStateOf(value.orEmpty()) }
    var wrong by rememberSaveable { mutableStateOf(false) }
    val save = {
        val address = dotAddressOf(text)
        if (address != null) onSave(address) else wrong = true
    }
    val remove = if (value != null) SheetDelete(stringResource(R.string.ai_dot_remove), "your_ai_dot_remove") { onSave(null) } else null
    SheetColumn(stringResource(R.string.ai_dot), delete = remove) {
        Text(stringResource(R.string.ai_dot_body), style = CardoType.Body, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Spacer(Modifier.height(Space.L))
        CardoField(
            value = text,
            onValueChange = {
                text = it.trim()
                wrong = false
            },
            fieldModifier = Modifier.testTag(YourAiTags.DOT_FIELD),
            hint = stringResource(R.string.ai_dot_hint),
            description = stringResource(R.string.ai_dot_field),
            problem = if (wrong) stringResource(R.string.ai_dot_wrong) else null,
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.None, autoCorrectEnabled = false, keyboardType = KeyboardType.Email, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { save() }),
        )
        Spacer(Modifier.height(Space.XL))
        PillButton(stringResource(R.string.ai_save), save, Modifier.testTag(YourAiTags.DOT_SAVE), if (text.isBlank()) PillLook.Disabled else PillLook.Filled)
    }
}

private val DOT_ADDRESS = Regex("[a-z0-9][a-z0-9._%+-]{0,63}@dotmail\\.com")

internal fun dotAddressOf(text: String): String? = text.trim().lowercase(Locale.ROOT).takeIf(DOT_ADDRESS::matches)

// ---- parts ---------------------------------------------------------------------------------------------------------

/** Something the user has to know now, with what they can do about it. */
@Composable
private fun NoticeCard(title: String?, body: String, actions: (@Composable () -> Unit)? = null) {
    val colors = MaterialTheme.colorScheme
    Column(Modifier.fillMaxWidth().cardoTile(CardShape).padding(Space.XL).semantics { liveRegion = LiveRegionMode.Polite }) {
        if (title != null) {
            Text(title, style = CardoType.Subtitle, color = colors.onSurface, modifier = Modifier.semantics { heading() })
            Spacer(Modifier.height(Space.S))
        }
        Text(body, style = CardoType.Body, color = colors.onSurfaceVariant)
        if (actions != null) {
            Spacer(Modifier.height(Space.XL))
            actions()
        }
    }
}

/** Something to read, not to press. */
@Composable
private fun TextTile(title: String?, body: String, shape: Shape) {
    Column(Modifier.fillMaxWidth().cardoTile(shape).semantics(mergeDescendants = true) {}.padding(horizontal = Space.XL, vertical = Space.L)) {
        if (title != null) TileText(title, body) else Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** A page of the provider, with its address in view because it opens in the browser. */
@Composable
private fun LinkTile(title: String, page: String, shape: Shape, calls: YourAiCalls, modifier: Modifier = Modifier) =
    ActionTile(CardoIcons.Link, title, hostOf(page), shape, { calls.openPage(page) }, modifier, trailing = CardoIcons.OpenInNew)

private fun hostOf(page: String): String = page.toUri().host.orEmpty()

@Composable
private fun whole(number: Long): String = NumberFormat.getIntegerInstance(numbers()).format(number)

/** Two decimals, and as many as it takes for less than a cent, so that a small use does not read as nothing. */
@Composable
private fun dollars(amount: Double): String = NumberFormat.getNumberInstance(numbers()).apply {
    minimumFractionDigits = 2
    maximumFractionDigits = if (amount in 0.0001..0.01) 4 else 2
}.format(amount)

@Composable
private fun numbers(): Locale = androidx.compose.ui.platform.LocalConfiguration.current.locales[0]
