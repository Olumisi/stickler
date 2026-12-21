package com.isedalabs.stickler.wear.surfaces

import android.content.ComponentName
import android.content.Context
import androidx.wear.tiles.TileService
import androidx.wear.watchface.complications.datasource.ComplicationDataSourceUpdateRequester

/** Asks the tile and the complication to re-read the current task. */
object WatchSurfaces {
    fun requestUpdate(context: Context) {
        TileService.getUpdater(context).requestUpdate(CurrentTaskTileService::class.java)
        ComplicationDataSourceUpdateRequester
            .create(context, ComponentName(context, CurrentTaskComplicationService::class.java))
            .requestUpdateAll()
    }
}
