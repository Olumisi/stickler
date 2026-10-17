package com.isedalabs.stickler.pane

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Instant

class PaneGeometryTest {

    @Test
    fun snapToEdge_goesToTheNearerEdge() {
        // Screen 1000 wide, bubble 100 wide.
        assertEquals(0, PaneGeometry.snapToEdge(x = 300, width = 100, screenWidth = 1000))
        assertEquals(900, PaneGeometry.snapToEdge(x = 600, width = 100, screenWidth = 1000))
        assertEquals(0, PaneGeometry.snapToEdge(x = -50, width = 100, screenWidth = 1000))
        assertEquals(900, PaneGeometry.snapToEdge(x = 1200, width = 100, screenWidth = 1000))
    }

    @Test
    fun snapToEdge_centreExactlyInTheMiddle_goesRight() {
        assertEquals(900, PaneGeometry.snapToEdge(x = 450, width = 100, screenWidth = 1000))
    }

    @Test
    fun clampOnScreen_keepsTheWindowFullyVisible() {
        assertEquals(0, PaneGeometry.clampOnScreen(position = -20, size = 100, screenSize = 1000))
        assertEquals(400, PaneGeometry.clampOnScreen(position = 400, size = 100, screenSize = 1000))
        assertEquals(900, PaneGeometry.clampOnScreen(position = 950, size = 100, screenSize = 1000))
    }

    @Test
    fun clampOnScreen_windowLargerThanScreen_pinsToZero() {
        assertEquals(0, PaneGeometry.clampOnScreen(position = 30, size = 1200, screenSize = 1000))
    }

    private val due = Instant.parse("2026-10-16T12:00:00Z")

    @Test
    fun dueSince_wholeMinutesAndHours() {
        assertEquals(DueSince(0, 0), DueSince.between(due, due.plusSeconds(59)))
        assertEquals(DueSince(0, 12), DueSince.between(due, due.plusSeconds(12 * 60 + 30)))
        assertEquals(DueSince(1, 5), DueSince.between(due, due.plusSeconds(65 * 60)))
    }

    @Test
    fun dueSince_beforeTheTaskTime_isZero() {
        assertEquals(DueSince(0, 0), DueSince.between(due, due.minusSeconds(30)))
    }
}
