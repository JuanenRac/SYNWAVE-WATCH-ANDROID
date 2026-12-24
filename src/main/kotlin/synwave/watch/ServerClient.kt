// =============================================================================
// SYNWAVE - ServerClient.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package synwave.watch

import org.json.JSONException
import org.json.JSONObject
import java.time.Instant
import java.time.format.DateTimeParseException

/** What the watch shows. A text of the server that is missing is left empty, and shown as unknown. */
data class Summary(
    val health: String,
    val transmitter: String,
    val rf: String,
    val mute: String,
    val reference: String,
    val localOnly: Boolean,
    val simulated: Boolean,
    val alarms: List<AlarmItem>,
    val actor: String,
    val canAcknowledge: Boolean,
    /** How far ahead of the clock of the watch the clock of the server is. */
    val clockOffsetMs: Long,
    /** Whether the server says the role may mute, which is what a stop needs. */
    val canStop: Boolean = false,
)

private val IDENTIFIER = Regex("[A-Za-z0-9._-]{1,64}")

/**
 * Signs in, reads, acknowledges alarms and stops. Acknowledging only records who saw an alarm, and a stop can only take RF
 * away; nothing here can arm, go on air or change the configuration.
 */
class ServerClient(private val transport: Transport, private val clock: () -> Long = System::currentTimeMillis) {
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
        val answers = mutableListOf<String>()
        for (route in listOf("/api/v1/system", "/api/v1/alarms", "/api/v1/me")) {
            val answer = transport.send("GET", route, token, null)
            if (answer.status != 200) return@attempt Outcome.Failed(problemOf(answer.status))
            answers.add(answer.body)
        }
        summaryOf(answers[0], answers[1], answers[2], clock())?.let { Outcome.Ok(it) } ?: Outcome.Failed(Problem.NOT_THIS_SERVER)
    }

    /**
     * Records that the person of [summary] has seen the alarm [alarmId]; the alarm stays as it is. The time of the command
     * is that of the server, from the last reading, so that a watch with a wrong clock is not refused.
     */
    fun acknowledge(token: String, summary: Summary, alarmId: String, commandId: String): Outcome<Unit> = attempt {
        if (!summary.canAcknowledge) return@attempt Outcome.Failed(Problem.FORBIDDEN)
        if (!IDENTIFIER.matches(alarmId)) return@attempt Outcome.Failed(Problem.NOT_THIS_SERVER)
        val command = JSONObject().put("command_id", commandId).put("actor", summary.actor).put("target", alarmId)
            .put("action", "alarm.acknowledge").put("timestamp_utc", Instant.ofEpochMilli(clock() + summary.clockOffsetMs).toString())
        val answer = transport.send("POST", "/api/v1/alarms/$alarmId/acknowledge", token, command.toString())
        val code = json(answer.body)?.optJSONObject("error")?.optString("code")
        when {
            answer.status == 200 -> Outcome.Ok(Unit)
            answer.status == 404 -> Outcome.Failed(Problem.GONE)
            answer.status == 409 && code == "STALE_COMMAND" -> Outcome.Failed(Problem.CLOCK)
            else -> Outcome.Failed(problemOf(answer.status))
        }
    }

    /**
     * Orders a stop, once. [known] is the last reading, which names the person and what the role may do; without one the
     * server is asked first. An order that gets no answer stays unconfirmed and is not sent again on its own. The server
     * never refuses a stop for the time written in it.
     */
    fun stop(token: String, known: Summary?, commandId: String): StopOrder {
        val order = attempt {
            var actor = known?.actor.orEmpty()
            var allowed = known?.canStop == true
            if (actor.isEmpty()) {
                val answer = transport.send("GET", "/api/v1/me", token, null)
                if (answer.status != 200) return@attempt Outcome.Ok(refused(problemOf(answer.status)))
                val me = data(answer.body) ?: return@attempt Outcome.Ok(refused(Problem.NOT_THIS_SERVER))
                actor = me.text("actor")
                allowed = may(me, "inhibit")
            }
            if (actor.isEmpty() || !allowed) return@attempt Outcome.Ok(refused(Problem.FORBIDDEN))
            val time = Instant.ofEpochMilli(clock() + (known?.clockOffsetMs ?: 0)).toString()
            val command = JSONObject().put("command_id", commandId).put("actor", actor).put("target", "transmitter")
                .put("action", "transmitter.stop").put("timestamp_utc", time)
            val answer = transport.send("POST", "/api/v1/transmitter/stop", token, command.toString())
            if (answer.status != 200 && answer.status != 202) return@attempt Outcome.Ok(refused(problemOf(answer.status)))
            val unit = data(answer.body)?.optJSONObject("resource")
            val mute = unit?.optJSONObject("mute_request")?.text("status").orEmpty()
            val phase = stopPhaseOf(mute, unit?.text("rf_condition").orEmpty()) ?: StopPhase.UNCONFIRMED
            Outcome.Ok(StopOrder(phase, accepted = true))
        }
        return when (order) {
            is Outcome.Ok -> order.value
            is Outcome.Failed -> StopOrder(StopPhase.UNCONFIRMED, problem = order.problem)
        }
    }

    private fun refused(problem: Problem) = StopOrder(StopPhase.REFUSED, problem = problem)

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

private fun JSONObject.text(name: String): String = if (isNull(name)) "" else optString(name)

private fun may(me: JSONObject, permission: String): Boolean {
    val permissions = me.optJSONArray("permissions") ?: return false
    return (0 until permissions.length()).any { permissions.optString(it) == permission }
}

private fun offsetOf(body: String, now: Long): Long = try {
    json(body)?.optString("timestamp_utc")?.let { Instant.parse(it).toEpochMilli() - now } ?: 0
} catch (_: DateTimeParseException) {
    0
}

/** The summary of the answers of `/api/v1/system`, `/api/v1/alarms` and `/api/v1/me`; null when they are not such answers. */
fun summaryOf(systemBody: String, alarmsBody: String, meBody: String, now: Long): Summary? {
    val system = data(systemBody) ?: return null
    val alarms = data(alarmsBody)?.optJSONArray("alarms") ?: return null
    val me = data(meBody) ?: return null
    val health = system.text("health")
    if (health.isEmpty()) return null
    val active = (0 until alarms.length()).mapNotNull { alarms.optJSONObject(it) }
        .filter { it.optBoolean("active") && it.text("alarm_id").isNotEmpty() }
        .map {
            AlarmItem(it.text("alarm_id"), it.text("code"), it.text("severity"), it.text("started_at"), it.text("acknowledged_by").ifEmpty { null })
        }
    val transmitter = system.optJSONObject("transmitter")
    val actor = me.text("actor")
    return Summary(
        health = health,
        transmitter = transmitter?.text("state").orEmpty(),
        rf = transmitter?.text("rf_condition").orEmpty(),
        mute = transmitter?.optJSONObject("mute_request")?.text("status").orEmpty(),
        reference = transmitter?.optJSONObject("reference")?.text("source").orEmpty(),
        localOnly = transmitter?.optJSONObject("local_only")?.optBoolean("locked") == true,
        simulated = system.optBoolean("simulated"),
        alarms = ordered(active),
        actor = actor,
        // Offered only when the server says the role may do it.
        canAcknowledge = actor.isNotEmpty() && may(me, "acknowledge"),
        clockOffsetMs = offsetOf(systemBody, now),
        canStop = actor.isNotEmpty() && may(me, "inhibit"),
    )
}
