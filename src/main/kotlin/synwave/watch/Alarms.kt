// =============================================================================
// SYNWAVE - Alarms.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

// The rules of the alarms of the watch: their order, which of them are new, how often the server is asked and what the
// complication may say. Nothing here needs Android.

/** An active alarm of the server. [startedAt] is the text of the server, which sorts by time. */
data class AlarmItem(val id: String, val code: String, val severity: String, val startedAt: String, val acknowledgedBy: String?)

private val SEVERITIES = listOf("INFO", "WARNING", "ERROR", "CRITICAL")

/** A severity the watch does not know is taken as the gravest. */
private fun gravity(severity: String): Int = SEVERITIES.indexOf(severity).let { if (it < 0) SEVERITIES.size else it }

fun isGrave(severity: String): Boolean = gravity(severity) >= SEVERITIES.indexOf("ERROR")

/** Those nobody has seen first, then the gravest, then the newest. */
fun ordered(alarms: List<AlarmItem>): List<AlarmItem> = alarms.sortedWith(
    compareBy<AlarmItem> { it.acknowledgedBy != null }.thenByDescending { gravity(it.severity) }.thenByDescending { it.startedAt },
)

/** What changed since the last reading: what to announce, what to take back and what to remember. */
data class AlarmChange(val announce: List<AlarmItem>, val withdraw: Set<String>, val seen: Set<String>)

/** An alarm is announced once, and not at all when somebody has already acknowledged it. */
fun alarmChange(seen: Set<String>, active: List<AlarmItem>): AlarmChange {
    val waiting = active.filter { it.acknowledgedBy == null }
    val waitingIds = waiting.map { it.id }.toSet()
    return AlarmChange(ordered(waiting.filter { it.id !in seen }), seen - waitingIds, active.map { it.id }.toSet())
}

/** The pauses and buzzes, in milliseconds. */
fun vibrationOf(severity: String): LongArray =
    if (isGrave(severity)) longArrayOf(0, 500, 200, 500, 200, 500) else longArrayOf(0, 250, 150, 250)

/** While the screen is on: every 15 s, and less often while the server does not answer. */
fun pollDelayMs(failures: Int): Long = 15_000L shl failures.coerceIn(0, 3)

/** With the application closed: after this many checks in a row without an answer the person is told, once. */
const val CHECKS_BEFORE_OFFLINE = 4

/** Older than this, the number of the last check says nothing about now. */
const val COUNT_FRESH_MS = 30 * 60_000L

/** The number of active alarms for the complication; "?" when there is no reading that is recent enough. */
fun complicationText(count: Int?, readAt: Long, now: Long): String =
    if (count == null || count < 0 || readAt > now + 60_000 || now - readAt > COUNT_FRESH_MS) "?" else count.toString()
