package app.accounting.move

import android.content.Context
import android.content.pm.PackageManager
import app.accounting.update.UpdateChecker

/** What the move notice at start shows: nothing, install the new app (a), open it (b), or the data is moved (c). */
enum class MoveNotice { NONE, NOT_INSTALLED, INSTALLED, DONE }

/**
 * The move from this app (app.accounting) to the new app (io.github.gregoriocordero.accounting, version 3.0.0).
 * "move" SharedPreferences: "done" (set by the new app through [MoveProvider]) and the time the notice was last answered.
 */
object MoveState {
    const val NEW_APP = "io.github.gregoriocordero.accounting"
    private const val PREFS = "move"
    private const val KEY_DONE = "done"
    private const val KEY_ANSWERED = "answeredEpochMs"
    private const val NEW_APP_MAJOR = 3
    private const val WEEK_MS = 7 * 24L * 60 * 60 * 1000

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun isDone(context: Context): Boolean = prefs(context).getBoolean(KEY_DONE, false)

    /** Commits: the new app reads this flag right after the call returns. */
    fun markDone(context: Context) {
        prefs(context).edit().putBoolean(KEY_DONE, true).commit()
    }

    fun isInstalled(context: Context): Boolean = try {
        context.packageManager.getPackageInfo(NEW_APP, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    /** The notice was answered: the next not-installed notice waits a week. */
    fun recordAnswer(context: Context, now: Long = System.currentTimeMillis()) {
        prefs(context).edit().putLong(KEY_ANSWERED, now).apply()
    }

    /** The notice for this start (not called on a start with the tour: that start shows nothing and records nothing). */
    fun noticeAtStart(context: Context, now: Long = System.currentTimeMillis()): MoveNotice =
        decide(isInstalled(context), isDone(context), prefs(context).getLong(KEY_ANSWERED, 0L), now)

    /** A release of 3.0.0 or later installs the new app (the update dialog says so). */
    fun installsNewApp(tag: String): Boolean = (UpdateChecker.parseVersion(tag)?.first() ?: 0) >= NEW_APP_MAJOR

    /**
     * The notice rule. Installed: DONE when the new app said so, else INSTALLED (every start). Not installed (or done but
     * uninstalled): NOT_INSTALLED at the first start (lastAnswered 0) and again 7 days after the last answer, else NONE.
     */
    fun decide(installed: Boolean, done: Boolean, lastAnswered: Long, now: Long): MoveNotice = when {
        installed && done -> MoveNotice.DONE
        installed -> MoveNotice.INSTALLED
        lastAnswered == 0L || now - lastAnswered >= WEEK_MS -> MoveNotice.NOT_INSTALLED
        else -> MoveNotice.NONE
    }
}
