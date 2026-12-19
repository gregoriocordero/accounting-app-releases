package app.accounting.ui

import androidx.activity.ComponentActivity
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.v2.createAndroidComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.ui.components.Segmented
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** A long account name on a 360 dp phone: the chip stays on the screen and its text is cut with an ellipsis. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], qualifiers = "en-rUS-w360dp-h640dp")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@OptIn(ExperimentalTestApi::class)
class SegmentedTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun aLongNameDoesNotPushTheChipOffTheScreen() {
        val long = "A very long account name that goes on and on and on for ever"
        composeRule.setContent { AppTheme { Segmented(listOf("All", long), selected = 0, onSelect = {}) } }
        composeRule.waitForIdle()

        val screenWidth = composeRule.onRoot().fetchSemanticsNode().size.width
        val chip = composeRule.onNode(hasText(long) and hasClickAction())
        chip.assertIsDisplayed()
        assertTrue("chip ends at ${chip.fetchSemanticsNode().boundsInRoot.right}, screen is $screenWidth", chip.fetchSemanticsNode().boundsInRoot.right <= screenWidth)

        val layouts = mutableListOf<TextLayoutResult>()
        chip.fetchSemanticsNode().config[SemanticsActions.GetTextLayoutResult].action!!.invoke(layouts)
        assertTrue("no text layout", layouts.isNotEmpty())
        assertTrue("the long name is not cut with an ellipsis", layouts.all { it.isLineEllipsized(0) })
    }
}
