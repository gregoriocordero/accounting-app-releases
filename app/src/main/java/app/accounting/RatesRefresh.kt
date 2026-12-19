package app.accounting

/**
 * Process-wide: when the exchange rates were last asked for. MainActivity asks again when the app starts and the last
 * attempt is more than six hours old, since Android keeps the process alive for days.
 */
object RatesRefresh {
    const val INTERVAL_MILLIS = 6 * 60 * 60 * 1000L
    private var lastAttempt: Long? = null

    /** True when no attempt was made or the last one is more than [INTERVAL_MILLIS] before [now]; that attempt is then recorded. */
    @Synchronized
    fun due(now: Long): Boolean {
        val last = lastAttempt
        if (last != null && now - last <= INTERVAL_MILLIS) return false
        lastAttempt = now
        return true
    }
}
