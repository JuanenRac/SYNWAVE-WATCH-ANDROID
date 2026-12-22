// =============================================================================
// SYNWAVE - ServerClient.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import org.json.JSONException
import org.json.JSONObject

/** What the watch shows: nothing of it can change anything on the server. */
data class Summary(val health: String, val mute: String, val simulated: Boolean, val alerts: List<Alert>)

private val SEVERITIES = listOf("INFO", "WARNING", "ERROR", "CRITICAL")

/** Signs in and reads. The only requests that are not reads are signing in and out; no order is ever sent. */
class ServerClient(private val transport: Transport) {
    /**
     * With a [user], signs in with the password and, when the account asks for it, the one-time [code], and answers the
     * token of the session. Without a user, [secret] is an access token of the server, which is checked and answered.
     */
    fun signIn(user: String, secret: String, code: String): Outcome<String> = attempt {
        if (user.isBlank()) {
            if (!isToken(secret)) return@attempt Outcome.Failed(Problem.CREDENTIALS)
            val answer = transport.send("GET", "/api/v1/me", secret, null)
            if (answer.status == 200 && data(answer.body) != null) return@attempt Outcome.Ok(secret)
            return@attempt Outcome.Failed(if (answer.status == 401) Problem.CREDENTIALS else problemOf(answer.status))
        }
        val body = JSONObject().put("user", user.trim()).put("password", secret)
        if (code.isNotBlank()) body.put("code", code.trim())
        val answer = transport.send("POST", "/api/auth/login", null, body.toString())
        if (answer.status == 200) {
            val token = data(answer.body)?.optString("token").orEmpty()
            return@attempt if (isToken(token)) Outcome.Ok(token) else Outcome.Failed(Problem.NOT_THIS_SERVER)
        }
        if (answer.status != 401) return@attempt Outcome.Failed(problemOf(answer.status))
        val reason = json(answer.body)?.optJSONObject("error")?.optJSONObject("details")?.optString("reason")
        Outcome.Failed(
            when (reason) {
                "code_required" -> Problem.CODE_REQUIRED
                "bad_code" -> Problem.BAD_CODE
                else -> Problem.CREDENTIALS
            },
        )
    }

    fun read(token: String): Outcome<Summary> = attempt {
        val system = transport.send("GET", "/api/v1/system", token, null)
        if (system.status != 200) return@attempt Outcome.Failed(problemOf(system.status))
        val alarms = transport.send("GET", "/api/v1/alarms", token, null)
        if (alarms.status != 200) return@attempt Outcome.Failed(problemOf(alarms.status))
        summaryOf(system.body, alarms.body)?.let { Outcome.Ok(it) } ?: Outcome.Failed(Problem.NOT_THIS_SERVER)
    }

    /** Ends the session on the server. An access token has no session, and a failure changes nothing here. */
    fun signOut(token: String) {
        attempt { Outcome.Ok(transport.send("POST", "/api/auth/logout", token, "{}")) }
    }

    private fun problemOf(status: Int): Problem = when (status) {
        401 -> Problem.SIGNED_OUT
        403 -> Problem.FORBIDDEN
        429 -> Problem.TOO_MANY
        else -> Problem.NOT_THIS_SERVER
    }
}

private fun json(body: String): JSONObject? = try {
    JSONObject(body)
} catch (_: JSONException) {
    null
}

private fun data(body: String): JSONObject? = json(body)?.optJSONObject("data")

/** The summary of the answers of `/api/v1/system` and `/api/v1/alarms`; null when they are not such answers. */
fun summaryOf(systemBody: String, alarmsBody: String): Summary? {
    val system = data(systemBody) ?: return null
    val alarms = data(alarmsBody)?.optJSONArray("alarms") ?: return null
    val health = system.optString("health")
    if (health.isEmpty()) return null
    val active = (0 until alarms.length()).mapNotNull { alarms.optJSONObject(it) }.filter { it.optBoolean("active") }
    // The inbox shows the newest first, so the gravest alarms go in last.
    val inbox = AlertInbox()
    active.sortedBy { SEVERITIES.indexOf(it.optString("severity")) }.forEach {
        inbox.receive(Alert(it.optString("alarm_id"), "${it.optString("severity")} ${it.optString("code")}"))
    }
    val mute = system.optJSONObject("transmitter")?.optJSONObject("mute_request")?.optString("status").orEmpty()
    return Summary(health, mute, system.optBoolean("simulated"), inbox.items)
}
