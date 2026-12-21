package com.isedalabs.stickler.wear.surfaces

import android.app.PendingIntent
import android.content.Intent
import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.NoDataComplicationData
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import com.isedalabs.stickler.wear.R
import com.isedalabs.stickler.wear.presentation.MainActivity
import com.isedalabs.stickler.wear.sync.CurrentTaskStore

/** Short-text complication: the current due task's title (or "Clear"); tapping opens the app. */
class CurrentTaskComplicationService : SuspendingComplicationDataSourceService() {

    override fun getPreviewData(type: ComplicationType): ComplicationData? =
        if (type == ComplicationType.SHORT_TEXT) shortText(getString(R.string.complication_preview)) else null

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return NoDataComplicationData()
        val state = CurrentTaskStore.state.value ?: CurrentTaskStore.load(this)
        return shortText(state?.title ?: getString(R.string.complication_clear))
    }

    private fun shortText(text: String): ShortTextComplicationData {
        val open = PendingIntent.getActivity(
            this, 0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return ShortTextComplicationData.Builder(
            text = PlainComplicationText.Builder(text).build(),
            contentDescription = PlainComplicationText.Builder(text).build(),
        ).setTapAction(open).build()
    }
}
