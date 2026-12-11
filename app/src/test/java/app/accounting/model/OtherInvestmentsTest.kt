package app.accounting.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class OtherInvestmentsTest {

    @Test
    fun `each investment word gives its kind, ignoring case`() {
        assertEquals(OtherInvestmentKind.PENSION_FUND, otherInvestmentKind("versamento fondo pensione"))
        assertEquals(OtherInvestmentKind.PENSION_FUND, otherInvestmentKind("FONDO PENSIONE"))
        assertEquals(OtherInvestmentKind.CRYPTO, otherInvestmentKind("acquisto kraken"))
        assertEquals(OtherInvestmentKind.CRYPTO, otherInvestmentKind("Kraken"))
        assertEquals(OtherInvestmentKind.OTHER_SECURITIES, otherInvestmentKind("vendita azioni"))
        assertEquals(OtherInvestmentKind.OTHER_SECURITIES, otherInvestmentKind("titoli banca"))
        assertEquals(OtherInvestmentKind.OTHER_SECURITIES, otherInvestmentKind("ETF mondo"))
        assertEquals(OtherInvestmentKind.OTHER_SECURITIES, otherInvestmentKind("compravendita"))
        assertEquals(OtherInvestmentKind.OTHER_SECURITIES, otherInvestmentKind("PAC mensile"))
    }

    @Test
    fun `words must be whole words`() {
        assertNull(otherInvestmentKind("spacchetto"))
        assertNull(otherInvestmentKind("etfs"))
        assertNull(otherInvestmentKind("fondo  pensione"))
    }

    @Test
    fun `unrelated text gives no kind`() {
        assertNull(otherInvestmentKind("stipendio"))
        assertNull(otherInvestmentKind(""))
        assertNull(otherInvestmentKind("bolletta luce"))
    }

    @Test
    fun `pension fund word wins over securities word`() {
        assertEquals(OtherInvestmentKind.PENSION_FUND, otherInvestmentKind("fondo pensione azioni"))
    }

    @Test
    fun `totals split paid in and taken out per kind`() {
        val totals = otherInvestmentTotals(
            listOf(
                "versamento fondo pensione" to -10_000L,
                "versamento fondo pensione" to -10_000L,
                "acquisto kraken" to -5_000L,
                "vendita azioni" to 30_000L,
                "stipendio" to 99_999L,
            ),
        )
        assertEquals(
            listOf(
                OtherInvestmentTotal(OtherInvestmentKind.PENSION_FUND, paidInCents = 20_000L, takenOutCents = 0L),
                OtherInvestmentTotal(OtherInvestmentKind.CRYPTO, paidInCents = 5_000L, takenOutCents = 0L),
                OtherInvestmentTotal(OtherInvestmentKind.OTHER_SECURITIES, paidInCents = 0L, takenOutCents = 30_000L),
            ),
            totals,
        )
        assertEquals(20_000L, totals[0].netCents)
        assertEquals(5_000L, totals[1].netCents)
        assertEquals(-30_000L, totals[2].netCents)
    }

    @Test
    fun `kinds without rows are left out`() {
        val totals = otherInvestmentTotals(listOf("acquisto kraken" to -100L, "bolletta" to -5L))
        assertEquals(listOf(OtherInvestmentKind.CRYPTO), totals.map { it.kind })
        assertEquals(emptyList<OtherInvestmentTotal>(), otherInvestmentTotals(emptyList()))
    }
}
