// =============================================================================
// SYNWAVE - StopControl.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.Text
import synwave.watch.StopPhase

private val STOP_RED = Color(0xFFB00020)
private val AMBER = Color(0xFFFFB300)

/**
 * The stop button, asked twice, and how the stop goes. [offered] is whether the role may mute, as far as the server has
 * said; the server decides again on the order.
 */
@Composable
internal fun StopControl(offered: Boolean, phase: StopPhase?, onStop: () -> Unit) {
    var asking by remember { mutableStateOf(false) }
    if (offered) {
        if (asking) {
            Line(stringResource(R.string.stop_confirm), AMBER)
            StopButton(R.string.stop_confirm_yes) {
                asking = false
                onStop()
            }
            Button(onClick = { asking = false }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.cancel), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
            }
        } else {
            StopButton(R.string.stop) { asking = true }
        }
    }
    if (phase != null) {
        val words = stringResource(
            when (phase) {
                StopPhase.REQUESTED -> R.string.phase_requested
                StopPhase.CONFIRMED -> R.string.phase_confirmed
                StopPhase.UNCONFIRMED -> R.string.phase_unconfirmed
                StopPhase.REFUSED -> R.string.phase_refused
            },
        )
        val color = when (phase) {
            StopPhase.REQUESTED -> AMBER
            StopPhase.CONFIRMED -> Color.White
            else -> Color(0xFFFF2A3C)
        }
        Line(stringResource(R.string.stop_order, words), color)
    }
}

@Composable
private fun StopButton(label: Int, onClick: () -> Unit) {
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.buttonColors(containerColor = STOP_RED, contentColor = Color.White),
    ) {
        Text(stringResource(label), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}
