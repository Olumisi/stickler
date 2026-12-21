package com.isedalabs.stickler.pane

import android.provider.Settings
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.isedalabs.stickler.core.data.Task
import com.isedalabs.stickler.core.data.TaskStatus
import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.time.Instant

/**
 * Smoke test: the pane's overlay window can be added, composes and lays out without crashing
 * (Phase 2b report, Blocker 1: a self-recursive composable crashed it on first layout).
 */
@RunWith(AndroidJUnit4::class)
class PaneWindowTest {

    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val context = instrumentation.targetContext
    private var window: PaneWindow? = null

    @Before
    fun grantOverlay() {
        shell("appops set ${context.packageName} SYSTEM_ALERT_WINDOW allow")
        // The appop change can take a moment to be visible to the app.
        repeat(20) {
            if (Settings.canDrawOverlays(context)) return
            Thread.sleep(100)
        }
        assumeTrue("Overlay permission couldn't be granted", Settings.canDrawOverlays(context))
    }

    @After
    fun tearDown() {
        instrumentation.runOnMainSync { window?.remove() }
    }

    @Test
    fun showsComposesAndRemoves() {
        val task = Task(id = 42, title = "Stretch", scheduledAt = Instant.now(), status = TaskStatus.Due)
        var added = false
        instrumentation.runOnMainSync {
            window = PaneWindow(context) { _, _ -> }
            added = window!!.show(PaneState(task, canSnooze = true, moreDue = 1))
        }
        assertTrue(added)

        // Let composition and the first layout pass run; a recursion crash would happen here.
        waitUntil { (window?.rootView?.width ?: 0) > 0 }
        val view = window!!.rootView!!
        assertTrue(view.isAttachedToWindow)
        assertTrue(view.height > 0)

        // Updating in place for another task keeps the same window.
        instrumentation.runOnMainSync {
            assertTrue(window!!.show(PaneState(task.copy(id = 43), canSnooze = false, moreDue = 0)))
        }
        instrumentation.waitForIdleSync()
        assertTrue(window!!.rootView === view)

        instrumentation.runOnMainSync { window!!.remove() }
        assertNull(window!!.rootView)
        assertFalse(view.isAttachedToWindow)
    }

    private fun waitUntil(condition: () -> Boolean) {
        repeat(50) {
            instrumentation.waitForIdleSync()
            if (condition()) return
            Thread.sleep(100)
        }
        assertTrue("Timed out waiting for the pane to lay out", condition())
    }

    private fun shell(command: String) {
        instrumentation.uiAutomation.executeShellCommand(command).close()
    }
}
