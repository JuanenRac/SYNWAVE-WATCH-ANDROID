// =============================================================================
// SYNWAVE - LinkTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import com.sun.net.httpserver.HttpsConfigurator
import com.sun.net.httpserver.HttpsServer
import java.io.File
import java.net.InetSocketAddress
import java.nio.file.Files
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.net.ssl.KeyManagerFactory
import javax.net.ssl.SSLContext
import javax.net.ssl.SSLException
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertNotEquals
import kotlin.test.assertNull

class LinkTest {
    @Test
    fun onlyHttpsAddressesWithTheDefaultPortOfAnInstallation() {
        assertEquals(Address("radio.local", 8471), parseAddress("radio.local"))
        assertEquals(Address("192.168.1.5", 9000), parseAddress(" https://192.168.1.5:9000/ "))
        assertEquals("[fd00::1]", parseAddress("[fd00::1]")?.host)
        for (bad in listOf("", "http://radio.local", "radio.local:", "radio.local:0", "radio.local:70000", "a b", "user@radio.local", "radio.local/api", "radio.local?x=1")) {
            assertNull(parseAddress(bad), bad)
        }
    }

    @Test
    fun aFingerprintIsShownAsPairs() {
        assertEquals("AB:CD:EF:01\n23", readableFingerprint("abcdef0123"))
    }

    @Test
    fun aSealedTokenOpensOnlyForItsServerAndUntouched() {
        val sealer = Sealer(KeyGenerator.getInstance("AES").apply { init(256) }.generateKey())
        val sealed = sealer.seal("secret-token", "radio:1|aa")
        assertEquals("secret-token", sealer.open(sealed, "radio:1|aa"))
        assertNotEquals("secret-token", String(sealed))
        assertNull(sealer.open(sealed, "other:1|aa"))
        assertNull(sealer.open(sealed.copyOf().also { it[it.size - 1] = (it[it.size - 1] + 1).toByte() }, "radio:1|aa"))
        assertNull(sealer.open(ByteArray(0), "radio:1|aa"))
        assertNull(sealer.open(byteArrayOf(12, 1), "radio:1|aa"))
    }

    @Test
    fun aTokenHasNoSpacesOrLineBreaks() {
        assertEquals(true, isToken("s.abc-_123"))
        for (bad in listOf("", "a b", "a\r\nX: y", "x".repeat(513))) assertEquals(false, isToken(bad))
    }

    /** A server with a certificate of its own, made for this test with the keytool of the JDK. */
    private fun withServer(block: (Address, String, MutableList<String>) -> Unit) {
        val folder = Files.createTempDirectory("tls").toFile()
        val file = File(folder, "server.p12")
        val password = "test-only-password"
        val keytool = File(System.getProperty("java.home"), "bin/keytool").path
        val made = ProcessBuilder(
            keytool, "-genkeypair", "-alias", "t", "-keyalg", "RSA", "-keysize", "2048", "-validity", "2", "-dname", "CN=test",
            "-storetype", "PKCS12", "-keystore", file.path, "-storepass", password,
        ).inheritIO().start().waitFor()
        assertEquals(0, made)
        val keys = KeyStore.getInstance("PKCS12").apply { file.inputStream().use { load(it, password.toCharArray()) } }
        val managers = KeyManagerFactory.getInstance(KeyManagerFactory.getDefaultAlgorithm()).apply { init(keys, password.toCharArray()) }
        val context = SSLContext.getInstance("TLS").apply { init(managers.keyManagers, null, null) }
        val seen = mutableListOf<String>()
        val server = HttpsServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.httpsConfigurator = HttpsConfigurator(context)
        server.createContext("/") { exchange ->
            val body = exchange.requestBody.readBytes().decodeToString()
            seen.add("${exchange.requestMethod} ${exchange.requestURI} ${exchange.requestHeaders.getFirst("Authorization")} $body")
            val status = if (exchange.requestURI.path == "/no") 401 else 200
            val answer = "answer $status".toByteArray()
            exchange.sendResponseHeaders(status, answer.size.toLong())
            exchange.responseBody.use { it.write(answer) }
        }
        server.start()
        try {
            block(Address("127.0.0.1", server.address.port), fingerprintOf(keys.getCertificate("t").encoded), seen)
        } finally {
            server.stop(0)
            folder.deleteRecursively()
        }
    }

    @Test
    fun theConfirmedCertificateIsAcceptedAndAnyOtherGetsNothing() = withServer { address, pin, seen ->
        assertEquals(pin, peekFingerprint(address))
        assertContentEquals(emptyList(), seen)
        val transport = PinnedTransport(address, pin)
        assertEquals(Response(200, "answer 200"), transport.send("POST", "/yes", "token", "{}"))
        assertEquals(Response(401, "answer 401"), transport.send("GET", "/no", null, null))
        assertEquals(listOf("POST /yes Bearer token {}", "GET /no null "), seen.toList())
        assertFailsWith<SSLException> { PinnedTransport(address, "0".repeat(64)).send("GET", "/yes", "token", null) }
        assertEquals(2, seen.size)
        val outcome = attempt { Outcome.Ok(PinnedTransport(address, "0".repeat(64)).send("GET", "/yes", "token", null)) }
        assertEquals(Outcome.Failed(Problem.CERTIFICATE), outcome)
    }

    @Test
    fun aClosedPortIsUnreachableAndShowsNoFingerprint() {
        val nobody = Address("127.0.0.1", 1)
        assertNull(peekFingerprint(nobody))
        val outcome = attempt { Outcome.Ok(PinnedTransport(nobody, "0".repeat(64)).send("GET", "/", null, null)) }
        assertEquals(Outcome.Failed(Problem.UNREACHABLE), outcome)
    }
}
