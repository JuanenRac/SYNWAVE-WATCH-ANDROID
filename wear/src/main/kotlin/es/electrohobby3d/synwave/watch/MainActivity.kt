// =============================================================================
// SYNWAVE - MainActivity.kt
// Copyright (C) 2026 JuanenRac (Electro Hobby 3D) <electrohobby3d@gmail.com>
// GPL-3.0-or-later - see LICENSE
// =============================================================================
package es.electrohobby3d.synwave.watch

import android.content.Context
import android.os.Bundle
import android.security.keystore.KeyGenParameterSpec
import android.security.keystore.KeyProperties
import android.util.Base64
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import synwave.watch.Address
import synwave.watch.Outcome
import synwave.watch.PinnedTransport
import synwave.watch.Problem
import synwave.watch.Sealer
import synwave.watch.ServerClient
import synwave.watch.Summary
import synwave.watch.parseAddress
import synwave.watch.peekFingerprint
import synwave.watch.readableFingerprint
import java.security.KeyStore
import javax.crypto.KeyGenerator
import javax.crypto.SecretKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
private class Store(context: Context) {
    private val preferences = context.getSharedPreferences("server", Context.MODE_PRIVATE)

    val address: String get() = preferences.getString("address", "").orEmpty()
    val fingerprint: String get() = preferences.getString("fingerprint", "").orEmpty()

    private fun bound() = "$address|$fingerprint"

    fun trust(address: String, fingerprint: String) {
        preferences.edit().clear().putString("address", address).putString("fingerprint", fingerprint).apply()
    }

    fun forget() = preferences.edit().clear().apply()

    fun token(): String? {
        val text = preferences.getString("token", null) ?: return null
        return runCatching { Sealer(keystoreKey()).open(Base64.decode(text, Base64.NO_WRAP), bound()) }.getOrNull()
    }

    fun keep(token: String) {
        // Without a working Keystore the token is not stored at all: it then lasts as long as the application.
        runCatching { Base64.encodeToString(Sealer(keystoreKey()).seal(token, bound()), Base64.NO_WRAP) }
            .onSuccess { preferences.edit().putString("token", it).apply() }
    }

    fun drop() = preferences.edit().remove("token").apply()
}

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
                        App(store)
                    }
                }
            }
        }
    }
}

@Composable
private fun App(store: Store) {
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

    fun refresh() = work {
        val held = token ?: return@work
        val server = client() ?: return@work
        when (val result = withContext(Dispatchers.IO) { server.read(held) }) {
            is Outcome.Ok -> summary = result.value
            is Outcome.Failed -> {
                problem = result.problem
                // Old figures are not left on the screen as if they were current.
                summary = null
                if (result.problem == Problem.SIGNED_OUT) {
                    store.drop()
                    token = null
                }
            }
        }
    }

    fun forget() {
        store.forget()
        address = ""
        fingerprint = ""
        offered = null
        token = null
        summary = null
        problem = null
        needsCode = false
    }

    LaunchedEffect(token) { if (token != null) refresh() }

    problem?.let { Line(stringResource(messageOf(it)), Color(0xFFFFB300)) }
    if (busy) Line(stringResource(R.string.working))

    when {
        token != null -> {
            summary?.let { SummaryView(it) }
            Action(R.string.refresh) { refresh() }
            Action(R.string.sign_out) {
                work {
                    val held = token
                    val server = client()
                    if (held != null && server != null) withContext(Dispatchers.IO) { server.signOut(held) }
                    store.drop()
                    token = null
                    summary = null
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
    Line(stringResource(label), Color.LightGray)
    BasicTextField(
        value = value,
        onValueChange = onChange,
        singleLine = true,
        textStyle = TextStyle(color = Color.White, fontSize = 14.sp, textAlign = TextAlign.Center),
        cursorBrush = SolidColor(Color.White),
        keyboardOptions = KeyboardOptions(keyboardType = keyboard, autoCorrectEnabled = false),
        visualTransformation = if (hidden) PasswordVisualTransformation() else VisualTransformation.None,
        modifier = Modifier.fillMaxWidth().border(1.dp, Color.Gray).padding(8.dp),
    )
}
