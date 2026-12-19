package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.hapticfeedback.HapticFeedback
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.R
import app.accounting.ui.components.LocalTapHaptics
import app.accounting.ui.components.PillButton
import app.accounting.ui.components.Segmented
import app.accounting.ui.components.tapHaptics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Button vibration: one tap on a control vibrates, scrolls and taps on empty space do not. Synthetic labels only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
@OptIn(ExperimentalTestApi::class)
class TapHapticsTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private class CountingHaptics : HapticFeedback {
        var count = 0
        override fun performHapticFeedback(hapticFeedbackType: HapticFeedbackType) {
            count++
        }
    }

    private val haptics = CountingHaptics()

    /** Shows the content on a full-size box with the tap haptics modifier, as AppShell does. */
    private fun show(enabled: Boolean = true, content: @Composable () -> Unit) {
        composeRule.activity.setContent {
            CompositionLocalProvider(LocalHapticFeedback provides haptics, LocalTapHaptics provides enabled) {
                AppTheme {
                    Box(Modifier.fillMaxSize().tapHaptics()) { content() }
                }
            }
        }
    }

    @Test
    fun clickingAButtonVibratesOnce() {
        show { Button(onClick = {}) { Text("Save") } }
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        assertEquals(1, haptics.count)
    }

    @Test
    fun clickingPillButtonAndSegmentedOptionVibratesOnceEach() {
        show {
            Box(Modifier.fillMaxSize()) {
                PillButton(text = "Pill", onClick = {})
                Segmented(options = listOf("First", "Second"), selected = 0, onSelect = {})
            }
        }
        composeRule.onNodeWithText("Pill").performClick()
        composeRule.waitForIdle()
        assertEquals(1, haptics.count)
        composeRule.onNodeWithText("Second").performClick()
        composeRule.waitForIdle()
        assertEquals(2, haptics.count)
    }

    @Test
    fun tappingPlainTextDoesNotVibrate() {
        show { Text("Plain") }
        composeRule.onNodeWithText("Plain").performClick()
        composeRule.waitForIdle()
        assertEquals(0, haptics.count)
    }

    @Test
    fun scrollingAClickableListDoesNotVibrate() {
        lateinit var listState: LazyListState
        show {
            listState = rememberLazyListState()
            LazyColumn(Modifier.fillMaxSize().testTag(LIST_TAG), state = listState) {
                items(60) { i ->
                    Box(Modifier.fillMaxWidth().height(48.dp).clickable {}) { Text("Row $i") }
                }
            }
        }
        composeRule.onNodeWithTag(LIST_TAG).performTouchInput { swipeUp() }
        composeRule.waitForIdle()
        assertTrue("the list must have scrolled", listState.firstVisibleItemIndex > 0)
        assertEquals(0, haptics.count)
    }

    @Test
    fun buttonDoesNotVibrateWhenSettingIsOff() {
        show(enabled = false) { Button(onClick = {}) { Text("Save") } }
        composeRule.onNodeWithText("Save").performClick()
        composeRule.waitForIdle()
        assertEquals(0, haptics.count)
    }

    @Test
    fun settingsSwitchTurnsButtonVibrationOff() {
        var received: Boolean? = null
        composeRule.activity.setContent {
            AppTheme {
                SettingsScreen(
                    currentVersion = "9.8.7",
                    onBack = {},
                    onAccounts = {},
                    onCategories = {},
                    onOpeningBalances = {},
                    onImport = {},
                    onImportCashew = {},
                    onBackup = {},
                    onCheckUpdates = {},
                    investmentsTab = true,
                    onInvestmentsTab = {},
                    buttonHaptics = true,
                    onButtonHaptics = { received = it },
                    onShowTour = {},
                )
            }
        }
        val label = composeRule.activity.getString(R.string.settings_button_haptics)
        composeRule.onNode(hasText(label) and isToggleable()).performScrollTo().performClick()
        composeRule.waitForIdle()
        assertEquals(false, received)
    }

    private companion object {
        const val LIST_TAG = "tap-haptics-list"
    }
}
