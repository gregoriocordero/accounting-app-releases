package app.accounting.ui

import android.content.Context
import androidx.annotation.VisibleForTesting
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import app.accounting.R
import app.accounting.ui.components.LockIcon
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.tapHaptics

/** The "App lock" setting (SharedPreferences "settings"); off by default. */
internal object AppLockSetting {
    private const val PREFS = "settings"
    private const val KEY = "app_lock"

    fun isOn(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean(KEY, false)

    fun set(context: Context, on: Boolean) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean(KEY, on).apply()
    }
}

/** Lock state of the process: a new process starts locked. MainActivity reports onStart/onStop. */
internal object AppLockState {
    const val GRACE_MILLIS = 60_000L
    var unlocked by mutableStateOf(false)
        private set
    private var backgroundSince: Long? = null

    // The unlock prompt's own credential screen may stop the activity too: its result arrives after onStart, so unlock() wins.
    fun onStop(now: Long) { backgroundSince = now }
    fun onStart(now: Long) {
        val since = backgroundSince ?: return
        backgroundSince = null
        if (now - since > GRACE_MILLIS) unlocked = false
    }
    fun unlock() { unlocked = true; backgroundSince = null }
    @VisibleForTesting fun reset() { unlocked = false; backgroundSince = null }
}

private const val LOCK_AUTHENTICATORS = BiometricManager.Authenticators.BIOMETRIC_WEAK or BiometricManager.Authenticators.DEVICE_CREDENTIAL

internal fun canUseAppLock(context: Context): Boolean =
    BiometricManager.from(context).canAuthenticate(LOCK_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS

/** Shows the phone's unlock prompt; calls onSuccess only when the user is recognised. */
internal fun showUnlockPrompt(activity: FragmentActivity, onSuccess: () -> Unit) {
    val callback = object : BiometricPrompt.AuthenticationCallback() {
        override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) { onSuccess() }
    }
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(activity.getString(R.string.app_name))
        .setSubtitle(activity.getString(R.string.app_lock_message))
        .setAllowedAuthenticators(LOCK_AUTHENTICATORS)
        .build()
    BiometricPrompt(activity, ContextCompat.getMainExecutor(activity), callback).authenticate(info)
}

@Composable
internal fun LockScreen(onUnlock: () -> Unit) {
    // The prompt opens by itself; the button is there after a cancel.
    LaunchedEffect(Unit) { onUnlock() }
    Column(
        Modifier.fillMaxSize().background(appColors().background),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(LockIcon, contentDescription = null, tint = appColors().textSecondary, modifier = Modifier.size(32.dp))
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.app_name), style = MaterialTheme.typography.headlineSmall, color = appColors().textPrimary)
        Spacer(Modifier.height(8.dp))
        Text(stringResource(R.string.app_lock_message), style = MaterialTheme.typography.bodyMedium, color = appColors().textSecondary)
        Spacer(Modifier.height(24.dp))
        PillButton(stringResource(R.string.app_lock_unlock), onClick = onUnlock, modifier = Modifier.tapHaptics())
    }
}
