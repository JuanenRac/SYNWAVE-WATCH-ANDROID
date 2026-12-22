// =============================================================================
// SYNWAVE - HandoffTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import org.json.JSONObject
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull
import kotlin.test.assertTrue

class HandoffTest {
    private val pin = "ab".repeat(32)

    private fun message(issued: Long = 10L, change: (JSONObject) -> Unit = {}): ByteArray {
        val json = JSONObject().put("v", 1).put("address", "https://radio.lan:8471").put("fingerprint", pin)
            .put("token", "sample-value").put("issued", issued)
        change(json)
        return json.toString().toByteArray()
    }

    private class MemoryStore(var works: Boolean = true) : HandoffStore {
        var held: Handoff? = null
        override var revokedAt = 0L
        override val phoneIssued: Long? get() = held?.issued
        override fun keepFromPhone(handoff: Handoff): Boolean {
            if (works) held = handoff
            return works
        }

        override fun eraseFromPhone() {
            held = null
        }

        override fun markRevoked(at: Long) {
            revokedAt = at
        }
    }

    @Test
    fun aCompleteMessageIsKept() {
        val store = MemoryStore()
        assertTrue(receiveHandoff(message(), store))
        assertEquals("sample-value", store.held?.token)
        assertEquals(pin, store.held?.fingerprint)
    }

    @Test
    fun whatIsNotWellFormedIsRefused() {
        val broken = listOf<(JSONObject) -> Unit>(
            { it.put("v", 2) }, { it.put("address", "http://radio.lan") }, { it.remove("fingerprint") },
            { it.put("fingerprint", "zz".repeat(32)) }, { it.put("token", "two words") }, { it.remove("token") }, { it.put("issued", 0) },
        )
        for (change in broken) assertNull(parseHandoff(message(change = change)))
        assertNull(parseHandoff("not json".toByteArray()))
        assertNull(parseHandoff(ByteArray(3_000)))
    }

    @Test
    fun printingItDoesNotShowTheToken() {
        assertFalse("sample-value" in parseHandoff(message()).toString())
    }

    @Test
    fun withoutAWorkingKeystoreTheAnswerIsNo() {
        assertFalse(receiveHandoff(message(), MemoryStore(works = false)))
    }

    @Test
    fun aSignOutOfThePhoneErasesItAndALateMessageDoesNotBringItBack() {
        val store = MemoryStore()
        receiveHandoff(message(10), store)
        assertTrue(receiveRevocation(20, store))
        assertNull(store.held)
        assertFalse(receiveHandoff(message(15), store))
        assertTrue(receiveHandoff(message(30), store))
    }

    @Test
    fun anOldRevocationDoesNotEraseANewerSession() {
        val store = MemoryStore()
        receiveHandoff(message(30), store)
        assertFalse(receiveRevocation(20, store))
        assertEquals(30L, store.phoneIssued)
        assertFalse(receiveRevocation(25, MemoryStore()))
    }
}
