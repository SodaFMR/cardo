package io.github.sodafmr.cardo.ui.onboarding

/** The six first-run steps, in order. */
enum class OnboardingStep { WELCOME, PRIVACY, MICROPHONE, ASSISTANT, BATTERY, TRY_IT }

/**
 * Everything the onboarding screen shows. P7 owns it: it advances [step] on [OnboardingCallbacks.next] and
 * [OnboardingCallbacks.back], and refreshes the setup flags whenever the user comes back from a settings screen.
 *
 * @param micGranted RECORD_AUDIO is granted.
 * @param isDefaultAssistant Cardo is the system's digital assistant app.
 * @param batteryUnrestricted Cardo is exempt from battery optimisation.
 * @param manufacturer `Build.MANUFACTURER`, matched case-insensitively to pick the battery guide.
 * @param heardWake the try-it step heard "Cardo".
 */
data class OnboardingUiState(
    val step: OnboardingStep,
    val micGranted: Boolean,
    val isDefaultAssistant: Boolean,
    val batteryUnrestricted: Boolean,
    val manufacturer: String,
    val heardWake: Boolean,
)

/** What the onboarding screen asks of its host. The screen never touches permissions or settings itself. */
interface OnboardingCallbacks {
    /** Continue, or skip a step that can be set up later. */
    fun next()

    /** Back to the previous step (the back button or the system back gesture). */
    fun back()

    /** Show the system microphone permission dialog. */
    fun requestMicrophone()

    /** Open Settings › Default apps › Digital assistant app. */
    fun openAssistantSettings()

    /** Open the battery optimisation setting for Cardo. */
    fun openBatterySettings()

    /** The try-it step is on screen: start listening for "Cardo" and feed the level. */
    fun startTryIt()

    /** The try-it step left the screen: stop listening. */
    fun stopTryIt()

    /** Onboarding is done (or the user chose to try Cardo later). */
    fun finish()
}
