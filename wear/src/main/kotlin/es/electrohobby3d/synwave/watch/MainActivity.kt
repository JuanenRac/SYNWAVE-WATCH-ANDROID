// =============================================================================
// SYNWAVE - MainActivity.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.clickable
import androidx.compose.foundation.Image
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import synwave.watch.Address
import synwave.watch.Outcome
import synwave.watch.PinnedTransport
import synwave.watch.Problem
import synwave.watch.ServerClient
import synwave.watch.StopOrder
import synwave.watch.StopPhase
import synwave.watch.afterReading
import synwave.watch.shownStop
import synwave.watch.Summary
import synwave.watch.parseAddress
import synwave.watch.pollDelayMs
import synwave.watch.peekFingerprint
import synwave.watch.readableFingerprint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.DateFormat
import java.util.Date
import java.util.UUID

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val store = Store(applicationContext)
        setContent {
            MaterialTheme {
                Box(modifier = Modifier.fillMaxSize().background(Color.Black)) {
                    Column(
                        modifier = Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 40.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text("SYNWAVE", color = Color(0xFFFF2A3C))
                        // A session that arrives from the phone, or is taken back, starts the screen afresh.
                        key(PhoneChanges.count) { App(store, lifecycle) }
                    }
                }
            }
        }
    }
}

@Composable
private fun App(store: Store, lifecycle: Lifecycle) {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var address by remember { mutableStateOf(store.address) }
    var fingerprint by remember { mutableStateOf(store.fingerprint) }
    var offered by remember { mutableStateOf<Pair<Address, String>?>(null) }
    var token by remember { mutableStateOf(store.token()) }
    var user by remember { mutableStateOf("") }
    var secret by remember { mutableStateOf("") }
    var code by remember { mutableStateOf("") }
    var needsCode by remember { mutableStateOf(false) }
    var summary by remember { mutableStateOf<Summary?>(null) }
    var problem by remember { mutableStateOf<Problem?>(null) }
    var busy by remember { mutableStateOf(false) }
    var answered by remember { mutableStateOf<Long?>(null) }
    var alerts by remember { mutableStateOf(store.alerts) }
    var refused by remember { mutableStateOf(false) }
    var stopOrder by remember { mutableStateOf<StopOrder?>(null) }
    // Counts the stops, so that a reading asked for before one does not speak for it.
    var stops by remember { mutableStateOf(0) }
    // Whether the role may mute, kept while the server does not answer: the stop stays at hand.
    var mayStop by remember { mutableStateOf<Boolean?>(null) }

    fun client(): ServerClient? = parseAddress(address)?.let { ServerClient(PinnedTransport(it, fingerprint)) }

    fun work(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        problem = null
        scope.launch {
            try {
                block()
            } finally {
                busy = false
            }
        }
    }

    /** One reading; true when the server answered. */
    suspend fun read(): Boolean {
        val held = token ?: return false
        val server = client() ?: return false
        val before = stops
        val result = withContext(Dispatchers.IO) { server.read(held) }
        // The session may have ended while the answer was on its way.
        if (token != held || store.token().let { it != null && it != held }) return false
        when (result) {
            is Outcome.Ok -> {
                summary = result.value
                mayStop = result.value.canStop
                if (before == stops) stopOrder = afterReading(stopOrder)
                answered = System.currentTimeMillis()
                problem = null
                store.failedChecks = 0
                Alerts.vibrate(context, Alerts.remember(context, result.value).announce)
                return true
            }
            is Outcome.Failed -> {
                problem = result.problem
                // Old figures are not left on the screen as if they were current.
                summary = null
                if (result.problem == Problem.SIGNED_OUT) {
                    store.drop()
                    token = null
                    Alerts.sessionChanged(context)
                }
                return false
            }
        }
    }

    fun refresh() = work { read() }

    fun acknowledge(alarmId: String) = work {
        val held = token ?: return@work
        val server = client() ?: return@work
        val current = summary ?: return@work
        val result = withContext(Dispatchers.IO) { server.acknowledge(held, current, alarmId, UUID.randomUUID().toString()) }
        read()
        if (result is Outcome.Failed && token != null) problem = result.problem
    }

    /** Sends one stop, without waiting for a reading in progress. */
    fun stop() {
        val held = token ?: return
        val server = client() ?: return
        val known = summary
        stops++
        val mine = stops
        stopOrder = StopOrder(StopPhase.REQUESTED)
        scope.launch {
            val order = withContext(Dispatchers.IO) { server.stop(held, known, UUID.randomUUID().toString()) }
            if (token != held || mine != stops) return@launch
            stopOrder = order
            order.problem?.let { problem = it }
            // The unit takes a moment to confirm: it is read now and once more shortly after.
            read()
            delay(3_000)
            read()
        }
    }

    val askToNotify = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        store.alerts = granted
        alerts = granted
        refused = !granted
        Alerts.sync(context)
    }

    fun switchAlerts(on: Boolean) {
        refused = false
        if (on && !Alerts.allowed(context)) {
            if (Build.VERSION.SDK_INT >= 33) askToNotify.launch(Manifest.permission.POST_NOTIFICATIONS) else refused = true
            return
        }
        store.alerts = on
        alerts = on
        Alerts.sync(context)
    }

    fun forget() {
        store.forget()
        Alerts.sessionChanged(context)
        address = ""
        fingerprint = ""
        offered = null
        token = null
        summary = null
        problem = null
        needsCode = false
        stopOrder = null
        mayStop = null
    }

    // Asks only while the screen is in front; a server that does not answer is asked less often.
    LaunchedEffect(token) {
        if (token == null) return@LaunchedEffect
        Alerts.sync(context)
        lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            var failures = 0
            while (true) {
                failures = if (read()) 0 else failures + 1
                delay(pollDelayMs(failures))
            }
        }
    }

    problem?.let { Line(stringResource(messageOf(it)), Color(0xFFFFB300)) }
    if (busy) Line(stringResource(R.string.working))

    when {
        token != null -> {
            if (store.phoneIssued != null) Line(stringResource(R.string.from_phone), Color.LightGray)
            // Offered until the server says the role may not mute.
            StopControl(mayStop != false, shownStop(stopOrder, summary)) { stop() }
            summary?.let { SummaryView(it) { alarmId -> acknowledge(alarmId) } }
            val last = answered
            if (summary == null && last != null) {
                Line(stringResource(R.string.last_answer, DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(last))), Color.LightGray)
            }
            Action(R.string.refresh) { refresh() }
            Action(if (alerts) R.string.alerts_off else R.string.alerts_on) { switchAlerts(!alerts) }
            if (refused) Line(stringResource(R.string.alerts_blocked), Color(0xFFFFB300))
            Line(stringResource(R.string.alerts_note), Color.LightGray)
            Action(R.string.sign_out) {
                work {
                    val held = token
                    val server = client()
                    // A session of the phone is only forgotten here: ending it on the server would sign the phone out.
                    if (held != null && server != null && store.phoneIssued == null) withContext(Dispatchers.IO) { server.signOut(held) }
                    store.drop()
                    token = null
                    summary = null
                    stopOrder = null
                    mayStop = null
                    Alerts.sessionChanged(context)
                }
            }
        }
        fingerprint.isEmpty() -> {
            Line(stringResource(R.string.not_connected))
            val shown = offered
            if (shown == null) {
                Field(R.string.server_address, address, KeyboardType.Uri) { address = it }
                Action(R.string.check_certificate) {
                    val parsed = parseAddress(address)
                    if (parsed == null) {
                        problem = Problem.ADDRESS
                    } else {
                        work {
                            val seen = withContext(Dispatchers.IO) { peekFingerprint(parsed) }
                            if (seen == null) problem = Problem.UNREACHABLE else offered = parsed to seen
                        }
                    }
                }
            } else {
                Line(stringResource(R.string.certificate_compare))
                Text(readableFingerprint(shown.second), color = Color.White, fontSize = 12.sp, textAlign = TextAlign.Center)
                Action(R.string.certificate_matches) {
                    store.trust(address.trim(), shown.second)
                    fingerprint = shown.second
                    offered = null
                }
                Action(R.string.change_server) { offered = null }
            }
        }
        else -> {
            Line(stringResource(R.string.not_connected))
            Field(R.string.user, user, KeyboardType.Ascii) { user = it }
            Field(R.string.password_or_token, secret, KeyboardType.Password, hidden = true) { secret = it }
            if (needsCode) Field(R.string.code, code, KeyboardType.Number) { code = it }
            Action(R.string.sign_in) {
                work {
                    val server = client() ?: return@work
                    when (val result = withContext(Dispatchers.IO) { server.signIn(user, secret, code) }) {
                        is Outcome.Ok -> {
                            store.keep(result.value)
                            secret = ""
                            needsCode = false
                            stopOrder = null
                            mayStop = null
                            token = result.value
                        }
                        is Outcome.Failed -> {
                            problem = result.problem
                            if (result.problem == Problem.CODE_REQUIRED) needsCode = true
                        }
                    }
                    code = ""
                }
            }
            Action(R.string.change_server) { forget() }
        }
    }
    if (token != null && problem == Problem.CERTIFICATE) Action(R.string.change_server) { forget() }
}

