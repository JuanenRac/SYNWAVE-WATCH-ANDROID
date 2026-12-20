// =============================================================================
// SYNWAVE - AlertInbox.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

data class Alert(val id: String, val text: String)

/** The alerts the watch holds: each one once, the newest first, never more than the limit. */
class AlertInbox(private val limit: Int = 20) {
    private val alerts = ArrayDeque<Alert>()

    val items: List<Alert> get() = alerts.toList()

    fun receive(alert: Alert): Boolean {
        if (alerts.any { it.id == alert.id }) return false
        alerts.addFirst(alert)
        while (alerts.size > limit) alerts.removeLast()
        return true
    }

    fun acknowledge(id: String): Boolean = alerts.removeAll { it.id == id }
}
