package app.accounting.ui

import androidx.compose.ui.geometry.Rect
import app.accounting.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TourStopsTest {

    @Test
    fun everyTabsStopsAreOnThatTab() {
        for (tab in Tab.entries) {
            for (budgets in listOf(true, false)) {
                for (prices in listOf(true, false)) {
                    val stops = tabTourStops(tab, prices, budgets)
                    assertTrue(stops.isNotEmpty())
                    assertTrue(stops.all { it.tab == tab })
                }
            }
        }
    }

    @Test
    fun summaryHasBudgetsStopLastOnlyWhenBudgetsOn() {
        val on = tabTourStops(Tab.SUMMARY, marketPricesOn = false, budgetsOn = true)
        val off = tabTourStops(Tab.SUMMARY, marketPricesOn = false, budgetsOn = false)
        assertEquals(5, on.size)
        assertEquals(4, off.size)
        assertEquals(R.string.tour_summary_budgets, on.last().text)
        assertEquals(listOf(TourKeys.SUMMARY_BUDGETS), on.last().targets)
        assertTrue(off.none { it.text == R.string.tour_summary_budgets })
    }

    @Test
    fun investmentsPricesStopSpotlightsStatusAndRefreshWhenOn() {
        val stops = tabTourStops(Tab.INVESTMENTS, marketPricesOn = true, budgetsOn = false)
        assertTrue(stops.any { it.text == R.string.tour_inv_prices && it.targets == listOf(TourKeys.INV_STATUS, TourKeys.INV_REFRESH) })
        assertTrue(stops.none { it.text == R.string.tour_inv_prices_off })
    }

    @Test
    fun investmentsPricesOffStopHasNoTargetsAndNoStatus() {
        val stops = tabTourStops(Tab.INVESTMENTS, marketPricesOn = false, budgetsOn = false)
        val off = stops.single { it.text == R.string.tour_inv_prices_off }
        assertTrue(off.targets.isEmpty())
        assertTrue(stops.none { TourKeys.INV_STATUS in it.targets })
        assertTrue(stops.none { it.text == R.string.tour_inv_prices })
    }

    @Test
    fun fullTourSkipsInvestmentsWhenTabHidden() {
        val stops = fullTourStops(listOf(Tab.HOME, Tab.SUMMARY, Tab.TRENDS, Tab.ACTIVITY), marketPricesOn = true, budgetsOn = true)
        assertTrue(stops.none { it.tab == Tab.INVESTMENTS })
        assertEquals(R.string.tour_home_accounts, stops.first().text)
        val last = stops.last()
        assertEquals(Tab.HOME, last.tab)
        assertEquals(R.string.tour_end, last.text)
        assertEquals(listOf(TourKeys.HOME_HELP), last.targets)
    }

    @Test
    fun currentIsFirstActiveKeyThatHasARect() {
        val targets = TourTargets()
        val rect = Rect(0f, 0f, 10f, 10f)
        targets.active = listOf("a", "b", "c")
        assertNull(targets.current())
        targets.rects["c"] = rect
        assertEquals("c", targets.current())
        targets.rects["b"] = rect
        assertEquals("b", targets.current())
        targets.rects["a"] = rect
        assertEquals("a", targets.current())
    }
}
