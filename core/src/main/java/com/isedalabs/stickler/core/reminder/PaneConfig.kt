package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Task

/**
 * Stickler pane switches (spec: Stickler pane rules). App config, not user settings: either
 * decision can be reversed by changing one value here (and the tests that pin it).
 */
object PaneConfig {
    /** `true`: the user can shrink the pane to a bubble at the screen edge. `false`: it stays full size. */
    const val allowShrinkToBubble = true

    /** `false`: without "Display over other apps", reminders fall back to notifications. `true`: the app is blocked until granted. */
    const val requireOverlayPermission = false
}

/** Pane decisions, with the flags as parameters so tests cover both values. */
object PanePolicy {
    fun canShrink(allow: Boolean = PaneConfig.allowShrinkToBubble): Boolean = allow

    /** Whether the app can be used at all, given the overlay permission. */
    fun appUsable(overlayGranted: Boolean, require: Boolean = PaneConfig.requireOverlayPermission): Boolean =
        overlayGranted || !require

    /**
     * The task the pane shows when several are due: the latest-due one, which is the one the handover
     * rule (Phase 3) keeps active. Same-time ties go to the most recently added.
     */
    fun currentTask(due: List<Task>): Task? =
        due.maxWithOrNull(compareBy<Task>({ it.scheduledAt }, { it.id }))
}
