// =============================================================================
// SYNWAVE - SummaryView.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import synwave.watch.Summary

@Composable
internal fun SummaryView(summary: Summary) {
    if (summary.simulated) Line(stringResource(R.string.simulated), Color.LightGray)
    Line(stringResource(R.string.health, summary.health))
    when (summary.mute) {
        "REQUESTED" -> Line(stringResource(R.string.mute_requested), Color(0xFFFFB300))
        "CONFIRMED" -> Line(stringResource(R.string.mute_confirmed))
        "UNCONFIRMED" -> Line(stringResource(R.string.mute_unconfirmed), Color(0xFFFF2A3C))
    }
    if (summary.alerts.isEmpty()) Line(stringResource(R.string.no_alerts))
    summary.alerts.forEach { Line(it.text, Color(0xFFFF2A3C)) }
}
