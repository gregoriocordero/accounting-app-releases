package app.accounting

import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.lifecycleScope
import app.accounting.data.defaultRateFetch
import app.accounting.ui.AppLockState
import app.accounting.ui.AppShell
import app.accounting.ui.AppTheme
import app.accounting.ui.LanguageSetting
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

// FragmentActivity (a ComponentActivity) is needed by the biometric unlock prompt.
class MainActivity : FragmentActivity() {
    // The app language (Settings) is applied before any resource or format is read.
    override fun attachBaseContext(newBase: Context) {
        super.attachBaseContext(LanguageSetting.wrap(newBase))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark status bar icons in the light theme, light ones in the dark theme; older Android versions draw edge-to-edge like 15+.
        enableEdgeToEdge()
        setContent {
            AppTheme {
                AppShell((application as AccountingApp).repository, rateFetch = defaultRateFetch)
            }
        }
    }

    override fun onStart() {
        super.onStart()
        val now = SystemClock.elapsedRealtime()
        AppLockState.onStart(now)
        // Exchange rates in the background, at most every six hours; the repository asks nothing while one currency is in use.
        if (RatesRefresh.due(now)) {
            lifecycleScope.launch {
                try {
                    (application as AccountingApp).repository.refreshRates()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Silent: the rates stay as they were; the next try is six hours later while the app runs, or at its next start.
                }
            }
        }
    }

    override fun onStop() { super.onStop(); AppLockState.onStop(SystemClock.elapsedRealtime()) }
}
