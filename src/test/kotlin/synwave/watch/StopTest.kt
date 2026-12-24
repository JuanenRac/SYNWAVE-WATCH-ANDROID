// =============================================================================
// SYNWAVE - StopTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import org.json.JSONObject
import java.io.IOException
import javax.net.ssl.SSLException
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

private const val SIMULATED_BOOT = "1970-01-01T00:00:10Z"

private fun stopped(mute: String?, rf: String = "UNKNOWN"): Response {
    val request = if (mute == null) "" else ",\"mute_request\":{\"status\":\"$mute\"}"
    return Response(202, "{\"status\":\"ok\",\"data\":{\"resource\":{\"rf_condition\":\"$rf\"$request}}}")
}

private fun me(vararg permissions: String) =
    Response(200, "{\"data\":{\"actor\":\"ana\",\"permissions\":[${permissions.joinToString { "\"$it\"" }}]}}")

private fun reading(canStop: Boolean, offset: Long = 6_000) =
    Summary("OK", "TX_ACTIVE", "ACTIVE", "", "gnss", false, true, emptyList(), "ana", false, offset, canStop)

class StopTest {
    private val sent = mutableListOf<String>()

    private fun client(answer: (String) -> Response) = ServerClient(
        { method, route, bearer, body ->
            sent.add("$method $route $bearer ${body.orEmpty()}")
            answer(route)
        },
        clock = { 4_000 },
    )

    @Test
    fun stoppingSendsOneCommandThatOnlyStops() {
        val order = client { stopped("REQUESTED") }.stop("tok", reading(true), "id-1")
        assertEquals(StopOrder(StopPhase.REQUESTED, accepted = true), order)
        val (method, route, bearer, body) = sent.single().split(" ", limit = 4)
        assertEquals(listOf("POST", "/api/v1/transmitter/stop", "tok"), listOf(method, route, bearer))
        val command = JSONObject(body)
        assertEquals(setOf("command_id", "actor", "target", "action", "timestamp_utc"), command.keySet())
        assertEquals("ana", command.getString("actor"))
        assertEquals("transmitter", command.getString("target"))
        assertEquals("transmitter.stop", command.getString("action"))
        assertEquals(SIMULATED_BOOT, command.getString("timestamp_utc"))
    }

    @Test
    fun onlyAReadingOfMutedRfConfirms() {
        fun answer(mute: String?, rf: String = "UNKNOWN") = client { stopped(mute, rf) }.stop("tok", reading(true), "id").phase
        assertEquals(StopPhase.CONFIRMED, answer("CONFIRMED", "MUTED"))
        assertEquals(StopPhase.CONFIRMED, answer("CONFIRMED", "FAULT-MUTED"))
        assertEquals(StopPhase.UNCONFIRMED, answer("CONFIRMED", "ACTIVE"))
        assertEquals(StopPhase.UNCONFIRMED, answer("UNCONFIRMED"))
        assertEquals(StopPhase.UNCONFIRMED, answer("SOMETHING_NEW"))
        assertEquals(StopPhase.UNCONFIRMED, answer(null))
    }

    @Test
    fun aRoleThatMayNotMuteSendsNothing() {
        assertEquals(StopOrder(StopPhase.REFUSED, problem = Problem.FORBIDDEN), client { stopped("REQUESTED") }.stop("tok", reading(false), "id"))
        assertEquals(emptyList(), sent)
        assertEquals(StopPhase.REFUSED, client { me("read") }.stop("tok", null, "id").phase)
        assertEquals(listOf("GET /api/v1/me tok "), sent)
    }

    @Test
    fun withoutAReadingTheServerIsAskedWhoStops() {
        val order = client { if (it.endsWith("/me")) me("read", "inhibit") else stopped("REQUESTED") }.stop("tok", null, "id")
        assertEquals(StopPhase.REQUESTED, order.phase)
        assertEquals(listOf("GET", "POST"), sent.map { it.substringBefore(" ") })
    }

    @Test
    fun aRefusalAndNoAnswerAreToldApart() {
        fun failing(status: Int) = client { Response(status, "") }.stop("tok", reading(true), "id")
        assertEquals(StopOrder(StopPhase.REFUSED, problem = Problem.SIGNED_OUT), failing(401))
        assertEquals(StopOrder(StopPhase.REFUSED, problem = Problem.FORBIDDEN), failing(403))
        assertEquals(StopPhase.REFUSED, failing(409).phase)
        val silent = client { throw IOException("gone") }.stop("tok", reading(true), "id")
        assertEquals(StopOrder(StopPhase.UNCONFIRMED, problem = Problem.UNREACHABLE), silent)
        val other = client { throw SSLException("other certificate") }.stop("tok", reading(true), "id")
        assertEquals(Problem.CERTIFICATE, other.problem)
        assertEquals(StopPhase.UNCONFIRMED, other.phase)
    }

    @Test
    fun aLaterReadingReplacesOnlyAnOrderTheServerTook() {
        val taken = StopOrder(StopPhase.REQUESTED, accepted = true)
        assertNull(afterReading(taken))
        val refused = StopOrder(StopPhase.REFUSED)
        assertEquals(refused, afterReading(refused))
        val confirmed = reading(true).copy(rf = "MUTED", mute = "CONFIRMED")
        assertEquals(StopPhase.CONFIRMED, shownStop(null, confirmed))
        assertEquals(StopPhase.REFUSED, shownStop(refused, confirmed))
        assertNull(shownStop(null, reading(true)))
        assertNull(shownStop(null, null))
    }
}
