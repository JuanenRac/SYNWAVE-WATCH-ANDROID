// =============================================================================
// SYNWAVE - AlarmComplication.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import androidx.wear.watchface.complications.data.ComplicationData
import androidx.wear.watchface.complications.data.ComplicationType
import androidx.wear.watchface.complications.data.PlainComplicationText
import androidx.wear.watchface.complications.data.ShortTextComplicationData
import androidx.wear.watchface.complications.datasource.ComplicationRequest
import androidx.wear.watchface.complications.datasource.SuspendingComplicationDataSourceService
import synwave.watch.complicationText

/** The number of active alarms of the last reading on a watch face; "?" when that reading is old or there is none. */
class AlarmComplication : SuspendingComplicationDataSourceService() {
    override fun getPreviewData(type: ComplicationType): ComplicationData? = if (type == ComplicationType.SHORT_TEXT) data("0") else null

    override suspend fun onComplicationRequest(request: ComplicationRequest): ComplicationData? {
        if (request.complicationType != ComplicationType.SHORT_TEXT) return null
        val store = Store(applicationContext)
        return data(complicationText(store.count, store.readAt, System.currentTimeMillis()))
    }

    private fun data(text: String): ComplicationData =
        ShortTextComplicationData.Builder(
            PlainComplicationText.Builder(text).build(),
            PlainComplicationText.Builder(getString(R.string.complication_label)).build(),
        )
            .setTitle(PlainComplicationText.Builder("SYNW").build())
            .setTapAction(Alerts.open(this))
            .build()
}
