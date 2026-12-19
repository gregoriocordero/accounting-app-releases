package app.accounting.update

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Release offered to the user: tag as shown ("v1.2.3"), notes, and the APK link (or the release page). */
data class Release(val tag: String, val notes: String, val link: String)

sealed interface Outcome {
    data class Newer(val release: Release) : Outcome
    data object UpToDate : Outcome
    data object Failed : Outcome
}

object UpdateChecker {
    const val RELEASES_REPO = "gregoriocordero/accounting-app-releases"

    private const val PREFS = "updates"
    internal const val KEY_LAST_CHECK = "lastCheckEpochMs"
    internal const val KEY_LAST_REMINDER = "lastReminderEpochMs"
    private const val KEY_SKIPPED = "skippedVersion"
    private const val DAY_MS = 24L * 60 * 60 * 1000
    private const val WEEK_MS = 7 * DAY_MS

    /** Tests set this to false so the smoke test never reaches the network. */
    @Volatile
    var autoCheckEnabled = true

    /** "v1.2.3" or "1.2" -> [1, 2, 3] (missing parts are 0); anything else -> null. */
    fun parseVersion(tag: String): List<Int>? {
        val parts = tag.removePrefix("v").split(".")
        if (parts.size !in 1..3) return null
        val numbers = parts.map { part ->
            if (part.isEmpty() || !part.all { it in '0'..'9' }) return null
            part.toIntOrNull() ?: return null
        }
        return numbers + List(3 - numbers.size) { 0 }
    }

    /** True only when both versions parse and remote is strictly greater. */
    fun isNewer(remote: String, current: String): Boolean {
        val r = parseVersion(remote) ?: return false
        val c = parseVersion(current) ?: return false
        return r.zip(c).map { (a, b) -> a.compareTo(b) }.firstOrNull { it != 0 }?.let { it > 0 } ?: false
    }

    /** Reads one release object. Throws JSONException when a required field is missing. */
    fun parseRelease(json: String): Release = parseReleaseObject(JSONObject(json))

    /**
     * Reads the releases list (GitHub order, newest first) and returns the highest version. Drafts, prereleases and
     * tags that do not parse are ignored. An empty list, or none left, gives null.
     */
    fun parseLatest(json: String): Release? {
        val releases = JSONArray(json)
        var best: JSONObject? = null
        for (i in 0 until releases.length()) {
            val o = releases.getJSONObject(i)
            if (o.optBoolean("draft") || o.optBoolean("prerelease")) continue
            val tag = o.optString("tag_name")
            if (parseVersion(tag) == null) continue
            if (best == null || isNewer(tag, best.optString("tag_name"))) best = o
        }
        return best?.let(::parseReleaseObject)
    }

    private fun parseReleaseObject(o: JSONObject): Release {
        val assets = o.optJSONArray("assets")
        val apk = (0 until (assets?.length() ?: 0))
            .mapNotNull { assets?.optJSONObject(it) }
            .firstOrNull { it.optString("name").endsWith(".apk") }
            ?.optString("browser_download_url")
            ?: ""
        val notes = if (o.isNull("body")) "" else o.getString("body")
        // Only links into the releases repository are opened; anything else is refused.
        val link = apk.ifEmpty { o.getString("html_url") }
        require(link.startsWith("https://github.com/$RELEASES_REPO/")) { "Unexpected release link" }
        return Release(tag = o.getString("tag_name"), notes = notes, link = link)
    }

    /**
     * Highest release (not "latest": 2.5.2 stays marked latest for old installations), or null when the repository has
     * none (empty list, or HTTP 404). Throws on any other failure.
     */
    suspend fun fetchLatest(): Release? = withContext(Dispatchers.IO) {
        val conn = URL("https://api.github.com/repos/$RELEASES_REPO/releases?per_page=100").openConnection() as HttpURLConnection
        try {
            conn.requestMethod = "GET"
            conn.setRequestProperty("Accept", "application/vnd.github+json")
            conn.setRequestProperty("User-Agent", "accounting-app")
            conn.connectTimeout = 10_000
            conn.readTimeout = 10_000
            when (conn.responseCode) {
                404 -> null
                200 -> parseLatest(conn.inputStream.bufferedReader().use { it.readText() })
                else -> throw IOException("HTTP ${conn.responseCode}")
            }
        } finally {
            conn.disconnect()
        }
    }

    /** Installed version name from PackageManager (not BuildConfig), e.g. "1.0". */
    fun currentVersion(context: Context): String =
        context.packageManager.getPackageInfo(context.packageName, 0).versionName.orEmpty()

    /** Runs a check now (manual or automatic) and records the attempt time. */
    suspend fun check(context: Context): Outcome {
        val now = System.currentTimeMillis()
        val outcome = try {
            val release = fetchLatest()
            if (release != null && isNewer(release.tag, currentVersion(context))) Outcome.Newer(release) else Outcome.UpToDate
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Outcome.Failed
        }
        prefs(context).edit().putLong(KEY_LAST_CHECK, now).apply()
        return outcome
    }

    /** Daily automatic check (only when the Settings switch is on): returns a release to offer, or null when not due, failed, up to date or skipped. */
    suspend fun autoCheck(context: Context, checker: suspend (Context) -> Outcome = { check(it) }): Release? {
        val last = prefs(context).getLong(KEY_LAST_CHECK, 0L)
        if (System.currentTimeMillis() - last < DAY_MS) return null
        val newer = (checker(context) as? Outcome.Newer)?.release ?: return null
        return newer.takeUnless { it.tag == prefs(context).getString(KEY_SKIPPED, null) }
    }

    /** Weekly reminder, only while the automatic check is off: true when 7 days passed since the later of the last check and the last reminder. Missing dates (0): false. */
    fun shouldRemind(now: Long, lastCheck: Long, lastReminder: Long, autoOn: Boolean): Boolean {
        val last = maxOf(lastCheck, lastReminder)
        return !autoOn && last > 0 && now - last >= WEEK_MS
    }

    /** Start-time reminder decision. The first start (no check and no reminder yet) only records the date and returns false. */
    fun remindDue(context: Context, autoOn: Boolean, now: Long = System.currentTimeMillis()): Boolean {
        val prefs = prefs(context)
        val lastCheck = prefs.getLong(KEY_LAST_CHECK, 0L)
        val lastReminder = prefs.getLong(KEY_LAST_REMINDER, 0L)
        if (lastCheck == 0L && lastReminder == 0L) {
            prefs.edit().putLong(KEY_LAST_REMINDER, now).apply()
            return false
        }
        return shouldRemind(now, lastCheck, lastReminder, autoOn)
    }

    /** The reminder dialog was answered (Check now or Later): the next reminder is due 7 days later. */
    fun recordReminder(context: Context) {
        prefs(context).edit().putLong(KEY_LAST_REMINDER, System.currentTimeMillis()).apply()
    }

    /** "Later": hides this exact version from the automatic check. */
    fun skip(context: Context, tag: String) {
        prefs(context).edit().putString(KEY_SKIPPED, tag).apply()
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
