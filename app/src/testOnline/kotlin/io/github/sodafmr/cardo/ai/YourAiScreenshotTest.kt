package io.github.sodafmr.cardo.ai

import android.app.Application
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.sodafmr.cardo.net.ai.AiFailure
import io.github.sodafmr.cardo.net.ai.AiModel
import io.github.sodafmr.cardo.net.ai.Connection
import io.github.sodafmr.cardo.net.ai.Provider
import io.github.sodafmr.cardo.net.ai.ReportedUse
import io.github.sodafmr.cardo.net.ai.Secret
import io.github.sodafmr.cardo.net.ai.SignIn
import io.github.sodafmr.cardo.testing.Devices
import io.github.sodafmr.cardo.testing.SheetFrame
import io.github.sodafmr.cardo.testing.record
import io.github.sodafmr.cardo.testing.step
import io.github.sodafmr.cardo.testing.themed
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Writes down what the account screen asks for. */
internal class RecordingYourAi(private val models: List<AiModel> = AiSamples.models) : YourAiCalls {
    val calls = mutableListOf<String>()
    var key: Secret? = null

    override fun signIn(provider: Provider) { calls += "sign in $provider" }
    override fun useKey(provider: Provider, key: Secret) { calls += "key $provider"; this.key = key }
    override fun cancel() { calls += "cancel" }
    override fun forgetFailure() { calls += "forget" }
    override fun disconnect() { calls += "disconnect" }
    override fun use() { calls += "use" }
    override fun gotIt() { calls += "got it" }
    override suspend fun models() = models
    override fun choose(model: AiModel) { calls += "model ${model.id}" }
    override fun limitTo(requestsPerDay: Int) { calls += "limit $requestsPerDay" }
    override fun keepDot(address: String?) { calls += "dot $address" }
    override fun openPage(url: String) { calls += url }
}

internal object AiSamples {
    val models = listOf(AiModel("one-large", "One Large", 2.0, 10.0), AiModel("one-small", "One Small", 0.1, 0.5), AiModel("two", "Two", 1.0, 5.0))
    val plan = Connection(Provider.CHATGPT, "alex@example.com", AiModel("one-large", "One Large"), ended = false, requestsToday = 12, dailyLimit = 100, requestsThisMonth = 340, tokensThisMonth = 412_800, estimateThisMonth = null)
    val router = Connection(Provider.OPENROUTER, null, models[0], ended = false, requestsToday = 3, dailyLimit = 50, requestsThisMonth = 41, tokensThisMonth = 52_310, estimateThisMonth = 0.1734)
    val key = Connection(Provider.CLAUDE, null, models[1], ended = false, requestsToday = 0, dailyLimit = 100, requestsThisMonth = 2, tokensThisMonth = 1_900, estimateThisMonth = 0.0006)
}

/** Goldens of the account screen: before connecting, while it connects, what can go wrong, and connected. */
@RunWith(AndroidJUnit4::class)
@Config(qualifiers = Devices.PHONE, application = Application::class)
class YourAiScreenshotTest {
    @get:Rule
    val rule = createComposeRule()

    private fun show(state: YourAiState, dark: Boolean = false) {
        rule.themed(dark) { YourAiPage(state, RecordingYourAi()) {} }
        rule.mainClock.advanceTimeBy(1_000)
    }

    private fun shot(variant: String, state: YourAiState = YourAiState(), dark: Boolean = false, scrollTo: String? = null) {
        show(state, dark)
        if (scrollTo != null) rule.onNodeWithTag(scrollTo).performScrollTo()
        rule.record("ai", "YourAi", variant)
    }

    // ---- not connected ---------------------------------------------------------------------------------------------

    @Test fun connectEnLight() = shot("connect_en_light")
    @Config(qualifiers = Devices.PHONE_ES) @Test fun connectEsDark() = shot("connect_es_dark", dark = true)

    private fun others(variant: String, dark: Boolean) {
        show(YourAiState(), dark)
        rule.onNodeWithTag(YourAiTags.OTHERS).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(YourAiTags.provider(Provider.CLAUDE)).performScrollTo()
        rule.record("ai", "YourAi", variant)
    }

    @Test fun othersEnDark() = others("others_en_dark", dark = true)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun othersEsLight() = others("others_es_light", dark = false)

