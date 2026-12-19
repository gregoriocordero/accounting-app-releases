package app.accounting.importer

import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

/** Synthetic data only: every account, title and note is invented. */
class CashewCsvTest {
    private val header =
        "account,amount,currency,title,note,date,income,type,category name,subcategory name,color,icon,emoji,budget,objective"

    private fun csv(vararg lines: String) = (listOf(header) + lines).joinToString("\r\n")

    private val fixture = csv(
        "Main Account,-12.5,EUR,Lunch,,2026-03-02 13:05:00.000,false,null,Food,Restaurants,0xff607d8b,cutlery.png,,,",
        "Main Account,-7.0,EUR,\"Coffee, \"\"big\"\" size\",,2026-03-03 08:30:00.000,false,null,Food,,0xff607d8b,cutlery.png,,,",
        "Main Account,4.0,EUR,Money back,,2026-03-03 09:30:00.000,true,null,Food,,0xff607d8b,cutlery.png,,,",
        "Main Account,1500.0,EUR,Salary,,2026-03-01 09:00:00.000,true,null,Work,,0xff4caf50,work.png,,,",
        "Main Account,-200.0,EUR,Main Account Transfer Out,\"Transferred Balance\nMain Account → Savings\",2026-03-04 10:00:30.000,false,null,Balance Correction,,0xff607d8b,charts.png,,,",
        "Savings,200.0,EUR,Savings Transfer In,\"Transferred Balance\nMain Account → Savings\",2026-03-04 10:00:31.000,true,null,Balance Correction,,0xff607d8b,charts.png,,,",
        "Travel Card,-42.75,zzz,Hotel,,2026-03-06 19:45:00.000,false,null,Travel,,0xff9c27b0,hotel.png,,,",
        "Main Account,900.0,EUR,Loan from a friend,,2026-03-07 12:00:00.000,true,TransactionSpecialType.debt,Loans,,0xff795548,,,,",
    )

    private fun row(line: String) = csv(line).let { CashewCsv.parse(it).rows.single() }

    @Test
    fun fixtureParsesEveryField() {
        val file = CashewCsv.parse(fixture)
        assertEquals(
            listOf(
                CashewRow(LocalDate.of(2026, 3, 2), 1250, TxKind.EXPENSE, "Lunch · Restaurants", "Main Account", "Food", 2, "EUR"),
                CashewRow(LocalDate.of(2026, 3, 3), 700, TxKind.EXPENSE, "Coffee, \"big\" size", "Main Account", "Food", 3, "EUR"),
                CashewRow(LocalDate.of(2026, 3, 3), -400, TxKind.EXPENSE, "Money back", "Main Account", "Food", 4, "EUR"),
                CashewRow(LocalDate.of(2026, 3, 1), 150000, TxKind.INCOME, "Salary", "Main Account", "Work", 5, "EUR"),
                CashewRow(
                    LocalDate.of(2026, 3, 4), -20000, TxKind.TRANSFER,
                    "Main Account Transfer Out · Transferred Balance Main Account → Savings", "Main Account", null, 6, "EUR",
                ),
                CashewRow(
                    LocalDate.of(2026, 3, 4), 20000, TxKind.TRANSFER,
                    "Savings Transfer In · Transferred Balance Main Account → Savings", "Savings", null, 7, "EUR",
                ),
                CashewRow(LocalDate.of(2026, 3, 7), 90000, TxKind.TRANSFER, "Loan from a friend", "Main Account", null, 9, "EUR"),
            ),
            file.rows,
        )
        assertEquals(listOf("Main Account", "Savings"), file.accounts)
        assertEquals(emptyMap<SkipReason, Int>(), file.skipped)
        assertEquals(0, file.badDates)
        assertEquals(mapOf("ZZZ" to 1), file.otherCurrencies)
    }

    @Test
    fun rowsInOtherCurrencyCodesKeepTheirCodeAndUnknownCodesAreListed() {
        val file = CashewCsv.parse(
            csv(
                "Main Account,-10.0,usd,Dinner,,2026-03-04 19:00:00.000,false,null,Food,,0x,cutlery.png,,,",
                "Main Account,-1500.0,JPY,Sushi,,2026-03-05 19:00:00.000,false,null,Food,,0x,cutlery.png,,,",
                "Main Account,-0.5,zzz,Coin,,2026-03-06 19:00:00.000,false,null,Food,,0x,cutlery.png,,,",
            ),
        )
        assertEquals(listOf("USD", "JPY"), file.rows.map { it.currency })
        assertEquals(mapOf("ZZZ" to 1), file.otherCurrencies)
    }

    @Test
    fun renamedBalanceCategoryIsFoundByIconAndSeconds() {
        val file = CashewCsv.parse(
            csv(
                "Main Account,-50.0,EUR,Move,,2026-03-05 09:00:30.000,false,null,Moved money,,0x,charts.png,,,",
                "Savings,50.0,EUR,Move,,2026-03-05 09:00:31.000,true,null,Moved money,,0x,charts.png,,,",
            ),
        )
        assertEquals(listOf(TxKind.TRANSFER, TxKind.TRANSFER), file.rows.map { it.kind })
        assertEquals(listOf(null, null), file.rows.map { it.category })
    }

