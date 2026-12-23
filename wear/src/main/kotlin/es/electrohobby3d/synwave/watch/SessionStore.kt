// =============================================================================
// SYNWAVE - SessionStore.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import android.content.Context
import android.content.SharedPreferences
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import synwave.watch.Handoff
import synwave.watch.HandoffStore
import synwave.watch.Sealer
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey

private const val KEY_ALIAS = "synwave-watch-session"

private fun keystoreKey(): SecretKey {
    val store = KeyStore.getInstance("AndroidKeyStore").apply { load(null) }
    (store.getKey(KEY_ALIAS, null) as? SecretKey)?.let { return it }
    val generator = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore")
    generator.init(
        KeyGenParameterSpec.Builder(KEY_ALIAS, KeyProperties.PURPOSE_ENCRYPT or KeyProperties.PURPOSE_DECRYPT)
            .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
            .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
            .build(),
    )
    return generator.generateKey()
}

/**
 * What the watch remembers: the address and the confirmed fingerprint, which are not secret, and the token, only
 * encrypted. The password and the one-time code are never stored.
 */
internal class Store(context: Context) : HandoffStore {
    private val preferences = context.getSharedPreferences("server", Context.MODE_PRIVATE)

    val address: String get() = preferences.getString("address", "").orEmpty()
    val fingerprint: String get() = preferences.getString("fingerprint", "").orEmpty()

    private fun bound(address: String, fingerprint: String) = "$address|$fingerprint"

    /** Whether the person wants to be told of new alarms with the application closed. Off until switched on. */
    var alerts: Boolean
        get() = preferences.getBoolean("alerts", false)
        set(value) = preferences.edit().putBoolean("alerts", value).apply()

    /** The active alarms already known, so that each is announced once. */
    val seen: Set<String> get() = preferences.getStringSet("seen", null).orEmpty().toSet()

    /** The number of active alarms of the last reading and its moment; null when there is none. */
    val count: Int? get() = preferences.getInt("count", -1).takeIf { it >= 0 }
    val readAt: Long get() = preferences.getLong("read_at", 0)

    var failedChecks: Int
        get() = preferences.getInt("failed_checks", 0)
        set(value) = preferences.edit().putInt("failed_checks", value).apply()

    fun keepReading(seen: Set<String>, count: Int, at: Long) =
        preferences.edit().putStringSet("seen", seen).putInt("count", count).putLong("read_at", at).apply()

    /** Empties everything but the moment of the last sign-out of the phone and the switch of the alerts. */
    private fun emptied(): SharedPreferences.Editor {
        val revoked = revokedAt
        val wanted = alerts
        return preferences.edit().clear().putLong("revoked_at", revoked).putBoolean("alerts", wanted)
    }

    fun trust(address: String, fingerprint: String) {
        emptied().putString("address", address).putString("fingerprint", fingerprint).apply()
    }

    fun forget() = emptied().apply()

    fun token(): String? {
        val text = preferences.getString("token", null) ?: return null
        return runCatching { Sealer(keystoreKey()).open(Base64.decode(text, Base64.NO_WRAP), bound(address, fingerprint)) }.getOrNull()
    }

    private fun encrypted(token: String, address: String, fingerprint: String): String? =
        runCatching { Base64.encodeToString(Sealer(keystoreKey()).seal(token, bound(address, fingerprint)), Base64.NO_WRAP) }.getOrNull()

    /** A sign-in made on the watch itself. */
    fun keep(token: String) {
        // Without a working Keystore the token is not stored at all: it then lasts as long as the application.
        val text = encrypted(token, address, fingerprint)
        preferences.edit().remove("from_phone").apply { if (text == null) remove("token") else putString("token", text) }.apply()
    }

    fun drop() = preferences.edit().remove("token").remove("from_phone")
        .remove("seen").remove("count").remove("read_at").remove("failed_checks").apply()

    override val revokedAt: Long get() = preferences.getLong("revoked_at", 0)

    override val phoneIssued: Long? get() = preferences.getLong("from_phone", 0).takeIf { it > 0 }

    override fun keepFromPhone(handoff: Handoff): Boolean {
        val text = encrypted(handoff.token, handoff.address, handoff.fingerprint) ?: return false
        // Written before answering, so that the phone is told the truth.
        return emptied().putString("address", handoff.address).putString("fingerprint", handoff.fingerprint)
            .putString("token", text).putLong("from_phone", handoff.issued).commit()
    }

    override fun eraseFromPhone() {
        emptied().commit()
    }

    override fun markRevoked(at: Long) {
        preferences.edit().putLong("revoked_at", at).commit()
    }
}
