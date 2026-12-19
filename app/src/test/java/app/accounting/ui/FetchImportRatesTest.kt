package app.accounting.ui

import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Synthetic data only. */
class FetchImportRatesTest {
    private val oldest = LocalDate.of(2026, 3, 2)

    /** Records the requests; answers the codes in [failing] as failed. */
    private class Recorder(private val failing: Set<String> = emptySet()) {
        val calls = mutableListOf<Pair<Set<String>, LocalDate>>()
        val history: HistoryFetch = { codes, from ->
            calls += codes to from
            codes.filter { it in failing }.toSet()
        }
    }

    @Test
    fun noForeignCodeMeansNoRequest() = runTest {
        val recorder = Recorder()
        assertTrue(fetchImportRates(emptySet(), "EUR", oldest, recorder.history).isEmpty())
        assertTrue(recorder.calls.isEmpty())
    }

    @Test
    fun noRowsMeansNoRequest() = runTest {
        val recorder = Recorder()
        assertTrue(fetchImportRates(setOf("USD"), "EUR", null, recorder.history).isEmpty())
        assertTrue(recorder.calls.isEmpty())
    }

    @Test
    fun oneRequestForTheForeignCodesAndTheMainCurrencyFromTheOldestDate() = runTest {
        val recorder = Recorder()
        assertTrue(fetchImportRates(setOf("USD", "JPY"), "EUR", oldest, recorder.history).isEmpty())
        assertEquals(listOf(setOf("USD", "JPY", "EUR") to oldest), recorder.calls)
    }

    @Test
    fun aWorkbookWithDollarsAsMainCurrencyAsksForEuroAndDollars() = runTest {
        val recorder = Recorder()
        // The workbook is in euro: its only foreign code is EUR, and the main currency is added to the request.
        assertTrue(fetchImportRates(setOf("EUR") - "USD", "USD", oldest, recorder.history).isEmpty())
        assertEquals(listOf(setOf("EUR", "USD") to oldest), recorder.calls)
    }

    @Test
    fun aWorkbookWithEuroAsMainCurrencyAsksNothing() = runTest {
        val recorder = Recorder()
        assertTrue(fetchImportRates(setOf("EUR") - "EUR", "EUR", oldest, recorder.history).isEmpty())
        assertTrue(recorder.calls.isEmpty())
    }

    @Test
    fun failedCodesAreReturned() = runTest {
        val recorder = Recorder(failing = setOf("USD"))
        assertEquals(setOf("USD"), fetchImportRates(setOf("USD", "JPY"), "EUR", oldest, recorder.history))
    }
}
