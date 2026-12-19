package app.accounting.update

import android.content.Context
import androidx.core.content.pm.PackageInfoCompat

/**
 * What's new after an update: the store changelog of each version, packed in the APK as assets/changelogs/<locale>/<versionCode>.txt
 * (generated from fastlane/metadata by app/build.gradle.kts). Offline; nothing is sent.
 */
object WhatsNew {
    private const val PREFS = "updates"
    internal const val KEY_SEEN = "whatsNewVersionCode"

    data class Note(val code: Long, val text: String)

    /** Version code as in build.gradle.kts (major*10000 + minor*100 + patch) -> "3.0.1". */
    fun versionName(code: Long): String = "${code / 10_000}.${code / 100 % 100}.${code % 100}"

    /**
     * Version codes whose notes to show, newest first. [stored] is the last code seen (null when the key is missing).
     * A missing key on a new installation shows nothing; on an update from a version without this feature, only the installed one.
     * Codes without a text in [available] are skipped.
     */
    fun pending(stored: Long?, installed: Long, newInstall: Boolean, available: Set<Long>): List<Long> = when {
        stored == null -> if (newInstall || installed !in available) emptyList() else listOf(installed)
        stored < installed -> available.filter { it > stored && it <= installed }.sortedDescending()
        else -> emptyList()
    }

    /** Notes to show at this start (newest first), in Italian when the app language is Italian, else en-US. Stores nothing. */
    fun notesFor(context: Context): List<Note> = try {
        val info = context.packageManager.getPackageInfo(context.packageName, 0)
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        val stored = if (prefs.contains(KEY_SEEN)) prefs.getLong(KEY_SEEN, 0L) else null
        val folder = if (context.resources.configuration.locales[0].language == "it") "it-IT" else "en-US"
        val available = context.assets.list("changelogs/$folder").orEmpty()
            .mapNotNull { it.removeSuffix(".txt").toLongOrNull() }.toSet()
        val codes = pending(stored, PackageInfoCompat.getLongVersionCode(info), info.firstInstallTime == info.lastUpdateTime, available)
        codes.map { code ->
            Note(code, context.assets.open("changelogs/$folder/$code.txt").bufferedReader().use { it.readText().trim() })
        }
    } catch (e: Exception) {
        // A damaged or missing text must not stop the start: nothing is shown.
        emptyList()
    }

    /** Stores the installed version code: its notes are not shown again. */
    fun markSeen(context: Context) {
        val code = PackageInfoCompat.getLongVersionCode(context.packageManager.getPackageInfo(context.packageName, 0))
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putLong(KEY_SEEN, code).apply()
    }
}
