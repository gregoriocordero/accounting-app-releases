package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Content colour inside AppTheme is the theme's text colour, so Text outside a Surface stays readable. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class AppThemeTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun contentColorIsTheTextColorInTheLightTheme() {
        var contentColor by mutableStateOf(Color.Unspecified)
        var textPrimary by mutableStateOf(Color.Unspecified)
        composeRule.activity.setContent {
            AppTheme {
                contentColor = LocalContentColor.current
                textPrimary = appColors().textPrimary
            }
        }
        composeRule.waitForIdle()
        assertEquals(textPrimary, contentColor)
        assertEquals(Color(0xFF111113), contentColor)
    }

    @Test
    @Config(sdk = [36], qualifiers = "night")
    fun contentColorIsTheTextColorInTheDarkTheme() {
        var contentColor by mutableStateOf(Color.Unspecified)
        var textPrimary by mutableStateOf(Color.Unspecified)
        composeRule.activity.setContent {
            AppTheme {
                contentColor = LocalContentColor.current
                textPrimary = appColors().textPrimary
            }
        }
        composeRule.waitForIdle()
        assertEquals(textPrimary, contentColor)
        assertEquals(Color(0xFFF5F5F7), contentColor)
    }
}
