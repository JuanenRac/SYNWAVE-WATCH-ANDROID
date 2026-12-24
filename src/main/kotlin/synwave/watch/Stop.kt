// =============================================================================
// SYNWAVE - Stop.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

// The order to stop, the only one the watch can give: it can only take RF away. Nothing here arms or goes on air.

/** How the stop goes. Only [CONFIRMED] means that a reading of the unit said so. */
enum class StopPhase { REQUESTED, CONFIRMED, UNCONFIRMED, REFUSED }

/**
 * The stop as it was last answered. [accepted] says the server took the order, so that a later reading tells how it goes;
 * one that was refused or not answered stays on the screen as it is.
 */
data class StopOrder(val phase: StopPhase, val accepted: Boolean = false, val problem: Problem? = null)

/**
 * The state of the request to mute as a reading gives it; null when the reading carries none. A confirmation is not
 * repeated against the RF condition, and a state the watch does not know is not good news.
 */
fun stopPhaseOf(mute: String, rf: String): StopPhase? = when (mute) {
    "" -> null
    "REQUESTED" -> StopPhase.REQUESTED
    "CONFIRMED" -> if (rf == "MUTED" || rf == "FAULT-MUTED") StopPhase.CONFIRMED else StopPhase.UNCONFIRMED
    else -> StopPhase.UNCONFIRMED
}

/** What the screen says of the stop: the order in hand, and otherwise what the reading carries. */
fun shownStop(order: StopOrder?, reading: Summary?): StopPhase? = order?.phase ?: reading?.let { stopPhaseOf(it.mute, it.rf) }

/** The order in hand after a reading that was asked for once the order had been answered. */
fun afterReading(order: StopOrder?): StopOrder? = order?.takeIf { !it.accepted }
