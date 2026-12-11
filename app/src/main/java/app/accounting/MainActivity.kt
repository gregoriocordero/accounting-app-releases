package app.accounting

import android.os.Bundle
import android.os.SystemClock
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.fragment.app.FragmentActivity
import app.accounting.ui.AppLockState
import app.accounting.ui.AppShell
import app.accounting.ui.AppTheme

// FragmentActivity (a ComponentActivity) is needed by the biometric unlock prompt.
class MainActivity : FragmentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Dark status bar icons in the light theme, light ones in the dark theme; older Android versions draw edge-to-edge like 15+.
        enableEdgeToEdge()
        setContent {
            AppTheme { AppShell((application as AccountingApp).repository) }
        }
    }

    override fun onStart() { super.onStart(); AppLockState.onStart(SystemClock.elapsedRealtime()) }
    override fun onStop() { super.onStop(); AppLockState.onStop(SystemClock.elapsedRealtime()) }
}
