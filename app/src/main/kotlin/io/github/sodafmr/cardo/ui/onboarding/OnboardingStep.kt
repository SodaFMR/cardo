package io.github.sodafmr.cardo.ui.onboarding

import io.github.sodafmr.cardo.brain.Lang
import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.net.NetMode

/** The first-run steps, in the order they are shown. The language comes first, before any text has to be read. */
enum class OnboardingStep { LANGUAGE, WELCOME, ABILITIES, MODE, MICROPHONE, ASSISTANT, VOICE, WAKE, PERMISSIONS, DONE }

/**
 * The steps this phone goes through. The voice step needs the microphone and a voice engine to talk to; without
 * either it is left out and offered later in Settings.
 */
fun onboardingSteps(micGranted: Boolean, voiceAvailable: Boolean): List<OnboardingStep> =
    OnboardingStep.entries.filter { it != OnboardingStep.VOICE || (micGranted && voiceAvailable) }

/** The step after [step] among [steps], or null after the last one. [step] itself need not be among them. */
fun nextStep(step: OnboardingStep, steps: List<OnboardingStep>): OnboardingStep? = steps.firstOrNull { it.ordinal > step.ordinal }

/** The step before [step] among [steps], or null on the first one. */
fun previousStep(step: OnboardingStep, steps: List<OnboardingStep>): OnboardingStep? = steps.lastOrNull { it.ordinal < step.ordinal }

/**
 * Where setup continues after the app was closed half way: the step that was showing, by its saved name. A step that
 * this phone no longer shows gives way to the next one, and an unknown or missing name starts from the language.
 */
fun resumeStep(saved: String?, steps: List<OnboardingStep>): OnboardingStep {
    val step = OnboardingStep.entries.firstOrNull { it.name == saved } ?: return steps.first()
    return if (step in steps) step else nextStep(step, steps) ?: steps.last()
}

/** The permissions setup offers, one row each. Cardo asks for any other the first time a request needs it. */
val SetupPermissions = listOf(CardoPermission.NOTIFICATIONS_POST, CardoPermission.CONTACTS, CardoPermission.CALL_PHONE, CardoPermission.CALENDAR)

/**
 * Everything the onboarding screen shows. Its host advances [step] on [OnboardingCallbacks.next] and
 * [OnboardingCallbacks.back], and refreshes the flags whenever the user comes back from a system screen.
 *
 * @param steps the steps of this phone, see [onboardingSteps].
 * @param lang the language chosen so far.
 * @param modes what this app can offer; an app without internet permission offers only [NetMode.OFFLINE].
 * @param mode what the user chose, null while undecided.
 * @param micAsked the system has already shown its microphone question once.
 * @param isDefaultAssistant Cardo is the system's digital assistant app.
 * @param batteryUnrestricted Cardo is exempt from battery optimisation.
 * @param manufacturer `Build.MANUFACTURER`, matched case-insensitively to pick the battery guide.
 * @param permissions live grant state of [SetupPermissions]; a missing entry counts as not granted.
 * @param bareWakeWord the wake phrase is "Cardo" alone.
 */
data class OnboardingUiState(
    val step: OnboardingStep,
    val steps: List<OnboardingStep> = OnboardingStep.entries,
    val lang: Lang = Lang.EN,
    val modes: Set<NetMode> = setOf(NetMode.OFFLINE, NetMode.ONLINE_ANSWERS),
    val mode: NetMode? = null,
    val micGranted: Boolean = false,
    val micAsked: Boolean = false,
    val isDefaultAssistant: Boolean = false,
    val batteryUnrestricted: Boolean = false,
    val manufacturer: String = "",
    val permissions: Map<CardoPermission, Boolean> = emptyMap(),
    val bareWakeWord: Boolean = false,
)

/** What the onboarding screen asks of its host. The screen never touches permissions or settings itself. */
interface OnboardingCallbacks {
    /** Continue, or leave a step for later. */
    fun next()

    /** Back to the previous step (the back button or the system back gesture). */
    fun back()

    fun chooseLanguage(lang: Lang)

    fun chooseMode(mode: NetMode)

    /** Show the system microphone question. */
    fun requestMicrophone()

    /** Open the system screen where the digital assistant app is chosen. */
    fun openAssistantSettings()

    /** Open the battery optimisation setting for Cardo. */
    fun openBatterySettings()

    /** Ask for one of [SetupPermissions]. */
    fun grant(permission: CardoPermission)

    /** Setup is done. */
    fun finish()
}
