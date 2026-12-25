package app.accounting.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/** The guard of one form against a double tap: its Save and Delete write through [launch]. */
internal class WriteOnce(private val scope: CoroutineScope) {
    // Not Compose state: a second tap can come before any recomposition, and nothing is drawn from it.
    private var taken = false

    /**
     * Runs [write], which also closes the page. While it runs, and after it succeeded, further calls do nothing.
     * A failed write frees the guard; an IllegalArgumentException goes to [refused] when one is given.
     */
    fun launch(refused: ((IllegalArgumentException) -> Unit)? = null, write: suspend () -> Unit) {
        if (taken) return
        taken = true
        scope.launch {
            var done = false
            try {
                write()
                done = true
            } catch (e: IllegalArgumentException) {
                if (refused == null) throw e
                refused(e)
            } finally {
                if (!done) taken = false
            }
        }
    }
}

@Composable
internal fun rememberWriteOnce(): WriteOnce {
    val scope = rememberCoroutineScope()
    return remember { WriteOnce(scope) }
}
