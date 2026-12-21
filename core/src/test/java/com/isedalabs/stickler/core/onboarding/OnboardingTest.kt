package com.isedalabs.stickler.core.onboarding

import com.isedalabs.stickler.core.onboarding.OnboardingStep.Battery
import com.isedalabs.stickler.core.onboarding.OnboardingStep.ExactAlarms
import com.isedalabs.stickler.core.onboarding.OnboardingStep.FullScreen
import com.isedalabs.stickler.core.onboarding.OnboardingStep.Notifications
import com.isedalabs.stickler.core.onboarding.OnboardingStep.Overlay
import com.isedalabs.stickler.core.onboarding.OnboardingStep.TryIt
import com.isedalabs.stickler.core.onboarding.OnboardingStep.Welcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OnboardingTest {

    private val fresh = OnboardingInput(
        notificationsAllowed = false,
        exactAlarmsAllowed = false,
        overlayAllowed = false,
        batteryOptimisationIgnored = false,
        manufacturer = "Google",
    )

    @Test
    fun freshInstall_onPixel_showsEveryPermissionStep_butNotBattery() {
        assertEquals(listOf(Welcome, Notifications, ExactAlarms, Overlay, FullScreen, TryIt), Onboarding.steps(fresh))
    }

    @Test
    fun samsungAndXiaomi_getTheBatteryStep_beforeTryIt() {
        listOf("samsung", "Xiaomi", " Redmi ").forEach { maker ->
            val steps = Onboarding.steps(fresh.copy(manufacturer = maker))
            assertEquals(maker, listOf(Battery, TryIt), steps.takeLast(2))
        }
    }

    @Test
    fun batteryStep_skippedWhenAlreadyExempt() {
        assertFalse(Battery in Onboarding.steps(fresh.copy(manufacturer = "samsung", batteryOptimisationIgnored = true)))
    }

    @Test
    fun grantedPermissions_areLeftOut_butFullScreenAndTryItAlwaysShow() {
        val all = fresh.copy(notificationsAllowed = true, exactAlarmsAllowed = true, overlayAllowed = true)
        assertEquals(listOf(Welcome, FullScreen, TryIt), Onboarding.steps(all))
    }

    @Test
    fun android12_withNotificationsOn_skipsTheNotificationsStep() {
        // On 12 notifications are on by default, so the input says allowed and the step is left out.
        assertFalse(Notifications in Onboarding.steps(fresh.copy(notificationsAllowed = true)))
    }

    @Test
    fun everyStepCanBeSkipped_whenOverlayIsNotRequired() {
        OnboardingStep.entries.forEach {
            assertTrue("$it", Onboarding.canSkip(it, granted = false, requireOverlay = false))
        }
    }

    @Test
    fun overlayCantBeSkipped_whenRequired_untilGranted() {
        assertFalse(Onboarding.canSkip(Overlay, granted = false, requireOverlay = true))
        assertTrue(Onboarding.canSkip(Overlay, granted = true, requireOverlay = true))
        assertTrue(Onboarding.canSkip(ExactAlarms, granted = false, requireOverlay = true))
    }
}
