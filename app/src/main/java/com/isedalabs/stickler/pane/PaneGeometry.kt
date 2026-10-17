package com.isedalabs.stickler.pane

import java.time.Duration
import java.time.Instant

/** Pure placement maths for the pane window, in screen pixels. */
object PaneGeometry {
    /** The x that puts a window [width] wide against the left or right edge, whichever its centre is nearer. */
    fun snapToEdge(x: Int, width: Int, screenWidth: Int): Int =
        if (x + width / 2 < screenWidth / 2) 0 else (screenWidth - width).coerceAtLeast(0)

    /** Keeps a window [size] long fully on a screen [screenSize] long (pinned to 0 if it doesn't fit). */
    fun clampOnScreen(position: Int, size: Int, screenSize: Int): Int =
        position.coerceIn(0, (screenSize - size).coerceAtLeast(0))
}

/** How long a task has been due, for "Due 1 h 5 min ago". */
data class DueSince(val hours: Long, val minutes: Long) {
    companion object {
        /** Whole minutes since [scheduledAt]; zero if the clock says it isn't due yet. */
        fun between(scheduledAt: Instant, now: Instant): DueSince {
            val total = Duration.between(scheduledAt, now).toMinutes().coerceAtLeast(0)
            return DueSince(total / 60, total % 60)
        }
    }
}
