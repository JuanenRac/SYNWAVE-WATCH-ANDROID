// =============================================================================
// SYNWAVE - AlertInboxTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class AlertInboxTest {
    @Test
    fun anAlertArrivesOnceAndTheOldestLeavesFirst() {
        val inbox = AlertInbox(limit = 2)
        assertTrue(inbox.receive(Alert("a", "first")))
        assertFalse(inbox.receive(Alert("a", "again")))
        inbox.receive(Alert("b", "second"))
        inbox.receive(Alert("c", "third"))
        assertEquals(listOf("c", "b"), inbox.items.map { it.id })
        assertTrue(inbox.acknowledge("c"))
        assertFalse(inbox.acknowledge("c"))
    }
}
