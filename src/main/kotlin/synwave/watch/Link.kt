// =============================================================================
// SYNWAVE - Link.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import java.io.IOException
import java.net.URI
import java.net.URISyntaxException
import java.net.URL
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.cert.CertificateException
import java.security.cert.X509Certificate
import javax.crypto.Cipher
import javax.crypto.SecretKey
import javax.crypto.spec.GCMParameterSpec
import javax.net.ssl.HostnameVerifier
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import javax.net.ssl.X509TrustManager

/** The HTTPS port of an installed SYNWAVE-SERVER. */
const val DEFAULT_PORT = 8471

private const val TIMEOUT_MS = 5_000
private const val BODY_MAX = 65_536

data class Address(val host: String, val port: Int) {
    fun url(route: String): String = "https://$host:$port$route"
}

/**
 * `host`, `host:port` or `https://host:port`; IPv6 goes in brackets. Only HTTPS: another scheme, a user, a path or a
 * query is refused. Null when the text is not such an address.
 */
fun parseAddress(text: String): Address? {
    val typed = text.trim()
    if (typed.isEmpty() || typed.any { it.isWhitespace() }) return null
    val uri = try {
        URI(if ("://" in typed) typed else "https://$typed")
    } catch (_: URISyntaxException) {
        return null
    }
    val host = uri.host ?: return null
    val plainPath = uri.rawPath.isNullOrEmpty() || uri.rawPath == "/"
    if (!"https".equals(uri.scheme, ignoreCase = true) || uri.rawUserInfo != null || uri.rawQuery != null || uri.rawFragment != null || !plainPath) {
        return null
    }
    if (uri.port == -1 && uri.rawAuthority.endsWith(":")) return null
    val port = if (uri.port == -1) DEFAULT_PORT else uri.port
    return if (port in 1..65535) Address(host, port) else null
}

/** The SHA-256 of a certificate as 64 lower-case hexadecimal digits. */
fun fingerprintOf(certificate: ByteArray): String =
    MessageDigest.getInstance("SHA-256").digest(certificate).joinToString("") { "%02x".format(it.toInt() and 0xff) }

/** The fingerprint the way openssl and the browsers write it, four pairs to a line, so that it can be compared by eye. */
fun readableFingerprint(fingerprint: String): String =
    fingerprint.uppercase().chunked(2).chunked(4).joinToString("\n") { it.joinToString(":") }

/** Accepts exactly the certificate whose fingerprint was confirmed, whatever signed it, and no other. */
private class PinnedTrust(private val pin: String) : X509TrustManager {
    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        val leaf = chain?.firstOrNull() ?: throw CertificateException("no certificate")
        if (fingerprintOf(leaf.encoded) != pin) throw CertificateException("the certificate is not the confirmed one")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit =
        throw CertificateException("no client certificate is accepted")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

/** Notes the certificate that is shown and then refuses it: the handshake never completes, so nothing is ever sent. */
private class LookingTrust : X509TrustManager {
    var seen: String? = null

    override fun checkServerTrusted(chain: Array<out X509Certificate>?, authType: String?) {
        seen = chain?.firstOrNull()?.let { fingerprintOf(it.encoded) }
        throw CertificateException("only looking")
    }

    override fun checkClientTrusted(chain: Array<out X509Certificate>?, authType: String?): Unit =
        throw CertificateException("no client certificate is accepted")

