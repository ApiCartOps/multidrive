package app.multidrive

import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.LaunchedEffect
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.fragment.app.FragmentActivity
import app.multidrive.lock.LockMethod
import app.multidrive.lock.LockViewModel
import app.multidrive.ui.MainViewModel
import app.multidrive.ui.MultiDriveUi

/** How long the splash screen's animated logo takes to settle in; see its animator XML files. */
private const val SPLASH_ANIMATION_MS = 650L

/** A FragmentActivity because the fingerprint and face prompt needs one. */
class MainActivity : FragmentActivity() {
    private val viewModel: MainViewModel by viewModels()
    private val lock: LockViewModel by viewModels()
    @Volatile private var splashAnimationDone = false

    override fun onCreate(savedInstanceState: Bundle?) {
        val splashScreen = installSplashScreen()
        super.onCreate(savedInstanceState)
        // Keeps the splash on screen until its logo animation has had time to play once,
        // since content (even a still-loading dashboard) would otherwise dismiss it immediately.
        splashScreen.setKeepOnScreenCondition { !splashAnimationDone }
        Handler(Looper.getMainLooper()).postDelayed({ splashAnimationDone = true }, SPLASH_ANIMATION_MS)
        splashScreen.setOnExitAnimationListener { provider ->
            provider.iconView.animate()
                .scaleX(1.15f).scaleY(1.15f).alpha(0f)
                .setDuration(220)
                .withEndAction { provider.remove() }
                .start()
        }
        enableEdgeToEdge()
        setContent {
            val protected = lock.settings.method != LockMethod.None
            LaunchedEffect(protected) { hideFromRecents(protected) }
            MultiDriveUi(viewModel, lock)
        }
    }

    override fun onStart() {
        super.onStart()
        lock.foreground()
    }

    override fun onStop() {
        super.onStop()
        if (!isChangingConfigurations) lock.background()
    }

    /** Keeps file names out of the recent-apps preview while a lock is on. */
    private fun hideFromRecents(hide: Boolean) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            setRecentsScreenshotEnabled(!hide)
        } else if (hide) {
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        } else {
            window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        }
    }
}
