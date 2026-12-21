package com.isedalabs.stickler.wear.surfaces

import androidx.wear.protolayout.ActionBuilders
import androidx.wear.protolayout.ColorBuilders.argb
import androidx.wear.protolayout.DimensionBuilders.dp
import androidx.wear.protolayout.DimensionBuilders.expand
import androidx.wear.protolayout.DimensionBuilders.sp
import androidx.wear.protolayout.LayoutElementBuilders
import androidx.wear.protolayout.ModifiersBuilders
import androidx.wear.protolayout.ResourceBuilders
import androidx.wear.protolayout.TimelineBuilders
import androidx.wear.tiles.RequestBuilders
import androidx.wear.tiles.TileBuilders
import androidx.wear.tiles.TileService
import com.google.common.util.concurrent.ListenableFuture
import com.isedalabs.stickler.core.sync.WatchAction
import com.isedalabs.stickler.core.sync.WatchTaskState
import com.isedalabs.stickler.wear.R
import com.isedalabs.stickler.wear.presentation.MainActivity
import com.isedalabs.stickler.wear.reminder.WatchActions
import com.isedalabs.stickler.wear.sync.CurrentTaskStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/**
 * Tile: the current due task with a Done button, or "Nothing due". Done is a load action: the tile
 * is re-requested with the button's id, and the request sends Done to the phone first.
 */
class CurrentTaskTileService : TileService() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onTileRequest(request: RequestBuilders.TileRequest): ListenableFuture<TileBuilders.Tile> {
        val future = SimpleFuture<TileBuilders.Tile>()
        scope.launch {
            try {
                var state = CurrentTaskStore.state.value ?: CurrentTaskStore.load(this@CurrentTaskTileService)
                val clicked = request.currentState.lastClickableId
                if (state != null && clicked == doneId(state.taskId)) {
                    if (WatchActions.perform(applicationContext, WatchAction.Done(state.taskId))) {
                        state = CurrentTaskStore.state.value // null, or the next task if the phone already sent it
                    }
                }
                future.set(tile(state))
            } catch (e: Exception) {
                future.setException(e)
            }
        }
        return future
    }

    override fun onTileResourcesRequest(request: RequestBuilders.ResourcesRequest): ListenableFuture<ResourceBuilders.Resources> =
        SimpleFuture<ResourceBuilders.Resources>().apply {
            set(ResourceBuilders.Resources.Builder().setVersion(RESOURCES_VERSION).build())
        }

    override fun onDestroy() {
        scope.cancel()
        super.onDestroy()
    }

    private fun tile(state: WatchTaskState?): TileBuilders.Tile = TileBuilders.Tile.Builder()
        .setResourcesVersion(RESOURCES_VERSION)
        // Refreshed on request (WatchSurfaces) whenever the phone's current task changes.
        .setFreshnessIntervalMillis(0)
        .setTileTimeline(TimelineBuilders.Timeline.fromLayoutElement(layout(state)))
        .build()

    private fun layout(state: WatchTaskState?): LayoutElementBuilders.LayoutElement {
        val column = LayoutElementBuilders.Column.Builder()
            .setHorizontalAlignment(LayoutElementBuilders.HORIZONTAL_ALIGN_CENTER)
        if (state == null) {
            column.addContent(text(getString(R.string.tile_nothing_due), 16f, GREY))
        } else {
            val since = DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT)
                .format(state.scheduledAt.atZone(ZoneId.systemDefault()))
            column.addContent(text(getString(R.string.tile_due_since, since), 13f, GREY))
            column.addContent(spacer(4f))
            column.addContent(text(state.title, 18f, WHITE, maxLines = 2))
            if (state.moreDue > 0) {
                column.addContent(text(resources.getQuantityString(R.plurals.tile_more_due, state.moreDue, state.moreDue), 12f, GREY))
            }
            column.addContent(spacer(10f))
            column.addContent(doneButton(state.taskId))
        }
        return LayoutElementBuilders.Box.Builder()
            .setWidth(expand())
            .setHeight(expand())
            .setModifiers(
                ModifiersBuilders.Modifiers.Builder()
                    .setClickable(clickable("open", openApp()))
                    .build(),
            )
            .addContent(column.build())
            .build()
    }

    private fun doneButton(taskId: Long) = LayoutElementBuilders.Box.Builder()
        .setWidth(dp(96f))
        .setHeight(dp(40f))
        .setModifiers(
            ModifiersBuilders.Modifiers.Builder()
                .setBackground(
                    ModifiersBuilders.Background.Builder()
                        .setColor(argb(ACCENT))
                        .setCorner(ModifiersBuilders.Corner.Builder().setRadius(dp(20f)).build())
                        .build(),
                )
                .setClickable(clickable(doneId(taskId), ActionBuilders.LoadAction.Builder().build()))
                .build(),
        )
        .addContent(text(getString(R.string.watch_done), 15f, BLACK))
        .build()

    private fun openApp() = ActionBuilders.LaunchAction.Builder()
        .setAndroidActivity(
            ActionBuilders.AndroidActivity.Builder()
                .setPackageName(packageName)
                .setClassName(MainActivity::class.java.name)
                .build(),
        )
        .build()

    private fun clickable(id: String, action: ActionBuilders.Action) =
        ModifiersBuilders.Clickable.Builder().setId(id).setOnClick(action).build()

    private fun text(value: String, size: Float, color: Int, maxLines: Int = 1) = LayoutElementBuilders.Text.Builder()
        .setText(value)
        .setMaxLines(maxLines)
        .setFontStyle(LayoutElementBuilders.FontStyle.Builder().setSize(sp(size)).setColor(argb(color)).build())
        .build()

    private fun spacer(height: Float) = LayoutElementBuilders.Spacer.Builder().setHeight(dp(height)).build()

    private fun doneId(taskId: Long) = "done:$taskId"

    private companion object {
        const val RESOURCES_VERSION = "1"
        const val WHITE = 0xFFFFFFFF.toInt()
        const val GREY = 0xFFB0B0B0.toInt()
        const val BLACK = 0xFF000000.toInt()
        const val ACCENT = 0xFF8AB4F8.toInt()
    }
}
