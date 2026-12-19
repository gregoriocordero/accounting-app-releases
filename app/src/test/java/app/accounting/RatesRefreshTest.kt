package app.accounting

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** RatesRefresh.due: asked at the first start, then again only after six hours. Plain JVM; the times are made up. */
class RatesRefreshTest {

    @Test
    fun dueAtTheFirstStartAndAgainOnlyAfterSixHours() {
        // A base far above any time the object has seen (its state is process-wide).
        val base = Long.MAX_VALUE / 4
        val hour = 60 * 60 * 1000L
        assertTrue(RatesRefresh.due(base))
        assertFalse(RatesRefresh.due(base + 5 * hour))
        assertFalse("exactly six hours is not more than six hours", RatesRefresh.due(base + 6 * hour))
        assertTrue(RatesRefresh.due(base + 6 * hour + 1))
        assertFalse(RatesRefresh.due(base + 7 * hour))
    }
}