private fun messageOf(problem: Problem): Int = when (problem) {
    Problem.ADDRESS -> R.string.error_address
    Problem.UNREACHABLE -> R.string.error_unreachable
    Problem.CERTIFICATE -> R.string.error_certificate
    Problem.NOT_THIS_SERVER -> R.string.error_not_server
    Problem.CREDENTIALS -> R.string.error_credentials
    Problem.CODE_REQUIRED -> R.string.error_code_required
    Problem.BAD_CODE -> R.string.error_bad_code
    Problem.TOO_MANY -> R.string.error_too_many
    Problem.SIGNED_OUT -> R.string.error_signed_out
    Problem.FORBIDDEN -> R.string.error_forbidden
    Problem.GONE -> R.string.error_gone
    Problem.CLOCK -> R.string.error_clock
}

@Composable
internal fun Line(text: String, color: Color = Color.White) {
    Text(text, color = color, textAlign = TextAlign.Center)
}

@Composable
private fun Action(label: Int, onClick: () -> Unit) {
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Text(stringResource(label), modifier = Modifier.fillMaxWidth(), textAlign = TextAlign.Center)
    }
}

@Composable
private fun Field(label: Int, value: String, keyboard: KeyboardType, hidden: Boolean = false, onChange: (String) -> Unit) {
    // A secret is covered until the eye under it is pressed.
    var shown by remember { mutableStateOf(false) }
    Line(stringResource(label), Color.LightGray)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        visualTransformation = if (hidden && !shown) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().border(1.dp, Color.Gray).padding(8.dp),
    )
    if (hidden) {
        Image(
            painter = painterResource(if (shown) R.drawable.ic_eye_off else R.drawable.ic_eye),
            contentDescription = stringResource(if (shown) R.string.hide_secret else R.string.show_secret),
            colorFilter = ColorFilter.tint(Color.White),
            modifier = Modifier.clickable(role = Role.Button) { shown = !shown }.padding(8.dp).size(24.dp),
        )
    }
}