    @Test fun browserEnLight() = shot("browser_en_light", YourAiState(connecting = Connecting.InBrowser(Provider.CHATGPT)))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun failedEsLight() = shot("failed_es_light", YourAiState(connecting = Connecting.Failed(Provider.CHATGPT, SignIn.NoPermission)), scrollTo = YourAiTags.PLAN)
    @Test fun endedEnLight() = shot("ended_en_light", YourAiState(AiSamples.plan.copy(ended = true)))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun notRevokedEsDark() = shot("not_revoked_es_dark", YourAiState(notRevoked = true), dark = true)

    private fun key(variant: String, state: YourAiState, dark: Boolean) {
        show(state, dark)
        rule.onNodeWithTag(YourAiTags.OTHERS).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(YourAiTags.provider(Provider.CLAUDE)).performScrollTo().performClick()
        rule.mainClock.advanceTimeBy(1_000)
        rule.onNodeWithTag(YourAiTags.KEY).performTextInput("made-up-key-for-tests")
        rule.step()
        rule.record("ai", "YourAiKey", variant)
    }

    @Test fun keyEnLight() = key("en_light", YourAiState(), dark = false)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun keyRefusedEsDark() = key("refused_es_dark", YourAiState(connecting = Connecting.Failed(Provider.CLAUDE, SignIn.Failed(AiFailure.SIGN_IN_AGAIN))), dark = true)
    @Test fun keyCheckingEnDark() = key("checking_en_dark", YourAiState(connecting = Connecting.Checking(Provider.CLAUDE)), dark = true)

    // ---- connected -------------------------------------------------------------------------------------------------

    @Test fun planFirstTimeEnLight() = shot("plan_first_time_en_light", YourAiState(AiSamples.plan, knowsWhoPays = false))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun planEsDark() = shot("plan_es_dark", YourAiState(AiSamples.plan, dot = "mia@dotmail.com"), dark = true)
    @Test fun planEndEnDark() = shot("plan_end_en_dark", YourAiState(AiSamples.plan), dark = true, scrollTo = YourAiTags.DISCONNECT)
    @Config(qualifiers = Devices.PHONE_ES) @Test fun routerEsLight() = shot("router_es_light", YourAiState(AiSamples.router, reported = ReportedUse(0.21, 5.0, 4.79)))
    @Test fun keyConnectedEnLight() = shot("key_en_light", YourAiState(AiSamples.key))
    @Config(qualifiers = Devices.PHONE_ES) @Test fun notInUseEsLight() = shot("not_in_use_es_light", YourAiState(AiSamples.key, inUse = false))

    @Test
    fun modelsEnLight() {
        rule.themed { SheetFrame { ModelList(Provider.OPENROUTER, AiSamples.models, "one-small") {} } }
        rule.record("ai", "YourAiModels", "en_light")
    }

    @Config(qualifiers = Devices.PHONE_ES)
    @Test
    fun modelsSearchEsDark() {
        rule.themed(dark = true) { SheetFrame { ModelList(Provider.OPENROUTER, List(40) { AiModel("m$it", "Modelo $it", 0.1 * it, 0.5 * it) }, "m2") {} } }
        rule.record("ai", "YourAiModels", "search_es_dark")
    }

    @Config(qualifiers = Devices.PHONE_ES)
    @Test
    fun dotEsLight() {
        rule.themed { SheetFrame { DotEditor("mia@dotmail.com") {} } }
        rule.record("ai", "YourAiDot", "es_light")
    }

    @Test
    fun disconnectEnDark() {
        show(YourAiState(AiSamples.plan), dark = true)
        rule.onNodeWithTag(YourAiTags.DISCONNECT).performScrollTo().performClick()
        rule.record("ai", "YourAiDisconnect", "en_dark", dialog = true)
    }

    // ---- other windows ---------------------------------------------------------------------------------------------

    @Config(qualifiers = Devices.TABLET) @Test fun tabletEnLight() = shot("tablet_en_light")
    @Config(qualifiers = Devices.TABLET_ES) @Test fun planTabletEsDark() = shot("plan_tablet_es_dark", YourAiState(AiSamples.plan), dark = true)
    @Config(qualifiers = Devices.LANDSCAPE_ES) @Test fun landscapeEsDark() = shot("landscape_es_dark", dark = true)
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200EsLight() = shot("font200_es_light")
    @Config(qualifiers = Devices.PHONE_ES, fontScale = 2f) @Test fun font200ButtonEsLight() = shot("font200_button_es_light", scrollTo = YourAiTags.OTHERS)
    @Config(fontScale = 2f) @Test fun planFont200EnDark() = shot("plan_font200_en_dark", YourAiState(AiSamples.plan), dark = true, scrollTo = YourAiTags.LIMIT)
}
