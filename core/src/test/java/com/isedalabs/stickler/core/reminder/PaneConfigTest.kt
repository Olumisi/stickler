package com.isedalabs.stickler.core.reminder

import com.isedalabs.stickler.core.data.Task
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant

/** The two pane flags (spec: Stickler pane rules), pinned to their v1 values and tested both ways. */
class PaneConfigTest {

    @Test
    fun v1Values() {
        assertTrue(PaneConfig.allowShrinkToBubble)
        assertFalse(PaneConfig.requireOverlayPermission)
    }

    @Test
    fun canShrink_followsAllowShrinkToBubble() {
        assertTrue(PanePolicy.canShrink())
        assertTrue(PanePolicy.canShrink(allow = true))
        assertFalse(PanePolicy.canShrink(allow = false))
    }

    @Test
    fun appUsable_withV1Config_doesNotNeedTheOverlayPermission() {
        assertTrue(PanePolicy.appUsable(overlayGranted = true))
        assertTrue(PanePolicy.appUsable(overlayGranted = false))
    }

    @Test
    fun appUsable_whenPermissionRequired_blocksUntilGranted() {
        assertTrue(PanePolicy.appUsable(overlayGranted = true, require = true))
        assertFalse(PanePolicy.appUsable(overlayGranted = false, require = true))
    }

    private val noon = Instant.parse("2026-10-16T12:00:00Z")

    private fun task(id: Long, at: Instant) = Task(id = id, title = "t$id", scheduledAt = at)

    @Test
    fun currentTask_isTheLatestDue() {
        val due = listOf(task(3, noon), task(1, noon.plusSeconds(600)), task(2, noon.minusSeconds(600)))

        assertEquals(1L, PanePolicy.currentTask(due)?.id)
    }

    @Test
    fun currentTask_sameTime_isTheMostRecentlyAdded() {
        assertEquals(5L, PanePolicy.currentTask(listOf(task(5, noon), task(4, noon)))?.id)
    }

    @Test
    fun currentTask_noneDue_isNull() {
        assertNull(PanePolicy.currentTask(emptyList()))
    }
}
