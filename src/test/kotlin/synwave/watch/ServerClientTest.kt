// =============================================================================
// SYNWAVE - ServerClientTest.kt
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

private const val SYSTEM = """{"status":"ok","timestamp_utc":"1970-01-01T00:00:10Z","data":{"health":"DEGRADED","simulated":true,
  "transmitter":{"state":"FAULT_MUTED","rf_condition":"UNKNOWN","mute_request":{"status":"UNCONFIRMED"},"reference":{"source":null},"local_only":{"locked":true}}}}"""
private const val OPERATOR = """{"data":{"actor":"ana","role":"operator","permissions":["read","acknowledge"]}}"""
private const val VIEWER = """{"data":{"actor":"watch","role":"viewer","permissions":["read"]}}"""
private const val ALARMS = """{"status":"ok","data":{"alarms":[
  {"alarm_id":"a","code":"ONE","severity":"CRITICAL","active":true},
  {"alarm_id":"b","code":"TWO","severity":"WARNING","active":true},
  {"alarm_id":"d","code":"SEEN","severity":"CRITICAL","active":true,"acknowledged_by":"bo"},
  {"alarm_id":"c","code":"OLD","severity":"CRITICAL","active":false}]}}"""

class ServerClientTest {
    private val sent = mutableListOf<String>()

    private fun client(answer: (String) -> Response) = ServerClient(
        { method, route, bearer, body ->
            sent.add("$method $route $bearer ${body.orEmpty()}")
            answer(route)
        },
        clock = { 4_000 },
    )

    private fun reading(me: String) = client {
        Response(200, if (it.endsWith("system")) SYSTEM else if (it.endsWith("alarms")) ALARMS else me)
    }

    private fun summary(me: String = OPERATOR) = (reading(me).read("tok") as Outcome.Ok).value

    private fun refused(reason: String) = Response(401, """{"error":{"code":"UNAUTHENTICATED","details":{"reason":"$reason"}}}""")

    @Test
    fun aUserSignsInAndGetsTheTokenOfTheSession() {
        val client = client { Response(200, """{"status":"ok","data":{"token":"s.abc"}}""") }
        assertEquals(Outcome.Ok("s.abc"), client.signIn("ana", "long password", ""))
        assertTrue(sent.single().startsWith("POST /api/auth/login null "))
        assertTrue("\"user\":\"ana\"" in sent.single())
        assertTrue("code" !in sent.single())
    }

    @Test
    fun theSecondFactorIsAskedForAndSent() {
        assertEquals(Outcome.Failed(Problem.CODE_REQUIRED), client { refused("code_required") }.signIn("ana", "p", ""))
        assertEquals(Outcome.Failed(Problem.BAD_CODE), client { refused("bad_code") }.signIn("ana", "p", "000000"))
        assertTrue("\"code\":\"000000\"" in sent.last())
        assertEquals(Outcome.Failed(Problem.CREDENTIALS), client { refused("bad_credentials") }.signIn("ana", "p", ""))
        assertEquals(Outcome.Failed(Problem.TOO_MANY), client { Response(429, "") }.signIn("ana", "p", ""))
    }

    @Test
    fun anAccessTokenIsCheckedWithoutSigningIn() {
        val good = client { Response(200, """{"data":{"actor":"watch","role":"viewer"}}""") }
        assertEquals(Outcome.Ok("tok"), good.signIn("", "tok", ""))
        assertEquals("GET /api/v1/me tok ", sent.single())
        assertEquals(Outcome.Failed(Problem.CREDENTIALS), client { Response(401, "") }.signIn("", "tok", ""))
        assertEquals(Outcome.Failed(Problem.CREDENTIALS), good.signIn("", "two words", ""))
    }

    @Test
    fun readingOnlyReadsAndPutsTheUnseenGravestAlarmFirst() {
        val summary = summary()
        assertEquals("DEGRADED", summary.health)
        assertEquals("FAULT_MUTED", summary.transmitter)
        assertEquals("UNKNOWN", summary.rf)
        assertEquals("UNCONFIRMED", summary.mute)
        assertEquals("", summary.reference)
        assertTrue(summary.localOnly)
        assertTrue(summary.simulated)
        assertEquals(6_000, summary.clockOffsetMs)
        assertEquals(listOf("ONE", "TWO", "SEEN"), summary.alarms.map { it.code })
        assertEquals("bo", summary.alarms.last().acknowledgedBy)
        assertEquals(listOf("GET /api/v1/system tok ", "GET /api/v1/alarms tok ", "GET /api/v1/me tok "), sent)
    }

    @Test
    fun acknowledgingIsOfferedOnlyToARoleThatMay() {
        assertTrue(summary().canAcknowledge)
        val viewer = summary(VIEWER)
        assertFalse(viewer.canAcknowledge)
        sent.clear()
        assertEquals(Outcome.Failed(Problem.FORBIDDEN), client { Response(200, "") }.acknowledge("tok", viewer, "a", "id-1"))
        assertTrue(sent.isEmpty())
    }

    @Test
    fun anAcknowledgementIsACommandWithTheTimeOfTheServer() {
        val summary = summary()
        sent.clear()
        assertEquals(Outcome.Ok(Unit), client { Response(200, "{}") }.acknowledge("tok", summary, "a", "id-1"))
        val (method, route, bearer, body) = sent.single().split(" ", limit = 4)
        assertEquals(listOf("POST", "/api/v1/alarms/a/acknowledge", "tok"), listOf(method, route, bearer))
        val command = JSONObject(body)
        assertEquals(setOf("command_id", "actor", "target", "action", "timestamp_utc"), command.keySet())
        assertEquals("ana", command.getString("actor"))
        assertEquals("a", command.getString("target"))
        assertEquals("alarm.acknowledge", command.getString("action"))
        assertEquals("1970-01-01T00:00:10Z", command.getString("timestamp_utc"))
    }

    @Test
    fun aRefusedAcknowledgementSaysWhy() {
        val summary = summary()
        fun answer(status: Int, body: String = "") = client { Response(status, body) }.acknowledge("tok", summary, "a", "id-1")
        assertEquals(Outcome.Failed(Problem.GONE), answer(404))
        assertEquals(Outcome.Failed(Problem.CLOCK), answer(409, """{"error":{"code":"STALE_COMMAND"}}"""))
        assertEquals(Outcome.Failed(Problem.NOT_THIS_SERVER), answer(409, """{"error":{"code":"ID_CONFLICT"}}"""))
        assertEquals(Outcome.Failed(Problem.SIGNED_OUT), answer(401))
        assertEquals(Outcome.Failed(Problem.FORBIDDEN), answer(403))
        assertEquals(Outcome.Failed(Problem.NOT_THIS_SERVER), client { Response(200, "") }.acknowledge("tok", summary, "../rf/inhibit", "id-2"))
    }

    @Test
    fun anEndedSessionAndAStrangeAnswerAreToldApart() {
        assertEquals(Outcome.Failed(Problem.SIGNED_OUT), client { Response(401, "") }.read("tok"))
        assertEquals(Outcome.Failed(Problem.FORBIDDEN), client { Response(403, "") }.read("tok"))
        assertEquals(Outcome.Failed(Problem.NOT_THIS_SERVER), client { Response(200, "<html>") }.read("tok"))
        assertNull(summaryOf("""{"data":{}}""", ALARMS, OPERATOR, 0))
    }
}
