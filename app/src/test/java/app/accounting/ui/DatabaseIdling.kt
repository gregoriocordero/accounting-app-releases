package app.accounting.ui

import androidx.arch.core.executor.ArchTaskExecutor
import androidx.arch.core.executor.DefaultTaskExecutor
import androidx.arch.core.executor.TaskExecutor
import androidx.compose.ui.test.IdlingResource
import androidx.compose.ui.test.junit4.ComposeTestRule
import java.util.concurrent.atomic.AtomicInteger

/**
 * Room runs its queries and writes on the disk executor of ArchTaskExecutor (no test sets another one). Compose's
 * waitForIdle does not wait for that work, so a query still running counts as done, and a test then closes the
 * database under it. This counts the disk tasks; the rule registered with [waitsForDatabase] waits until none runs.
 */
internal object DatabaseIdling : IdlingResource {
    private val running = AtomicInteger(0)
    private val total = AtomicInteger(0)
    private val default = DefaultTaskExecutor()

    init {
        ArchTaskExecutor.getInstance().setDelegate(object : TaskExecutor() {
            override fun executeOnDiskIO(runnable: Runnable) {
                running.incrementAndGet()
                total.incrementAndGet()
                default.executeOnDiskIO {
                    try {
                        runnable.run()
                    } finally {
                        running.decrementAndGet()
                    }
                }
            }

            override fun postToMainThread(runnable: Runnable) = default.postToMainThread(runnable)

            override fun isMainThread(): Boolean = default.isMainThread
        })
    }

    /** Disk tasks started since the start of the JVM. */
    val started: Int get() = total.get()

    override val isIdleNow: Boolean get() = running.get() == 0

    override fun getDiagnosticMessageIfBusy(): String? =
        if (running.get() == 0) null else "${running.get()} database task(s) still running"
}

/** Makes every wait of this rule (waitForIdle, assertions, waitUntil) also wait for the database. */
internal fun <R : ComposeTestRule> R.waitsForDatabase(): R {
    registerIdlingResource(DatabaseIdling)
    return this
}
