package app.multidrive.lock

import android.app.Application
import android.content.Context
import android.os.SystemClock
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class LockSettings(
    val method: LockMethod = LockMethod.None,
    /** Fingerprint or face as a shortcut past a PIN, password or pattern. */
    val biometric: Boolean = false,
    /** How long the app may be in the background before it asks again. */
    val timeoutMs: Long = 60_000,
)

/**
 * Whether the app is locked, and the lock's settings. A new process or a new activity starts
 * locked; rotating the phone keeps the state.
 */
class LockViewModel(application: Application) : AndroidViewModel(application) {
    private val prefs = application.getSharedPreferences("lock", Context.MODE_PRIVATE)

    var settings by mutableStateOf(load())
        private set
    var locked by mutableStateOf(settings.method != LockMethod.None)
        private set

    /** The app's screens aren't built until the first unlock, so nothing shows or runs before it. */
    var opened by mutableStateOf(!locked)
        private set

    /** Whether this lock screen has already offered fingerprint or face by itself. */
    var prompted = false

    /** True while a system prompt is up; on some phones it sends the app to the background. */
    var authenticating = false
    private var leftAt: Long? = null

    fun background() {
        if (leftAt == null) leftAt = SystemClock.elapsedRealtime()
    }

    fun foreground() {
        if (authenticating) return
        val away = leftAt?.let { SystemClock.elapsedRealtime() - it } ?: return
        leftAt = null
        if (away >= settings.timeoutMs) lock()
    }

    fun lock() {
        if (settings.method == LockMethod.None || locked) return
        locked = true
        prompted = false
    }

    fun unlock() {
        leftAt = null
        locked = false
        opened = true
        prefs.edit().remove(FAILURES).remove(BLOCKED_UNTIL).apply()
    }

    /** Milliseconds until another attempt is allowed. */
    fun waitMs(): Long =
        (prefs.getLong(BLOCKED_UNTIL, 0) - System.currentTimeMillis()).coerceIn(0, MAX_WAIT_MS)

    /** Checks a PIN, password or pattern, counting wrong ones. */
    suspend fun check(secret: String): Boolean {
        if (waitMs() > 0) return false
        val stored = Hashed(prefs.getString(SALT, null).orEmpty(), prefs.getString(HASH, null).orEmpty())
        val right = withContext(Dispatchers.Default) { stored.salt.isNotEmpty() && stored.matches(secret) }
        if (right) {
            prefs.edit().remove(FAILURES).remove(BLOCKED_UNTIL).apply()
        } else {
            val failures = prefs.getInt(FAILURES, 0) + 1
            prefs.edit()
                .putInt(FAILURES, failures)
                .putLong(BLOCKED_UNTIL, System.currentTimeMillis() + waitAfter(failures))
                .apply()
        }
        return right
    }

    suspend fun setSecret(method: LockMethod, secret: String) {
        require(method.ownSecret && method.problem(secret) == null)
        val hashed = withContext(Dispatchers.Default) { Hashed.of(secret) }
        prefs.edit().putString(SALT, hashed.salt).putString(HASH, hashed.hash).apply()
        save(settings.copy(method = method))
    }

    fun useDeviceLock() {
        prefs.edit().remove(SALT).remove(HASH).apply()
        save(settings.copy(method = LockMethod.Device, biometric = false))
    }

    fun setBiometric(on: Boolean) = save(settings.copy(biometric = on))

    fun setTimeout(ms: Long) = save(settings.copy(timeoutMs = ms))

    fun turnOff() {
        prefs.edit().clear().apply()
        settings = LockSettings()
        unlock()
    }

    private fun save(new: LockSettings) {
        settings = new
        prefs.edit()
            .putString(METHOD, new.method.name)
            .putBoolean(BIOMETRIC, new.biometric)
            .putLong(TIMEOUT, new.timeoutMs)
            .apply()
    }

    private fun load() = LockSettings(
        method = LockMethod.entries.firstOrNull { it.name == prefs.getString(METHOD, null) } ?: LockMethod.None,
        biometric = prefs.getBoolean(BIOMETRIC, false),
        timeoutMs = prefs.getLong(TIMEOUT, 60_000),
    )

    private companion object {
        const val METHOD = "method"
        const val BIOMETRIC = "biometric"
        const val TIMEOUT = "timeout"
        const val SALT = "salt"
        const val HASH = "hash"
        const val FAILURES = "failures"
        const val BLOCKED_UNTIL = "blockedUntil"
    }
}
