package com.isedalabs.stickler.core.sync

import com.isedalabs.stickler.core.data.ReminderEvent
import com.isedalabs.stickler.core.data.ReminderEventType
import com.isedalabs.stickler.core.data.Task
import java.time.Instant

/**
 * Phone ↔ watch sync over the Wearable Data Layer (spec: Architecture, phone-to-watch sync). The
 * phone is the source of truth: it publishes the current due task as one data item at
 * [PATH_CURRENT] (deleted when nothing is due); the watch sends Done/Missed back as messages at
 * [PATH_ACTION]. This file is the format only, with no Play services types, so it's unit-tested
 * without a paired device; `:app` and `:wear` convert to and from DataMap and message bytes.
 */
object WatchSync {
    const val PATH_CURRENT = "/stickler/current"
    const val PATH_ACTION = "/stickler/action"

    /** Capabilities declared in each app's `wear.xml`, so each side can find the other. */
    const val CAPABILITY_PHONE = "stickler_phone"
    const val CAPABILITY_WATCH = "stickler_watch"

    private const val KEY_TASK_ID = "taskId"
    private const val KEY_TITLE = "title"
    private const val KEY_SCHEDULED_AT = "scheduledAt"
    private const val KEY_MORE_DUE = "moreDue"
    private const val KEY_ALERT_AT = "alertAt"
    private const val KEY_ESCALATED = "escalated"
    private const val KEY_VERSION = "v"
    private const val VERSION = 1

    fun encode(state: WatchTaskState): Map<String, Any> = mapOf(
        KEY_VERSION to VERSION,
        KEY_TASK_ID to state.taskId,
        KEY_TITLE to state.title,
        KEY_SCHEDULED_AT to state.scheduledAt.toEpochMilli(),
        KEY_MORE_DUE to state.moreDue,
        KEY_ALERT_AT to state.alertAt.toEpochMilli(),
        KEY_ESCALATED to state.escalated,
    )

    /** Null for a missing or malformed item (e.g. from a future version that changed the format). */
    fun decode(values: Map<String, Any?>): WatchTaskState? {
        if (values[KEY_VERSION] != VERSION) return null
        return WatchTaskState(
            taskId = values[KEY_TASK_ID] as? Long ?: return null,
            title = values[KEY_TITLE] as? String ?: return null,
            scheduledAt = Instant.ofEpochMilli(values[KEY_SCHEDULED_AT] as? Long ?: return null),
            moreDue = values[KEY_MORE_DUE] as? Int ?: 0,
            alertAt = Instant.ofEpochMilli(values[KEY_ALERT_AT] as? Long ?: return null),
            escalated = values[KEY_ESCALATED] as? Boolean ?: false,
        )
    }

    /**
     * What the watch shows for [current], the task the pane shows, out of [dueCount] due tasks.
     * The alert time is the task's latest Fired, Realerted or Escalated event, read from the event
     * log, so it survives the phone app being killed: a quiet update (app open, title edit, Undo, a
     * swipe re-post) sends the same alert time and the watch doesn't vibrate again (spec ladder:
     * vibrate at the task time and on each re-alert).
     */
    fun stateFor(current: Task, dueCount: Int, events: List<ReminderEvent>): WatchTaskState {
        val lastAlert = events
            .filter { it.taskId == current.id && it.type in ALERT_EVENTS }
            .maxByOrNull { it.at }
        return WatchTaskState(
            taskId = current.id,
            title = current.title,
            scheduledAt = current.scheduledAt,
            moreDue = (dueCount - 1).coerceAtLeast(0),
            alertAt = lastAlert?.at ?: current.scheduledAt,
            escalated = lastAlert?.type == ReminderEventType.Escalated,
        )
    }

    private val ALERT_EVENTS = setOf(ReminderEventType.Fired, ReminderEventType.Realerted, ReminderEventType.Escalated)

    fun encodeAction(action: WatchAction): ByteArray = when (action) {
        is WatchAction.Done -> "done:${action.taskId}"
        is WatchAction.Missed -> "missed:${action.taskId}"
    }.toByteArray(Charsets.UTF_8)

    fun decodeAction(bytes: ByteArray): WatchAction? {
        val parts = bytes.toString(Charsets.UTF_8).split(':')
        if (parts.size != 2) return null
        val taskId = parts[1].toLongOrNull()?.takeIf { it > 0 } ?: return null
        return when (parts[0]) {
            "done" -> WatchAction.Done(taskId)
            "missed" -> WatchAction.Missed(taskId)
            else -> null
        }
    }
}

/**
 * The due task as the watch shows it. [alertAt] changes on every alert (fire, re-alert, repost),
 * so the data item changes and the watch vibrates again; a quiet update keeps the previous value.
 */
data class WatchTaskState(
    val taskId: Long,
    val title: String,
    val scheduledAt: Instant,
    val moreDue: Int,
    val alertAt: Instant,
    val escalated: Boolean,
)

sealed interface WatchAction {
    val taskId: Long

    data class Done(override val taskId: Long) : WatchAction
    data class Missed(override val taskId: Long) : WatchAction
}
