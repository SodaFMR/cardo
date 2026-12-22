package io.github.sodafmr.cardo.ui.onboarding

import io.github.sodafmr.cardo.brain.schema.CardoPermission
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.ABILITIES
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.ASSISTANT
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.DONE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.LANGUAGE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.MICROPHONE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.MODE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.PERMISSIONS
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.VOICE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.WAKE
import io.github.sodafmr.cardo.ui.onboarding.OnboardingStep.WELCOME
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OnboardingStepTest {
    private val all = onboardingSteps(micGranted = true, voiceAvailable = true)
    private val noVoice = onboardingSteps(micGranted = false, voiceAvailable = true)

    @Test
    fun theLanguageComesFirstAndTheOrderIsTheOneOfTheSetup() {
        assertEquals(listOf(LANGUAGE, WELCOME, ABILITIES, MODE, MICROPHONE, ASSISTANT, VOICE, WAKE, PERMISSIONS, DONE), all)
    }

    @Test
    fun theVoiceStepNeedsTheMicrophoneAndAVoiceEngine() {
        assertEquals(all - VOICE, noVoice)
        assertEquals(all - VOICE, onboardingSteps(micGranted = true, voiceAvailable = false))
    }

    @Test
    fun nextAndBackWalkTheStepsOfThisPhone() {
        assertEquals(WELCOME, nextStep(LANGUAGE, all))
        assertEquals(VOICE, nextStep(ASSISTANT, all))
        assertEquals(WAKE, nextStep(ASSISTANT, noVoice))
        assertNull(nextStep(DONE, all))
        assertEquals(ASSISTANT, previousStep(WAKE, noVoice))
        assertEquals(VOICE, previousStep(WAKE, all))
        assertNull(previousStep(LANGUAGE, all))
    }

    @Test
    fun everyStepIsReachedOnceGoingForwardAndBack() {
        assertEquals(all, generateSequence(LANGUAGE) { nextStep(it, all) }.toList())
        assertEquals(noVoice.reversed(), generateSequence(DONE) { previousStep(it, noVoice) }.toList())
    }

    @Test
    fun setupResumesWhereItWasLeft() {
        for (step in all) assertEquals(step, resumeStep(step.name, all))
    }

    @Test
    fun aStepThisPhoneNoLongerShowsGivesWayToTheNextOne() {
        assertEquals(WAKE, resumeStep(VOICE.name, noVoice))
    }

    @Test
    fun anUnknownOrMissingStepStartsFromTheLanguage() {
        assertEquals(LANGUAGE, resumeStep(null, all))
        assertEquals(LANGUAGE, resumeStep("", all))
        assertEquals(LANGUAGE, resumeStep("PRIVACY", all))
    }

    @Test
    fun setupOffersFourPermissionsAndNotTheMicrophone() {
        assertEquals(4, SetupPermissions.size)
        assertEquals(false, CardoPermission.MICROPHONE in SetupPermissions)
    }
}
