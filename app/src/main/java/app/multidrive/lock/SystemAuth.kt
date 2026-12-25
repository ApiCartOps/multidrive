package app.multidrive.lock

import android.app.KeyguardManager
import android.content.Context
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators.BIOMETRIC_WEAK
import androidx.biometric.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import androidx.biometric.BiometricPrompt
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

/** Whether a fingerprint or face is enrolled. "Weak" is the class that includes most face unlock. */
fun hasBiometrics(context: Context) =
    BiometricManager.from(context).canAuthenticate(BIOMETRIC_WEAK) == BiometricManager.BIOMETRIC_SUCCESS

fun hasScreenLock(context: Context) = context.getSystemService(KeyguardManager::class.java).isDeviceSecure

/**
 * Shows the phone's own prompt. With [screenLock] it also accepts the phone's PIN, pattern or
 * password; otherwise it takes fingerprint or face only, with [fallback] as the way out.
 */
fun systemAuth(
    activity: FragmentActivity,
    lock: LockViewModel,
    title: String,
    screenLock: Boolean,
    fallback: String = "Cancel",
    onSuccess: () -> Unit,
    onError: (String?) -> Unit = {},
) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
            lock.authenticating = false
            onSuccess()
        }

        override fun onAuthenticationError(code: Int, message: CharSequence) {
            lock.authenticating = false
            lock.foreground()
            val cancelled = code == BiometricPrompt.ERROR_USER_CANCELED ||
                code == BiometricPrompt.ERROR_CANCELED ||
                code == BiometricPrompt.ERROR_NEGATIVE_BUTTON
            onError(message.toString().takeUnless { cancelled })
        }
    }
    val info = BiometricPrompt.PromptInfo.Builder().setTitle(title)
    if (screenLock) {
        info.setAllowedAuthenticators(BIOMETRIC_WEAK or DEVICE_CREDENTIAL)
    } else {
        info.setAllowedAuthenticators(BIOMETRIC_WEAK).setNegativeButtonText(fallback)
    }
    lock.authenticating = true
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(info.build())
}
