// =============================================================================
// SYNWAVE - Handoff.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import org.json.JSONException
import org.json.JSONObject

// The session handed over by the phone through the Data Layer of Wear OS: the address, the certificate fingerprint and
// the session token, never a password.

const val HANDOFF_PATH = "/synwave/session"
const val REVOKE_PATH = "/synwave/session-revoked"
const val REVOKE_AT = "at"

private const val HANDOFF_MAX = 2_048

/** Deliberately not a data class, so that printing it never shows the token. */
class Handoff(val address: String, val fingerprint: String, val token: String, val issued: Long) {
    override fun toString() = "Handoff($address)"
}

/** Null for anything that is not a complete and well formed message. */
fun parseHandoff(message: ByteArray): Handoff? {
    if (message.size > HANDOFF_MAX) return null
    val json = try {
        JSONObject(String(message, Charsets.UTF_8))
    } catch (_: JSONException) {
        return null
    }
    if (json.optInt("v") != 1) return null
    val handoff = Handoff(json.optString("address"), json.optString("fingerprint"), json.optString("token"), json.optLong("issued"))
    val complete = parseAddress(handoff.address) != null && handoff.fingerprint.length == 64 &&
        handoff.fingerprint.all { it in '0'..'9' || it in 'a'..'f' } && isToken(handoff.token) && handoff.issued > 0
    return handoff.takeIf { complete }
}

/** What the watch keeps about a session of the phone. */
interface HandoffStore {
    /** Everything handed over up to this moment of the clock of the phone has been taken back. */
    val revokedAt: Long

    /** When the session held was handed over; null when it is not one of the phone. */
    val phoneIssued: Long?

    /** False, leaving everything as it was, when the token cannot be kept encrypted. */
    fun keepFromPhone(handoff: Handoff): Boolean

    /** Erases the session of the phone with its address and fingerprint. */
    fun eraseFromPhone()

    fun markRevoked(at: Long)
}

/** True when the session has been kept. A message older than a sign-out of the phone is refused. */
fun receiveHandoff(message: ByteArray, store: HandoffStore): Boolean {
    val handoff = parseHandoff(message) ?: return false
    return handoff.issued > store.revokedAt && store.keepFromPhone(handoff)
}

/** The phone signed out at [at]. A session the watch signed in by itself stays. True when something was erased. */
fun receiveRevocation(at: Long, store: HandoffStore): Boolean {
    if (at > store.revokedAt) store.markRevoked(at)
    val issued = store.phoneIssued ?: return false
    if (issued > at) return false
    store.eraseFromPhone()
    return true
}
