package app.accounting.ui

import android.content.Context
import android.content.res.Configuration
import java.util.Locale

/**
 * The "Language" setting (SharedPreferences "settings"): absent = the phone's language; "en" or "it" forces that language.
 * [wrap] applies it to the Activity's base context, so every string and every format follows it.
 */
internal object LanguageSetting {
    private const val PREFS = "settings"
    private const val KEY = "language"
    private val SUPPORTED = arrayOf("en", "it")

    // True once this process has changed the default locale, so a return to the phone's language restores it.
    private var forcedHere = false

    /** The stored choice, "en" or "it"; null (the phone's language) when absent or unknown. */
    fun get(context: Context): String? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY, null)?.takeIf { it in SUPPORTED }

    fun set(context: Context, tag: String?) {
        val edit = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
        if (tag == null) edit.remove(KEY) else edit.putString(KEY, tag)
        edit.apply()
    }

    /**
     * The base context with the chosen language. Only the locale is overridden: the empty Configuration keeps the PHONE's
     * font scale, dark mode and orientation (measured in LanguageSettingTest), not the base's. [Locale.setDefault] covers
     * the formatters, which read the default locale.
     */
    fun wrap(base: Context): Context {
        val forced = get(base)
        val phone = base.resources.configuration.locales
        if (forced == null) {
            // locales[0] is the phone's own default, the one the process starts with.
            if (forcedHere) {
                Locale.setDefault(phone[0])
                forcedHere = false
            }
            return base
        }
        // The phone's own locale of that language keeps its variant (en-GB stays en-GB).
        val locale = (0 until phone.size()).map { phone[it] }.firstOrNull { it.language == forced }
            ?: Locale.forLanguageTag(if (forced == "it") "it-IT" else "en-US")
        Locale.setDefault(locale)
        forcedHere = true
        return base.createConfigurationContext(Configuration().apply { setLocale(locale) })
    }
}
