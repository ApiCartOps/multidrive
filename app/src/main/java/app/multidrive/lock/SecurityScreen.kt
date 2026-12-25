package app.multidrive.lock

import app.multidrive.ui.Icons
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.foundation.layout.Row
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.compose.LifecycleResumeEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private val timeouts = listOf(0L to "Immediately", 60_000L to "After 1 minute", 300_000L to "After 5 minutes")

/** Where the lock is chosen. Every change first asks for the current one. */
@Composable
fun SecurityScreen(lock: LockViewModel, onMenu: (() -> Unit)?) {
    val activity = LocalActivity.current as FragmentActivity
    val settings = lock.settings
    var verifying by remember { mutableStateOf<(() -> Unit)?>(null) }
    var creating by remember { mutableStateOf<LockMethod?>(null) }

    // Re-read on return, in case the user just enrolled a fingerprint in the phone's settings.
    var biometrics by remember { mutableStateOf(hasBiometrics(activity)) }
    var screenLock by remember { mutableStateOf(hasScreenLock(activity)) }
    LifecycleResumeEffect(Unit) {
        biometrics = hasBiometrics(activity)
        screenLock = hasScreenLock(activity)
        onPauseOrDispose {}
    }

    fun guarded(change: () -> Unit) {
        when {
            settings.method.ownSecret -> verifying = change
            settings.method == LockMethod.Device && screenLock ->
                systemAuth(activity, lock, "Confirm it's you", screenLock = true, onSuccess = change)
            else -> change()
        }
    }

    fun choose(method: LockMethod) = guarded {
        when (method) {
            LockMethod.None -> lock.turnOff()
            // Prove the phone lock works before depending on it.
            LockMethod.Device ->
                systemAuth(activity, lock, "Use your screen lock", screenLock = true, onSuccess = lock::useDeviceLock)
            else -> creating = method
        }
    }

    Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(4.dp)) {
            onMenu?.let { IconButton(onClick = it) { Icon(Icons.Menu, contentDescription = "Open side panel") } }
            Text("Security", style = MaterialTheme.typography.titleLarge, modifier = Modifier.padding(12.dp))
        }
        Heading("App lock")
        LockMethod.entries.forEach { method ->
            val available = method != LockMethod.Device || screenLock
            val selected = settings.method == method
            ListItem(
                headlineContent = { Text(method.label) },
                supportingContent = when {
                    !available -> ({ Text("Set a screen lock in the phone's settings first") })
                    method == LockMethod.Device -> ({ Text("The phone's PIN, pattern, password, fingerprint or face") })
                    selected && method.ownSecret -> ({ Text("Tap to change it") })
                    else -> null
                },
                leadingContent = { RadioButton(selected = selected, onClick = null, enabled = available) },
                modifier = Modifier.selectable(selected = selected, enabled = available, role = Role.RadioButton) {
                    if (!selected || method.ownSecret && method != LockMethod.None) choose(method)
                },
            )
        }

        if (settings.method.ownSecret) {
            HorizontalDivider()
            val on = settings.biometric && biometrics
            fun toggle() = guarded {
                if (on) {
                    lock.setBiometric(false)
                } else {
                    systemAuth(activity, lock, "Turn on fingerprint or face", screenLock = false, onSuccess = {
                        lock.setBiometric(true)
                    })
                }
            }
            ListItem(
                headlineContent = { Text("Fingerprint or face") },
                supportingContent = {
                    Text(
                        if (biometrics) "Unlock without typing"
                        else "Add a fingerprint or face in the phone's settings first",
                    )
                },
                trailingContent = { Switch(checked = on, onCheckedChange = null, enabled = biometrics) },
                modifier = Modifier.clickable(enabled = biometrics, role = Role.Switch) { toggle() },
            )
        }

        if (settings.method != LockMethod.None) {
            HorizontalDivider()
            Heading("Lock when you leave the app")
            timeouts.forEach { (ms, label) ->
                val selected = settings.timeoutMs == ms
                ListItem(
                    headlineContent = { Text(label) },
                    leadingContent = { RadioButton(selected = selected, onClick = null) },
                    modifier = Modifier.selectable(selected = selected, role = Role.RadioButton) {
                        if (!selected) guarded { lock.setTimeout(ms) }
                    },
                )
            }
            TextButton(onClick = lock::lock, modifier = Modifier.padding(8.dp)) { Text("Lock now") }
        }
    }

    verifying?.let { change ->
        VerifyDialog(lock, onDismiss = { verifying = null }) {
            verifying = null
            change()
        }
    }
    creating?.let { method -> CreateDialog(lock, method) { creating = null } }
}

@Composable
private fun Heading(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
    )
}

@Composable
private fun VerifyDialog(lock: LockViewModel, onDismiss: () -> Unit, onVerified: () -> Unit) {
    val method = lock.settings.method
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(lock.waitMs()) }
    var checking by remember { mutableStateOf(false) }
    LaunchedEffect(wait > 0) {
        while (wait > 0) {
            delay(500)
            wait = lock.waitMs()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Enter your current ${method.label}") },
        text = {
            Column {
                SecretEntry(method, "Continue", enabled = wait == 0L && !checking) { secret ->
                    checking = true
                    scope.launch {
                        if (lock.check(secret)) {
                            onVerified()
                        } else {
                            error = "Wrong ${method.label}"
                            wait = lock.waitMs()
                        }
                        checking = false
                    }
                }
                val note = if (wait > 0) "Too many tries. Wait ${(wait + 999) / 1000} s." else error
                note?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
    )
}

/** Asks for a new secret twice. */
@Composable
private fun CreateDialog(lock: LockViewModel, method: LockMethod, onDone: () -> Unit) {
    val scope = rememberCoroutineScope()
    var first by remember { mutableStateOf<String?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    AlertDialog(
        onDismissRequest = onDone,
        title = { Text(if (first == null) "New ${method.label}" else "Repeat the ${method.label}") },
        text = {
            Column {
                SecretEntry(method, if (first == null) "Next" else "Save") { secret ->
                    val problem = method.problem(secret)
                    when {
                        problem != null -> error = problem
                        first == null -> {
                            first = secret
                            error = null
                        }
                        first != secret -> {
                            first = null
                            error = "They didn't match. Start again."
                        }
                        else -> scope.launch {
                            lock.setSecret(method, secret)
                            onDone()
                        }
                    }
                }
                Text(
                    error ?: when (method) {
                        LockMethod.Pin -> "4 to 12 digits"
                        LockMethod.Password -> "At least 6 characters"
                        else -> "Join at least 4 dots"
                    },
                    color = if (error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 8.dp),
                )
            }
        },
        confirmButton = {},
        dismissButton = { TextButton(onClick = onDone) { Text("Cancel") } },
    )
}