    @Test
    fun italianBalanceCategoryNameIsBalance() {
        val rows = CashewCsv.parse(
            csv("Main Account,-50.0,EUR,Giro,,2026-03-05 09:00:00.000,false,null,Correzione saldo,,0x,cutlery.png,,,"),
        ).rows
        assertEquals(TxKind.TRANSFER, rows.single().kind)
    }

    @Test
    fun chartsIconWithOtherSecondsIsNotBalance() {
        val rows = CashewCsv.parse(
            csv("Main Account,-30.0,EUR,Stats,,2026-03-05 09:00:00.000,false,null,Charts,,0x,charts.png,,,"),
        ).rows
        assertEquals(CashewRow(LocalDate.of(2026, 3, 5), 3000, TxKind.EXPENSE, "Stats", "Main Account", "Charts", 2, "EUR"), rows.single())
    }

    @Test
    fun columnsAreFoundByNameInAnyOrder() {
        val text = "date,AMOUNT,Currency, account ,category name,title\r\n2026-03-02 13:05:00.000,-12.5,eur,Main Account,Food,Lunch"
        assertEquals(
            CashewRow(LocalDate.of(2026, 3, 2), 1250, TxKind.EXPENSE, "Lunch", "Main Account", "Food", 2, "EUR"),
            CashewCsv.parse(text).rows.single(),
        )
    }

    @Test
    fun missingRequiredColumnIsNamed() {
        val text = "account,amount,date,category name\r\nMain Account,-1.0,2026-03-02 13:05:00.000,Food"
        val e = assertThrows(CashewFormatException::class.java) { CashewCsv.parse(text) }
        assertEquals(listOf("currency"), e.missing)
    }

    @Test
    fun byteOrderMarkIsIgnored() {
        assertEquals(7, CashewCsv.parse("\uFEFF" + fixture).rows.size)
    }

    @Test
    fun unreadableAmountIsSkipped() {
        val file = CashewCsv.parse(csv("Main Account,abc,EUR,Lunch,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,"))
        assertEquals(mapOf(SkipReason.INVALID_AMOUNT to 1), file.skipped)
        assertEquals(emptyList<CashewRow>(), file.rows)
    }

    @Test
    fun zeroAmountsAreSkipped() {
        val file = CashewCsv.parse(
            csv(
                "Main Account,0.0,EUR,Zero,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,",
                "Main Account,0.004,EUR,Tiny,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,",
            ),
        )
        assertEquals(mapOf(SkipReason.ZERO_AMOUNT to 2), file.skipped)
        assertEquals(emptyList<CashewRow>(), file.rows)
    }

    @Test
    fun badDateIsCounted() {
        val file = CashewCsv.parse(csv("Main Account,-1.0,EUR,Lunch,,2026-02-30 13:05:00.000,false,null,Food,,0x,,,,"))
        assertEquals(1, file.badDates)
        assertEquals(emptyList<CashewRow>(), file.rows)
    }

    @Test
    fun amountsRoundHalfUpToCents() {
        val file = CashewCsv.parse(
            csv(
                "Main Account,-12.345,EUR,A,,2026-03-02 13:05:00.000,false,null,Round,,0x,,,,",
                "Main Account,-12.299999999999999,EUR,B,,2026-03-02 13:05:00.000,false,null,Round,,0x,,,,",
            ),
        )
        assertEquals(listOf(1235L, 1230L), file.rows.map { it.amountCents })
    }

    @Test
    fun tieInACategoryGivesIncome() {
        val rows = CashewCsv.parse(
            csv(
                "Main Account,-5.0,EUR,Out,,2026-03-02 13:05:00.000,false,null,Tie,,0x,,,,",
                "Main Account,5.0,EUR,In,,2026-03-02 13:05:00.000,true,null,Tie,,0x,,,,",
            ),
        ).rows
        assertEquals(listOf(TxKind.EXPENSE, TxKind.INCOME), rows.map { it.kind })
        assertEquals(listOf(500L, 500L), rows.map { it.amountCents })
    }

    @Test
    fun blankRecordIsIgnoredButCountedInTheRowNumber() {
        val rows = CashewCsv.parse(
            csv("", "Main Account,-1.0,EUR,Lunch,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,"),
        ).rows
        assertEquals(3, rows.single().row)
    }

    @Test
    fun unclosedQuoteThrows() {
        assertThrows(IllegalArgumentException::class.java) {
            CashewCsv.parse(csv("Main Account,-1.0,EUR,\"Lunch,,2026-03-02 13:05:00.000,false,null,Food,,0x,,,,"))
        }
    }

    @Test
    fun headerOnlyFileGivesNoRows() {
        val file = CashewCsv.parse(header)
        assertTrue(file.rows.isEmpty())
        assertTrue(file.accounts.isEmpty())
    }

    @Test
    fun rowCategoryNameKeepsItsOwnTrimmedText() {
        assertEquals("Food", row("Main Account,-1.0,EUR,Lunch,,2026-03-02 13:05:00.000,false,null,  Food  ,,0x,,,,").category)
    }
}
