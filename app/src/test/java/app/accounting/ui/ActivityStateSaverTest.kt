package app.accounting.ui

import androidx.compose.runtime.saveable.SaverScope
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.YearMonth

/** The restore of [ActivityState]: a state saved by the version before yearsOpen has four values and restores closed. */
class ActivityStateSaverTest {

    private val anySaveable = SaverScope { true }

    @Test
    fun restoresFourSavedValuesWithTheYearsClosed() {
        val restored = ActivityState.Saver.restore(listOf("2026-06", 0, "bakery", true))!!

        assertEquals(YearMonth.of(2026, 6), restored.month)
        assertEquals("bakery", restored.query)
        assertTrue(restored.searchOpen)
        assertFalse(restored.yearsOpen)
    }

    @Test
    fun keepsTheYearsOpenThroughSaveAndRestore() {
        val state = ActivityState(YearMonth.of(2026, 6), 0, "bakery", true, yearsOpen = true)

        val saved = with(ActivityState.Saver) { anySaveable.save(state) }!!
        val restored = ActivityState.Saver.restore(saved)!!

        assertTrue(restored.yearsOpen)
        assertEquals("bakery", restored.query)
    }
}
