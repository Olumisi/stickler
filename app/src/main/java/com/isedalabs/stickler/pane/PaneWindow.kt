package com.isedalabs.stickler.pane

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.WindowManager
import android.widget.FrameLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import com.isedalabs.stickler.core.reminder.PanePolicy
import com.isedalabs.stickler.ui.theme.SticklerTheme
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The pane's overlay window (`TYPE_APPLICATION_OVERLAY`). It wraps its content, so it never covers
 * more than the card or bubble: touches anywhere else reach the app underneath, and Android 12's
 * untrusted-touch blocking doesn't apply. It isn't focusable, so Back and the keyboard stay with
 * that app. Not shown on the lock screen (overlays sit below the keyguard).
 *
 * Single use: after [remove], create a new one.
 */
class PaneWindow(
    private val context: Context,
    private val onAction: (taskId: Long, action: String) -> Unit,
) {
    private val windowManager = context.getSystemService(WindowManager::class.java)
    private val owner = PaneLifecycleOwner()
    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.WRAP_CONTENT,
        WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
        PixelFormat.TRANSLUCENT,
    ).apply { gravity = Gravity.TOP or Gravity.START }

    private var state by mutableStateOf<PaneState?>(null)
    private var bubble by mutableStateOf(false)
    private var root: DragFrame? = null
    private var placed = false

    /** The window's root view while it's added; for the instrumented smoke test. */
    @get:androidx.annotation.VisibleForTesting
    internal val rootView: android.view.View? get() = root

    /** Where the card's centre was when it shrank, so the bubble snaps to the edge nearer that point. */
    private var shrinkCentreX: Int? = null
    private var dragStartX = 0
    private var dragStartY = 0

    /** Shows the pane, or updates it in place. Returns false if the window couldn't be added. */
    fun show(newState: PaneState): Boolean {
        // A task that newly becomes current always opens full size.
        if (state?.task?.id != newState.task.id) bubble = false
        state = newState
        if (root != null) return true

        val frame = DragFrame(context, dragListener)
        // Not named Content(): inside ComposeView.apply that would resolve to ComposeView.Content()
        // and recurse until the stack overflows (Phase 2b test report, Blocker 1).
        frame.addView(ComposeView(context).apply { setContent { PaneRoot() } })
        frame.setViewTreeLifecycleOwner(owner)
        frame.setViewTreeSavedStateRegistryOwner(owner)
        frame.addOnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) place()
        }
        owner.start()
        return try {
            windowManager.addView(frame, params)
            root = frame
            true
        } catch (e: RuntimeException) {
            // BadTokenException and friends: the overlay permission went away between the check and now.
            Log.w(TAG, "Couldn't add the pane window", e)
            owner.destroy()
            false
        }
    }

    /** Opens a shrunk pane back to full size (a re-alert). */
    fun expand() {
        bubble = false
    }

    fun remove() {
        root?.let {
            try {
                windowManager.removeViewImmediate(it)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "Pane window already gone", e)
            }
        }
        root = null
        owner.destroy()
    }

    @androidx.compose.runtime.Composable
    private fun PaneRoot() {
        val current = state ?: return
        SticklerTheme {
            PaneContent(
                state = current,
                bubble = bubble,
                canShrink = PanePolicy.canShrink(),
                onShrink = {
                    root?.let { shrinkCentreX = params.x + it.width / 2 }
                    bubble = true
                },
                onExpand = { bubble = false },
                onAction = { action -> onAction(current.task.id, action) },
            )
        }
    }

    /** Positions the window after it changes size or is dropped: first centred near the top, then kept on screen; a bubble snaps to an edge. */
    private fun place() {
        val view = root ?: return
        val screen = windowManager.currentWindowMetrics.bounds
        val width = view.width
        val height = view.height
        if (!placed) {
            params.x = (screen.width() - width) / 2
            params.y = screen.height() / 8
            placed = true
        }
        if (bubble) {
            shrinkCentreX?.let { params.x = it - width / 2 }
            shrinkCentreX = null
            params.x = PaneGeometry.snapToEdge(params.x, width, screen.width())
        }
        params.x = PaneGeometry.clampOnScreen(params.x, width, screen.width())
        params.y = PaneGeometry.clampOnScreen(params.y, height, screen.height())
        windowManager.updateViewLayout(view, params)
    }

    private val dragListener = object : DragFrame.Listener {
        override fun onDragStart() {
            dragStartX = params.x
            dragStartY = params.y
        }

        override fun onDrag(dx: Int, dy: Int) {
            val view = root ?: return
            params.x = dragStartX + dx
            params.y = dragStartY + dy
            windowManager.updateViewLayout(view, params)
        }

        override fun onDragEnd() = place()
    }

    private companion object {
        const val TAG = "PaneWindow"
    }
}

/**
 * Lets the user drag the window by any part of the pane. Taps go through to the pane's buttons;
 * once a gesture moves past touch slop it becomes a drag and the buttons get a cancel. Uses raw
 * (screen) coordinates, which don't shift as the window moves under the finger.
 */
@SuppressLint("ViewConstructor")
private class DragFrame(context: Context, private val listener: Listener) : FrameLayout(context) {

    interface Listener {
        fun onDragStart()
        fun onDrag(dx: Int, dy: Int)
        fun onDragEnd()
    }

    private val slop = ViewConfiguration.get(context).scaledTouchSlop
    private var downX = 0f
    private var downY = 0f
    private var dragging = false

    override fun onInterceptTouchEvent(ev: MotionEvent): Boolean = track(ev)

    @SuppressLint("ClickableViewAccessibility") // Dragging isn't a click; the pane's buttons stay accessible.
    override fun onTouchEvent(ev: MotionEvent): Boolean {
        track(ev)
        return true
    }

    /** Returns true once the gesture is a drag, so the frame takes it over from the pane's content. */
    private fun track(ev: MotionEvent): Boolean {
        when (ev.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                downX = ev.rawX
                downY = ev.rawY
                dragging = false
            }
            MotionEvent.ACTION_MOVE -> {
                val dx = ev.rawX - downX
                val dy = ev.rawY - downY
                if (!dragging && hypot(dx, dy) > slop) {
                    dragging = true
                    listener.onDragStart()
                }
                if (dragging) listener.onDrag(dx.roundToInt(), dy.roundToInt())
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> if (dragging) {
                dragging = false
                listener.onDragEnd()
            }
        }
        return dragging
    }
}

/** A minimal lifecycle for a ComposeView that lives in a service window rather than an activity. */
private class PaneLifecycleOwner : LifecycleOwner, SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val savedState = SavedStateRegistryController.create(this)

    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = savedState.savedStateRegistry

    fun start() {
        if (registry.currentState != Lifecycle.State.INITIALIZED) return
        savedState.performRestore(null)
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun destroy() {
        if (registry.currentState == Lifecycle.State.INITIALIZED) return
        registry.currentState = Lifecycle.State.DESTROYED
    }
}
