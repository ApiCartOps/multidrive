package app.multidrive.lock

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import app.multidrive.R
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/**
 * Covers the whole app until the user gets through. It is a window of its own so that it also
 * covers any dialog or sheet that was open when the app locked.
 */
@Composable
fun LockScreen(lock: LockViewModel, onReset: () -> Unit) {
    Surface(Modifier.fillMaxSize()) {}
    Dialog(
        onDismissRequest = {},
        properties = DialogProperties(
            dismissOnBackPress = false,
            dismissOnClickOutside = false,
            usePlatformDefaultWidth = false,
            decorFitsSystemWindows = false,
        ),
    ) {
        val activity = LocalActivity.current as FragmentActivity
        BackHandler { activity.moveTaskToBack(true) }
        // This window has its own system bars; keep their icons readable.
        val view = LocalView.current
        val dark = isSystemInDarkTheme()
        SideEffect {
            val window = (view.parent as? DialogWindowProvider)?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).run {
                isAppearanceLightStatusBars = !dark
                isAppearanceLightNavigationBars = !dark
            }
        }
        Surface(Modifier.fillMaxSize()) { LockContent(lock, activity, onReset) }
    }
}

@Composable
private fun LockContent(lock: LockViewModel, activity: FragmentActivity, onReset: () -> Unit) {
    val settings = lock.settings
    val scope = rememberCoroutineScope()
    var error by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(lock.waitMs()) }
    var checking by remember { mutableStateOf(false) }
    var resetting by remember { mutableStateOf(false) }

    val screenLock = settings.method == LockMethod.Device
    val biometric = settings.biometric && hasBiometrics(activity)

    fun prompt() = systemAuth(
        activity,
        lock,
        title = "Unlock MultiDrive",
        screenLock = screenLock,
        fallback = "Use ${settings.method.label}",
        onSuccess = lock::unlock,
        onError = { error = it },
    )

    // Offer the phone's prompt once, as soon as the app is actually on screen.
    val owner = LocalLifecycleOwner.current
    LaunchedEffect(owner) {
        owner.lifecycle.repeatOnLifecycle(Lifecycle.State.RESUMED) {
            if (!lock.prompted && (screenLock && hasScreenLock(activity) || biometric)) {
                lock.prompted = true
                prompt()
            }
        }
    }
    LaunchedEffect(wait > 0) {
        while (wait > 0) {
            delay(500)
            wait = lock.waitMs()
        }
    }

    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
        modifier = Modifier.fillMaxSize().safeDrawingPadding().imePadding().verticalScroll(rememberScrollState()).padding(24.dp),
    ) {
        Icon(
            painterResource(R.drawable.ic_logo_mono),
            contentDescription = null,
            tint = MaterialTheme.colorScheme.primary,
            modifier = Modifier.size(96.dp),
        )
        Text("MultiDrive is locked", style = MaterialTheme.typography.titleLarge)

        if (settings.method.ownSecret) {
            SecretEntry(settings.method, "Unlock", enabled = wait == 0L && !checking) { secret ->
                checking = true
                scope.launch {
                    if (lock.check(secret)) {
                        lock.unlock()
                    } else {
                        error = "Wrong ${settings.method.label}"
                        wait = lock.waitMs()
                    }
                    checking = false
                }
            }
            if (biometric) TextButton(onClick = ::prompt) { Text("Use fingerprint or face") }
        } else if (hasScreenLock(activity)) {
            Button(onClick = ::prompt) { Text("Unlock") }
        } else {
            Text("This phone no longer has a screen lock.", textAlign = TextAlign.Center)
        }

        val note = if (wait > 0) "Too many tries. Wait ${(wait + 999) / 1000} s." else error
        note?.let { Text(it, color = MaterialTheme.colorScheme.error, textAlign = TextAlign.Center) }

        TextButton(onClick = { resetting = true }) { Text("Can't unlock?") }
    }

    if (resetting) {
        AlertDialog(
            onDismissRequest = { resetting = false },
            title = { Text("Reset the app lock?") },
            text = {
                Text(
                    "This turns the lock off and disconnects every Google account from MultiDrive. " +
                        "Your files stay in Drive. You can add the accounts again afterwards.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    resetting = false
                    onReset()
                    lock.turnOff()
                }) { Text("Reset") }
            },
            dismissButton = { TextButton(onClick = { resetting = false }) { Text("Cancel") } },
        )
    }
}
