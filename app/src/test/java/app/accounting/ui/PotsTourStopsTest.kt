package app.accounting.ui

import app.accounting.R
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The Pots tour stops: two on the Pots tab, in the full tour only when the tab is visible. Plain JVM. */
class PotsTourStopsTest {

    @Test
    fun potsTabHasItsTwoStops() {
        val stops = tabTourStops(Tab.POTS, marketPricesOn = false, budgetsOn = false)
        assertEquals(listOf(R.string.tour_pots_text, R.string.tour_pots_new_text), stops.map { it.text })
        assertTrue(stops.all { it.tab == Tab.POTS })
    }

    @Test
    fun fullTourHasNoPotsStopsWhenTheTabIsOff() {
        val tabs = Tab.entries.filter { it != Tab.POTS }
        val stops = fullTourStops(tabs, marketPricesOn = false, budgetsOn = true)
        assertFalse(stops.any { it.tab == Tab.POTS })
    }

    @Test
    fun fullTourHasThePotsStopsAfterInvestmentsWhenTheTabIsOn() {
        val stops = fullTourStops(Tab.entries.toList(), marketPricesOn = false, budgetsOn = true)
        val potsIndex = stops.indexOfFirst { it.tab == Tab.POTS }
        assertTrue(potsIndex > 0)
        assertEquals(2, stops.count { it.tab == Tab.POTS })
        assertTrue(stops.subList(0, potsIndex).all { it.tab != Tab.POTS })
        // The last stop is still the end stop on Home.
        assertEquals(Tab.HOME, stops.last().tab)
        assertEquals(R.string.tour_end, stops.last().text)
    }
}
