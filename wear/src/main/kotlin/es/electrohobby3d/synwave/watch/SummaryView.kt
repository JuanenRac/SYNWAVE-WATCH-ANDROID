// =============================================================================
// SYNWAVE - SummaryView.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.Text
import synwave.watch.Summary

private const val SHOWN = 20
private val RED = Color(0xFFFF2A3C)
private val AMBER = Color(0xFFFFB300)

@Composable
internal fun SummaryView(summary: Summary, onAcknowledge: (String) -> Unit) {
    val unknown = stringResource(R.string.unknown)
    if (summary.simulated) Line(stringResource(R.string.simulated), Color.LightGray)
    Line(stringResource(R.string.health, summary.health))
    Line(stringResource(R.string.transmitter, summary.transmitter.ifEmpty { unknown }))
    Line(stringResource(R.string.rf, summary.rf.ifEmpty { unknown }), if (summary.rf == "ACTIVE" || summary.rf == "FAULT-MUTED") RED else Color.White)
    Line(stringResource(R.string.reference, summary.reference.ifEmpty { unknown }))
    if (summary.localOnly) Line(stringResource(R.string.local_only), Color.LightGray)
    when (summary.mute) {
        "REQUESTED" -> Line(stringResource(R.string.mute_requested), AMBER)
        "CONFIRMED" -> Line(stringResource(R.string.mute_confirmed))
        "UNCONFIRMED" -> Line(stringResource(R.string.mute_unconfirmed), RED)
    }
    if (summary.alarms.isEmpty()) Line(stringResource(R.string.no_alerts))
    summary.alarms.take(SHOWN).forEach { alarm ->
        val seenBy = alarm.acknowledgedBy
        Line("${alarm.severity} ${alarm.code}", if (seenBy == null) RED else Color.LightGray)
        if (seenBy != null) {
            Line(stringResource(R.string.acknowledged_by, seenBy), Color.LightGray)
        } else if (summary.canAcknowledge) {
            Button(onClick = { onAcknowledge(alarm.id) }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.acknowledge), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        }
    }
    if (summary.alarms.size > SHOWN) Line(stringResource(R.string.more_alarms, summary.alarms.size - SHOWN), Color.LightGray)
}
