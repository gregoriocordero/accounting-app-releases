package app.accounting.ui

import android.content.Context
import android.content.res.Configuration
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.waitUntilAtLeastOneExists
import androidx.compose.ui.test.assertIsDisplayed
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.MainActivity
import app.accounting.R
import app.accounting.update.UpdateChecker
import app.accounting.update.WhatsNew
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.Locale

/**
 * The app language setting: a forced language against the phone's, the Settings choice, and what the forced locale keeps.
 * The phone language is the Robolectric qualifier of each test. Synthetic data only.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class LanguageSettingTest {

    companion object {
        init {
            UpdateChecker.autoCheckEnabled = false
            Tutorial.autoStartEnabled = false
        }
    }

    @get:Rule
    val composeRule = createEmptyComposeRule().waitsForDatabase()

    private val context: Context = ApplicationProvider.getApplicationContext()
    private lateinit var originalLocale: Locale
    private var scenario: ActivityScenario<MainActivity>? = null

    @Before
    fun saveLocale() {
        originalLocale = Locale.getDefault()
    }

    // The process-wide default locale and the stored choice go back, so no other test sees a forced language.
    @After
    fun restore() {
        scenario?.close()
        scenario = null
        Locale.setDefault(originalLocale)
        LanguageSetting.set(context, null)
    }

    /** A string in the given language, read without the Activity. */
    private fun inLang(tag: String, id: Int): String =
        context.createConfigurationContext(Configuration().apply { setLocale(Locale.forLanguageTag(tag)) }).getString(id)

    private fun launch(): ActivityScenario<MainActivity> {
        val s = ActivityScenario.launch(MainActivity::class.java)
        scenario = s
        return s
    }

    private fun awaitHome(tag: String) {
        composeRule.waitUntilAtLeastOneExists(hasText(inLang(tag, R.string.home_total)), timeoutMillis = 10_000)
        composeRule.waitForIdle()
    }

    private fun activityLocale(s: ActivityScenario<MainActivity>): String {
        var tag = ""
        s.onActivity { tag = it.resources.configuration.locales[0].toLanguageTag() }
        return tag
    }

    @Test
    @Config(sdk = [36], qualifiers = "en-rUS")
    fun englishPhoneForcedItalianShowsItalian() {
        LanguageSetting.set(context, "it")
        val s = launch()
        awaitHome("it")
        composeRule.onNodeWithText(inLang("it", R.string.home_total)).assertIsDisplayed()
        assertEquals("it", Locale.getDefault().language)
        assertEquals("it", activityLocale(s).substringBefore('-'))
    }

    @Test
    @Config(sdk = [36], qualifiers = "it-rIT")
    fun italianPhoneForcedEnglishShowsEnglish() {
        LanguageSetting.set(context, "en")
        val s = launch()
        awaitHome("en")
        composeRule.onNodeWithText(inLang("en", R.string.home_total)).assertIsDisplayed()
        assertEquals("en", Locale.getDefault().language)
        assertEquals("en", activityLocale(s).substringBefore('-'))
    }

    @Test
    @Config(sdk = [36], qualifiers = "en-rUS")
    fun settingsChoiceChangesLanguageAndSettingsStaysOpen() {
        launch()
        awaitHome("en")
        composeRule.onNodeWithContentDescription(inLang("en", R.string.tab_settings)).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(inLang("en", R.string.settings_language)) and hasClickAction(), 10_000)
        composeRule.onNode(hasText(inLang("en", R.string.settings_language)) and hasClickAction()).performScrollTo().performClick()
        composeRule.onNode(hasText(inLang("en", R.string.settings_language_it)) and hasClickAction()).performClick()

        // Recreated in Italian: the Settings page is still open.
        composeRule.waitUntilAtLeastOneExists(hasText(inLang("it", R.string.settings_language)) and hasClickAction(), 10_000)
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(inLang("it", R.string.tab_settings)).fetchSemanticsNodes().isNotEmpty())
        assertEquals("it", Locale.getDefault().language)

        // Back to the phone's language: English again, Settings still open.
        composeRule.onNode(hasText(inLang("it", R.string.settings_language)) and hasClickAction()).performScrollTo().performClick()
        composeRule.onNode(hasText(inLang("it", R.string.settings_language_system)) and hasClickAction()).performClick()
        composeRule.waitUntilAtLeastOneExists(hasText(inLang("en", R.string.settings_language)) and hasClickAction(), 10_000)
        composeRule.waitForIdle()
        assertTrue(composeRule.onAllNodesWithText(inLang("en", R.string.tab_settings)).fetchSemanticsNodes().isNotEmpty())
        assertEquals("en", Locale.getDefault().language)
    }

    // The phone is in dark mode here; the forced context must keep the phone's font scale and dark mode, and change only the locale.
    @Test
    @Config(sdk = [36], qualifiers = "en-rUS-night")
    fun forcedLocaleKeepsThePhonesFontScaleAndDarkMode() {
        LanguageSetting.set(context, "it")
        val phone = context.resources.configuration
        assertEquals(Configuration.UI_MODE_NIGHT_YES, phone.uiMode and Configuration.UI_MODE_NIGHT_MASK)
        val wrapped = LanguageSetting.wrap(context).resources.configuration
        assertEquals(phone.fontScale, wrapped.fontScale, 0.001f)
        assertEquals(Configuration.UI_MODE_NIGHT_YES, wrapped.uiMode and Configuration.UI_MODE_NIGHT_MASK)
        assertEquals("it", wrapped.locales[0].language)
    }

    @Test
    fun unknownStoredValueIsThePhoneLanguage() {
        context.getSharedPreferences("settings", Context.MODE_PRIVATE).edit().putString("language", "fr").commit()
        assertNull(LanguageSetting.get(context))
        assertSame(context, LanguageSetting.wrap(context))
    }

    @Test
    @Config(sdk = [36], qualifiers = "en-rGB")
    fun forcedEnglishKeepsBritishVariant() {
        LanguageSetting.set(context, "en")
        val s = launch()
        awaitHome("en")
        assertEquals("en-GB", Locale.getDefault().toLanguageTag())
        assertEquals("en-GB", activityLocale(s))
    }

    @Test
    @Config(sdk = [36], qualifiers = "en-rUS")
    fun whatsNewFollowsTheForcedLanguage() {
        LanguageSetting.set(context, "it")
        val s = launch()
        awaitHome("it")
        // The last seen version is 30000, so the notes of 30001 are pending.
        context.getSharedPreferences("updates", Context.MODE_PRIVATE).edit().putLong(WhatsNew.KEY_SEEN, 30000L).commit()
        s.onActivity { activity ->
            val notes = WhatsNew.notesFor(activity)
            assertTrue(notes.any { it.text.contains("I tuoi dati restano.") })
        }
    }
}
