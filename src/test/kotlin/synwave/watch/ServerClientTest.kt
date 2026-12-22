// =============================================================================
// SYNWAVE - ServerClientTest.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull
import kotlin.test.assertTrue

private const val SYSTEM = """{"status":"ok","data":{"health":"DEGRADED","simulated":true,"transmitter":{"mute_request":{"status":"UNCONFIRMED"}}}}"""
private const val ALARMS = """{"status":"ok","data":{"alarms":[
  {"alarm_id":"a","code":"ONE","severity":"CRITICAL","active":true},
  {"alarm_id":"b","code":"TWO","severity":"WARNING","active":true},
  {"alarm_id":"c","code":"OLD","severity":"CRITICAL","active":false}]}}"""

class ServerClientTest {
    private val sent = mutableListOf<String>()

    private fun client(answer: (String) -> Response) = ServerClient { method, route, bearer, body ->
        sent.add("$method $route $bearer ${body.orEmpty()}")
        answer(route)
    }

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
    fun readingOnlyReadsAndPutsTheGravestAlarmFirst() {
        val client = client { Response(200, if (it.endsWith("system")) SYSTEM else ALARMS) }
        val summary = (client.read("tok") as Outcome.Ok).value
        assertEquals("DEGRADED", summary.health)
        assertEquals("UNCONFIRMED", summary.mute)
        assertTrue(summary.simulated)
        assertEquals(listOf("CRITICAL ONE", "WARNING TWO"), summary.alerts.map { it.text })
        assertEquals(listOf("GET /api/v1/system tok ", "GET /api/v1/alarms tok "), sent)
    }

    @Test
    fun anEndedSessionAndAStrangeAnswerAreToldApart() {
        assertEquals(Outcome.Failed(Problem.SIGNED_OUT), client { Response(401, "") }.read("tok"))
        assertEquals(Outcome.Failed(Problem.FORBIDDEN), client { Response(403, "") }.read("tok"))
        assertEquals(Outcome.Failed(Problem.NOT_THIS_SERVER), client { Response(200, "<html>") }.read("tok"))
        assertNull(summaryOf("""{"data":{}}""", ALARMS))
    }
}
