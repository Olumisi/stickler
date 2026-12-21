package com.isedalabs.stickler.core.onboarding

import com.isedalabs.stickler.core.reminder.PaneConfig

/** First-run steps (spec: Phase 5 onboarding; Android version table). */
enum class OnboardingStep {
    /** What Stickler does. */
    Welcome,

    /** Notifications: runtime permission on 13+; on 12 only if the user turned them off. */
    Notifications,

    /** Exact alarms (`SCHEDULE_EXACT_ALARM`), denied by default on fresh installs from Android 14. */
    ExactAlarms,

    /** "Display over other apps" for the Stickler pane: strongly encouraged. */
    Overlay,

    /** Optional full-screen takeover over the lock screen (opt-in, off by default). */
    FullScreen,

    /** Battery optimisation, on makers known to stop background alarms. */
    Battery,

    /** Schedule a test reminder in a minute: the fastest way to a working reminder. */
    TryIt,
}

/** What the device grants now, read once when onboarding starts. */
data class OnboardingInput(
    val notificationsAllowed: Boolean,
    val exactAlarmsAllowed: Boolean,
    val overlayAllowed: Boolean,
    val batteryOptimisationIgnored: Boolean,
    val manufacturer: String,
)

object Onboarding {

    /**
     * Makers whose battery management is known to stop background alarms (spec: "Some manufacturers
     * (notably Samsung and Xiaomi) stop background alarms aggressively"). Matched on `Build.MANUFACTURER`.
     */
    private val AGGRESSIVE_BATTERY_MAKERS = setOf(
        "samsung", "xiaomi", "redmi", "poco", "huawei", "honor", "oppo", "vivo", "realme", "oneplus", "meizu", "asus",
    )

    /**
     * The steps to show, in order. Permission steps already granted are left out, so a reinstall
     * with everything allowed goes Welcome → Full screen → Try it.
     */
    fun steps(input: OnboardingInput): List<OnboardingStep> = buildList {
        add(OnboardingStep.Welcome)
        if (!input.notificationsAllowed) add(OnboardingStep.Notifications)
        if (!input.exactAlarmsAllowed) add(OnboardingStep.ExactAlarms)
        if (!input.overlayAllowed) add(OnboardingStep.Overlay)
        add(OnboardingStep.FullScreen)
        if (needsBatteryStep(input.manufacturer, input.batteryOptimisationIgnored)) add(OnboardingStep.Battery)
        add(OnboardingStep.TryIt)
    }

    fun needsBatteryStep(manufacturer: String, ignored: Boolean): Boolean =
        !ignored && manufacturer.trim().lowercase() in AGGRESSIVE_BATTERY_MAKERS

    /**
     * Whether the user can move past [step] without granting it. Everything degrades gracefully
     * (CLAUDE.md) except the overlay when `requireOverlayPermission` is on.
     */
    fun canSkip(step: OnboardingStep, granted: Boolean, requireOverlay: Boolean = PaneConfig.requireOverlayPermission): Boolean =
        granted || step != OnboardingStep.Overlay || !requireOverlay
}
