// =============================================================================
// SYNWAVE - AlarmsTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlarmsTest {
    private fun alarm(id: String, severity: String = "WARNING", startedAt: String = "2000-01-01T00:00:00Z", by: String? = null) =
        AlarmItem(id, id.uppercase(), severity, startedAt, by)

    @Test
    fun theUnseenComeFirstThenTheGravestThenTheNewest() {
        val list = listOf(
            alarm("seen", "CRITICAL", by = "bo"), alarm("old", "WARNING"), alarm("new", "WARNING", "2000-01-02T00:00:00Z"),
            alarm("info", "INFO"), alarm("odd", "SOMETHING"), alarm("error", "ERROR"),
        )
        assertEquals(listOf("odd", "error", "new", "old", "info", "seen"), ordered(list).map { it.id })
    }

    @Test
    fun anAlarmIsAnnouncedOnceAndTakenBackWhenItEndsOrIsSeen() {
        val first = alarmChange(emptySet(), listOf(alarm("a"), alarm("b"), alarm("c", by = "bo")))
        assertEquals(setOf("a", "b"), first.announce.map { it.id }.toSet())
        assertEquals(setOf("a", "b", "c"), first.seen)
        val again = alarmChange(first.seen, listOf(alarm("a"), alarm("b", by = "bo")))
        assertTrue(again.announce.isEmpty())
        assertEquals(setOf("b", "c"), again.withdraw)
        assertEquals(setOf("a", "b"), again.seen)
    }

    @Test
    fun aGraveAlarmVibratesLonger() {
        assertTrue(vibrationOf("CRITICAL").sum() > vibrationOf("WARNING").sum())
        assertContentEquals(vibrationOf("CRITICAL"), vibrationOf("ERROR"))
        assertContentEquals(vibrationOf("INFO"), vibrationOf("WARNING"))
        assertTrue(isGrave("UNKNOWN_TO_THE_WATCH"))
        assertFalse(isGrave("WARNING"))
    }

    @Test
    fun aServerThatDoesNotAnswerIsAskedLessOften() {
        assertEquals(listOf(15_000L, 30_000L, 60_000L, 120_000L, 120_000L), (0..4).map { pollDelayMs(it) })
    }

    @Test
    fun anOldOrMissingCountIsAQuestionMark() {
        assertEquals("2", complicationText(2, 1_000, 2_000))
        assertEquals("?", complicationText(null, 1_000, 2_000))
        assertEquals("?", complicationText(2, 0, COUNT_FRESH_MS + 1))
        assertEquals("?", complicationText(2, 1_000_000, 0))
    }
}