    override fun getAcceptedIssuers(): Array<X509Certificate> = emptyArray()
}

private fun contextOf(trust: X509TrustManager): SSLContext = SSLContext.getInstance("TLS").apply { init(null, arrayOf(trust), null) }

/** The fingerprint the server at [address] shows, for the person to compare; null when it shows none. */
fun peekFingerprint(address: Address): String? {
    val trust = LookingTrust()
    var connection: HttpsURLConnection? = null
    try {
        connection = URL(address.url("/")).openConnection() as HttpsURLConnection
        connection.connectTimeout = TIMEOUT_MS
        connection.readTimeout = TIMEOUT_MS
        connection.sslSocketFactory = contextOf(trust).socketFactory
        connection.connect()
    } catch (_: IOException) {
        // Expected: the certificate was refused on purpose.
    } finally {
        connection?.disconnect()
    }
    return trust.seen
}

data class Response(val status: Int, val body: String)

/** One request to the server. Throws [SSLException] for a certificate that is not the confirmed one. */
fun interface Transport {
    @Throws(IOException::class)
    fun send(method: String, route: String, bearer: String?, body: String?): Response
}

class PinnedTransport(private val address: Address, private val pin: String) : Transport {
    override fun send(method: String, route: String, bearer: String?, body: String?): Response {
        val connection = URL(address.url(route)).openConnection() as HttpsURLConnection
        try {
            connection.connectTimeout = TIMEOUT_MS
            connection.readTimeout = TIMEOUT_MS
            connection.instanceFollowRedirects = false
            connection.useCaches = false
            connection.sslSocketFactory = contextOf(PinnedTrust(pin)).socketFactory
            // The certificate itself is the identity; the address of the machine may not be written in it.
            connection.hostnameVerifier = HostnameVerifier { _, session ->
                session.peerCertificates.firstOrNull()?.let { fingerprintOf(it.encoded) == pin } == true
            }
            connection.requestMethod = method
            if (bearer != null) connection.setRequestProperty("Authorization", "Bearer $bearer")
            if (body != null) {
                connection.doOutput = true
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            }
            val status = connection.responseCode
            val stream = if (status < 400) connection.inputStream else connection.errorStream
            val buffer = ByteArray(BODY_MAX)
            var length = 0
            stream?.use { input ->
                while (length < buffer.size) {
                    val read = input.read(buffer, length, buffer.size - length)
                    if (read < 0) break
                    length += read
                }
            }
            return Response(status, String(buffer, 0, length, Charsets.UTF_8))
        } finally {
            connection.disconnect()
        }
    }
}

/** A token as it may go in a header: printable, without spaces. */
fun isToken(text: String): Boolean = text.length in 1..512 && text.all { it in '!'..'~' }

/**
 * Keeps a token encrypted (AES-GCM). It is tied to [context], the server and certificate it was given for, so it cannot
 * be opened for any other. On the watch the key lives in the Android Keystore.
 */
class Sealer(private val key: SecretKey) {
    fun seal(token: String, context: String): ByteArray {
        val cipher = Cipher.getInstance(TRANSFORM)
        cipher.init(Cipher.ENCRYPT_MODE, key)
        cipher.updateAAD(context.toByteArray(Charsets.UTF_8))
        val data = cipher.doFinal(token.toByteArray(Charsets.UTF_8))
        return byteArrayOf(cipher.iv.size.toByte()) + cipher.iv + data
    }

    fun open(sealed: ByteArray, context: String): String? {
        val ivSize = sealed.firstOrNull()?.toInt() ?: return null
        if (ivSize <= 0 || sealed.size <= ivSize + 1) return null
        return try {
            val cipher = Cipher.getInstance(TRANSFORM)
            cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(128, sealed, 1, ivSize))
            cipher.updateAAD(context.toByteArray(Charsets.UTF_8))
            String(cipher.doFinal(sealed, ivSize + 1, sealed.size - ivSize - 1), Charsets.UTF_8)
        } catch (_: GeneralSecurityException) {
            null
        }
    }

    private companion object {
        const val TRANSFORM = "AES/GCM/NoPadding"
    }
}

/** Why something did not work. */
enum class Problem {
    ADDRESS, UNREACHABLE, CERTIFICATE, NOT_THIS_SERVER, CREDENTIALS, CODE_REQUIRED, BAD_CODE, TOO_MANY, SIGNED_OUT, FORBIDDEN, GONE, CLOCK
}

sealed interface Outcome<out T> {
    data class Ok<T>(val value: T) : Outcome<T>
    data class Failed(val problem: Problem) : Outcome<Nothing>
}

/** Turns the failures of a connection into a [Problem]; a certificate that is not the confirmed one is named as such. */
inline fun <T> attempt(block: () -> Outcome<T>): Outcome<T> = try {
    block()
} catch (_: SSLException) {
    Outcome.Failed(Problem.CERTIFICATE)
} catch (_: IOException) {
    Outcome.Failed(Problem.UNREACHABLE)
} catch (_: SecurityException) {
    Outcome.Failed(Problem.UNREACHABLE)
}
