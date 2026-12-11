package app.accounting.importer

import app.accounting.model.OTHER_CATEGORY_KEY
import app.accounting.model.OTHER_INCOME_CATEGORY_KEY
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.model.TRANSFER_RULE_TARGET
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Synthetic workbooks only: descriptions, names and amounts are made up. */
class SpreadsheetImporterTest {

    // A row is a list where index 0 = column A; null = empty cell.
    private fun sheet(name: String, vararg rows: List<Any?>): Sheet = Sheet(
        name,
        rows.withIndex().associate { (ri, cells) ->
            (ri + 1) to cells.withIndex().filter { it.value != null }.associate { (ci, v) -> (ci + 1) to v!! }
        },
    )

    private fun workbook(vararg sheets: Sheet, date1904: Boolean = false) = Workbook(sheets.toList(), date1904)

    private fun serial(y: Int, m: Int, d: Int): Double =
        ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), LocalDate.of(y, m, d)).toDouble()

    private fun importSheets(vararg sheets: Sheet, rules: List<Rule> = emptyList(), incomeNames: Set<String> = emptySet()) =
        SpreadsheetImporter.import(workbook(*sheets), rules, incomeNames)

    // Layout 2020: B Conto Corrente, D Contanti, F Libretto Postale (each with description to the right).
    private val header2020 = listOf(null, "Conto Corrente", "Causale", "Contanti", "Causale", "Libretto Postale", "Causale")

    // Layout 2024: B Conto Corrente, D Contanti, F Conto Investimento, H Libretto Postale.
    private val header2024 = listOf(
        null, "Conto Corrente", "Causale", "Contanti", "Causale", "Conto Investimento", "Causale",
        "Libretto Postale", "Causale",
    )

    @Test
    fun `cells linked to a Titoli row are TRANSFER rows with that row, even when a rule matches`() {
        val rules = listOf(Rule("spesa alfa", "SYNTH FOOD"), Rule("vendita", "SYNTH FOOD"))
        val cells = listOf(serial(2020, 3, 1), -100.0, "spesa alfa", 40.0, "vendita", -2.0, "farmacia gamma")
        val linked = sheet("2020", header2020, cells)
            .copy(formulas = mapOf(2 to mapOf(2 to "-Titoli!E5", 4 to " = Titoli!\$D\$91 ")))
        val plain = sheet("2020", header2020, cells)

        val result = SpreadsheetImporter.import(workbook(linked), rules)
        val (purchase, sale, other) = result.expenses
        assertEquals(TxKind.TRANSFER, purchase.kind)
        assertEquals(5, purchase.titoliRow)
        assertEquals(-10_000L, purchase.amountCents)
        assertEquals(TxKind.TRANSFER, sale.kind)
        assertEquals(91, sale.titoliRow)
        assertEquals(4_000L, sale.amountCents)
        assertEquals(TxKind.EXPENSE, other.kind)
        assertEquals(null, other.titoliRow)

        // Only the kind changes: the balances match the same sheet without formulas.
        val withoutLinks = SpreadsheetImporter.import(workbook(plain), rules)
        assertEquals(withoutLinks.yearEndBalances, result.yearEndBalances)
        assertEquals(withoutLinks.summary.openingAdjustments, result.summary.openingAdjustments)
    }

    @Test
    fun `card cash withdrawal is a card EXPENSE in Other, not a TRANSFER`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 4, 1), -50.0, "prelievo carta di credito")))
        val row = result.expenses.single()
        assertEquals(TxKind.EXPENSE, row.kind)
        assertEquals(PaymentMethod.CREDIT_CARD, row.method)
        assertEquals(OTHER_CATEGORY_KEY, row.categoryTarget)
        assertEquals(5000L, row.amountCents)
    }

    @Test
    fun `card cash withdrawal takes its category from a rule`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 4, 1), -50.0, "prelievo carta di credito")),
            rules = listOf(Rule("prelievo", "SPORT")),
        )
        val row = result.expenses.single()
        assertEquals(TxKind.EXPENSE, row.kind)
        assertEquals(PaymentMethod.CREDIT_CARD, row.method)
        assertEquals("SPORT", row.categoryTarget)
    }

    @Test
    fun `bank cash withdrawal without card marker stays a TRANSFER`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 4, 1), -50.0, "prelievo bancomat")))
        val row = result.expenses.single()
        assertEquals(TxKind.TRANSFER, row.kind)
        assertEquals(PaymentMethod.DIRECT, row.method)
    }

    @Test
    fun `card row linked to a Titoli row stays a TRANSFER`() {
        val linked = sheet("2021", header2020, listOf(serial(2021, 4, 1), -50.0, "titoli carta di credito"))
            .copy(formulas = mapOf(2 to mapOf(2 to "-Titoli!E7")))
        val row = SpreadsheetImporter.import(workbook(linked), emptyList()).expenses.single()
        assertEquals(TxKind.TRANSFER, row.kind)
        assertEquals(PaymentMethod.CREDIT_CARD, row.method)
        assertEquals(7, row.titoliRow)
    }

    @Test
    fun `2020 layout imports bank cash and postal as DIRECT expenses`() {
        val result = importSheets(
            sheet("2020", header2020, listOf(serial(2020, 3, 1), -10.0, "spesa alfa", -5.0, "bar beta", -2.0, "farmacia gamma")),
        )
        assertEquals(3, result.expenses.size)
        val (bank, cash, postal) = result.expenses
        assertEquals(Store.BANK, bank.store)
        assertEquals(Store.CASH, cash.store)
        assertEquals(Store.POSTAL, postal.store)
        assertEquals(listOf(PaymentMethod.DIRECT, PaymentMethod.DIRECT, PaymentMethod.DIRECT), result.expenses.map { it.method })
        assertEquals(listOf("2020!B2", "2020!D2", "2020!F2"), result.expenses.map { it.sourceRef })
        assertEquals(LocalDate.of(2020, 3, 1), bank.date)
        assertEquals(1000L, bank.amountCents)
        assertEquals(TxKind.EXPENSE, bank.kind)
        assertEquals("spesa alfa", bank.description)
    }

    @Test
    fun `2024 layout maps Conto Investimento to BANK and keeps its investment rows as TRANSFER`() {
        val result = importSheets(
            sheet(
                "2024",
                header2024,
                listOf(serial(2024, 1, 5), -20.0, "spesa market", -3.0, "caffe", -100.0, "acquisto ETF", -7.0, "bollo"),
                listOf(serial(2024, 1, 6), null, null, null, null, -30.0, "spesa libreria"),
            ),
        )
        assertEquals(5, result.expenses.size)
        val etf = result.expenses.single { it.sourceRef == "2024!F2" }
        assertEquals(Store.BANK, etf.store)
        assertEquals(TxKind.TRANSFER, etf.kind)
        assertEquals(-10000L, etf.amountCents)
        assertEquals(null, etf.categoryTarget)
        val lib = result.expenses.single { it.sourceRef == "2024!F3" }
        assertEquals(TxKind.EXPENSE, lib.kind)
        assertEquals(LocalDate.of(2024, 1, 6), lib.date)
        assertEquals(1, result.summary.countsByKind[TxKind.TRANSFER])
    }

    @Test
    fun `columns are found by header at any position`() {
        val header = List(9) { null } + listOf("Contanti", "Causale")
        val result = importSheets(sheet("2021", header, List(9) { if (it == 0) serial(2021, 2, 2) else null } + listOf(-4.0, "bar gamma")))
        assertEquals(1, result.expenses.size)
        assertEquals("2021!J2", result.expenses[0].sourceRef)
    }

    @Test
    fun `non-year sheets are ignored`() {
        val result = importSheets(
            sheet("Totale", header2020, listOf(serial(2020, 1, 1), -10.0, "spesa alfa")),
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -1.0, "spesa beta")),
            sheet("20211", header2020, listOf(serial(2021, 1, 1), -2.0, "spesa gamma")),
        )
        assertEquals(listOf("spesa beta"), result.expenses.map { it.description })
    }

    @Test
    fun `Totali row is not a transaction and is read as totals`() {
        val result = importSheets(
            sheet("2021", header2020, listOf("Totali", -100.0, "somma", -50.0, "somma", -20.0, "somma")),
        )
        assertEquals(0, result.summary.imported)
        assertEquals(emptyMap<SkipReason, Int>(), result.summary.skipped)
        assertEquals(emptyList<String>(), result.summary.dateFixes)
        assertEquals(mapOf(Store.BANK to -10000L, Store.CASH to -5000L, Store.POSTAL to -2000L), result.totalsRow[2021])
    }

    @Test
    fun `string amount is INVALID_AMOUNT`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 1, 1), "-10", "spesa alfa")))
        assertEquals(mapOf(SkipReason.INVALID_AMOUNT to 1), result.summary.skipped)
        assertEquals(0, result.summary.imported)
    }

    @Test
    fun `zero amounts are not imported and are counted as ZERO_AMOUNT`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), 0.0, "spesa alfa", -5.0, "bar beta", 0.0, "rimborso zero")),
        )
        assertEquals(listOf("bar beta"), result.expenses.map { it.description })
        assertEquals(mapOf(SkipReason.ZERO_AMOUNT to 2), result.summary.skipped)
        assertEquals(1, result.summary.imported)
    }

    @Test
    fun `transfer rows are kept as TRANSFER and a withdrawal fee is an expense`() {
        val result = importSheets(
            sheet(
                "2021",
                header2020,
                listOf(serial(2021, 1, 1), -100.0, "trasferimento a conto Alfa", -1.0, "commissione prelievo"),
                listOf(serial(2021, 1, 2), -50.0, "prelievo bancomat"),
            ),
        )
        assertEquals(listOf("commissione prelievo"), result.expenses.filter { it.kind == TxKind.EXPENSE }.map { it.description })
        assertEquals(2, result.summary.countsByKind[TxKind.TRANSFER])
    }

    @Test
    fun `whole-word matching for PAC and investments`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -10.0, "pacco amazon", -20.0, "PAC mensile", -30.0, "titoli di stato")),
        )
        assertEquals(listOf("pacco amazon"), result.expenses.filter { it.kind == TxKind.EXPENSE }.map { it.description })
        assertEquals(2, result.summary.countsByKind[TxKind.TRANSFER])
    }

    @Test
    fun `loan repayments are TRANSFER but donations and bookings are expenses`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -10.0, "restituzione prestito", -20.0, "donazioni", -30.0, "prenotazioni hotel")),
        )
        assertEquals(listOf("donazioni", "prenotazioni hotel"), result.expenses.filter { it.kind == TxKind.EXPENSE }.map { it.description })
        assertEquals(1, result.summary.countsByKind[TxKind.TRANSFER])
    }

    @Test
    fun `transfer-like rows are TRANSFER with signed amounts on both signs`() {
        val result = importSheets(
            sheet(
                "2021",
                header2020,
                listOf(serial(2021, 1, 1), 100.0, "giroconto da alfa", -20.0, "PAC mensile", 10.0, "restituzione prestito"),
            ),
        )
        assertEquals(listOf(TxKind.TRANSFER, TxKind.TRANSFER, TxKind.TRANSFER), result.expenses.map { it.kind })
        assertEquals(listOf(10000L, -2000L, 1000L), result.expenses.map { it.amountCents })
        assertEquals(listOf(null, null, null), result.expenses.map { it.categoryTarget })
    }

    @Test
    fun `bollo in a closing description is an expense, not a transfer`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 1, 1), -15.0, "bollo chiusura conto")))
        assertEquals(TxKind.EXPENSE, result.expenses[0].kind)
        assertEquals(1500L, result.expenses[0].amountCents)
        assertEquals(OTHER_CATEGORY_KEY, result.expenses[0].categoryTarget)
    }

    @Test
    fun `TRANSFER rule target makes matching rows transfers`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -40.0, "pagamento verso alfa", 40.0, "ritorno verso alfa")),
            rules = listOf(Rule("verso alfa", TRANSFER_RULE_TARGET)),
        )
        assertEquals(listOf(TxKind.TRANSFER, TxKind.TRANSFER), result.expenses.map { it.kind })
        assertEquals(listOf(-4000L, 4000L), result.expenses.map { it.amountCents })
        assertEquals(listOf(null, null), result.expenses.map { it.categoryTarget })
    }

    @Test
    fun `credit card markers are stripped and set CREDIT_CARD on BANK`() {
        val result = importSheets(
            sheet(
                "2024",
                header2024,
                listOf(serial(2024, 2, 1), -10.0, "spesa carta di credito bar"),
                listOf(serial(2024, 2, 2), -11.0, "carda di credito"),
                listOf(serial(2024, 2, 3), -12.0, "carta di credit9 libri"),
            ),
        )
        assertEquals(listOf(PaymentMethod.CREDIT_CARD, PaymentMethod.CREDIT_CARD, PaymentMethod.CREDIT_CARD),
            result.expenses.map { it.method })
        assertEquals(listOf("spesa bar", "", "libri"), result.expenses.map { it.description })
    }

    @Test
    fun `Amex row is CORPORATE_CARD and keeps its description`() {
        val result = importSheets(sheet("2025", header2024, listOf(serial(2025, 4, 1), -99.0, "addebito carta Amex aziendale")))
        assertEquals(PaymentMethod.CORPORATE_CARD, result.expenses[0].method)
        assertEquals("addebito carta Amex aziendale", result.expenses[0].description)
    }

    @Test
    fun `card marker in a Contanti column is DIRECT`() {
        val result = importSheets(sheet("2024", header2024, listOf(serial(2024, 1, 1), null, null, -8.0, "pagamento carta di credito")))
        assertEquals(PaymentMethod.DIRECT, result.expenses[0].method)
        assertEquals(Store.CASH, result.expenses[0].store)
        assertEquals("pagamento carta di credito", result.expenses[0].description)
    }

    @Test
    fun `year mismatch is fixed to the sheet year and listed`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2020, 6, 15), -10.0, "spesa alfa")))
        assertEquals(LocalDate.of(2021, 6, 15), result.expenses[0].date)
        assertEquals(listOf("2021!A2"), result.summary.dateFixes)
    }

    @Test
    fun `empty date takes the previous row date and is listed`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 2, 10), -10.0, "spesa alfa"), listOf(null, -20.0, "spesa beta")),
        )
        assertEquals(LocalDate.of(2021, 2, 10), result.expenses[1].date)
        assertEquals(listOf("2021!A3"), result.summary.dateFixes)
    }

    @Test
    fun `empty date in the first data row uses Jan 1 of the sheet year`() {
        val result = importSheets(sheet("2021", header2020, listOf(null, -10.0, "spesa alfa")))
        assertEquals(LocalDate.of(2021, 1, 1), result.expenses[0].date)
        assertEquals(listOf("2021!A2"), result.summary.dateFixes)
    }

    @Test
    fun `date fixes follow sheet and row order and rows without amounts are not fixed`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2019, 1, 1)), listOf(serial(2019, 3, 3), -1.0, "spesa alfa")),
            sheet("2022", header2020, listOf(null, -2.0, "spesa beta")),
        )
        assertEquals(listOf("2021!A3", "2022!A2"), result.summary.dateFixes)
    }

    @Test
    fun `rounding is half up on cents and keeps the sign`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 1, 1), -12.345, "spesa alfa", -0.1, "spesa beta")))
        assertEquals(listOf(1235L, 10L), result.expenses.map { it.amountCents })
    }

    @Test
    fun `sub-cent cells round cumulatively so the store matches its totals row`() {
        val result = importSheets(
            sheet(
                "2021", header2020,
                listOf(serial(2021, 1, 1), 0.335, "entrata alfa"),
                listOf(serial(2021, 1, 2), 0.335, "entrata beta"),
                listOf(serial(2021, 1, 3), 0.33, "entrata gamma"),
                listOf("Totali", 1.0),
            ),
        )
        assertEquals(listOf(34L, 33L, 33L), result.expenses.map { it.amountCents })
        assertEquals(100L, result.yearEndBalances.getValue(2021).getValue(Store.BANK))
        assertEquals(100L, result.totalsRow.getValue(2021).getValue(Store.BANK))
    }

    @Test
    fun `a sub-cent cell that rounds to zero gives no row but still counts in the running sum`() {
        val result = importSheets(
            sheet(
                "2021", header2020,
                listOf(serial(2021, 1, 1), 0.004, "entrata alfa"),
                listOf(serial(2021, 1, 2), 0.996, "entrata beta"),
            ),
        )
        assertEquals(listOf(100L), result.expenses.map { it.amountCents })
        assertEquals(emptyMap<SkipReason, Int>(), result.summary.skipped)
        assertEquals(100L, result.yearEndBalances.getValue(2021).getValue(Store.BANK))
    }

    @Test
    fun `longest matching rule wins`() {
        val rules = listOf(Rule("bar", "DINING"), Rule("bar beta", "NIGHTS"))
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 1, 1), -1.0, "Bar Beta centrale")), rules = rules)
        assertEquals("NIGHTS", result.expenses[0].categoryTarget)
    }

    @Test
    fun `tie in pattern length goes to the earliest rule`() {
        val rules = listOf(Rule("abc", "FIRST"), Rule("xyz", "SECOND"))
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 1, 1), -1.0, "ABC xyz")), rules = rules)
        assertEquals("FIRST", result.expenses[0].categoryTarget)
    }

    @Test
    fun `no match gives OTHER and counts unmatched`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -1.0, "spesa alfa")),
            rules = listOf(Rule("bar", "DINING")),
        )
        assertEquals(OTHER_CATEGORY_KEY, result.expenses[0].categoryTarget)
        assertEquals(1, result.summary.unmatched)
    }

    @Test
    fun `blank description gives OTHER and counts unmatched`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -1.0)),
            rules = listOf(Rule("a", "DINING")),
        )
        assertEquals(OTHER_CATEGORY_KEY, result.expenses[0].categoryTarget)
        assertEquals("", result.expenses[0].description)
        assertEquals(1, result.summary.unmatched)
    }

    @Test
    fun `source ref uses two-letter column names`() {
        val header = List(26) { null } + listOf("Contanti", "Causale")
        val row = listOf(serial(2021, 1, 1)) + List(25) { null } + listOf(-5.0, "bar")
        val result = importSheets(sheet("2021", header, row))
        assertEquals("2021!AA2", result.expenses[0].sourceRef)
    }

    // ---- Income, refunds and sign-aware rules ----

    @Test
    fun `positive row matching an income rule is INCOME`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), 1000.0, "stipendio alfa")),
            rules = listOf(Rule("stipendio", "SALARY")),
        )
        assertEquals(TxKind.INCOME, result.expenses[0].kind)
        assertEquals("SALARY", result.expenses[0].categoryTarget)
        assertEquals(100000L, result.expenses[0].amountCents)
    }

    @Test
    fun `positive row without rule is OTHER_INCOME and counts unmatched`() {
        val result = importSheets(sheet("2021", header2020, listOf(serial(2021, 1, 1), 20.0, "regalo beta")))
        assertEquals(TxKind.INCOME, result.expenses[0].kind)
        assertEquals(OTHER_INCOME_CATEGORY_KEY, result.expenses[0].categoryTarget)
        assertEquals(2000L, result.expenses[0].amountCents)
        assertEquals(1, result.summary.unmatched)
    }

    @Test
    fun `refund keywords on positive rows are EXPENSE refunds in OTHER`() {
        val result = importSheets(
            sheet(
                "2021",
                header2020,
                listOf(serial(2021, 1, 1), 5.0, "rimborso alfa", 6.0, "reso gamma", 7.0, "storno delta"),
            ),
        )
        assertEquals(listOf(TxKind.EXPENSE, TxKind.EXPENSE, TxKind.EXPENSE), result.expenses.map { it.kind })
        assertEquals(listOf(-500L, -600L, -700L), result.expenses.map { it.amountCents })
        assertEquals(listOf(OTHER_CATEGORY_KEY, OTHER_CATEGORY_KEY, OTHER_CATEGORY_KEY), result.expenses.map { it.categoryTarget })
        assertEquals(3, result.summary.refunds)
    }

    @Test
    fun `positive row matching only an expense rule is a refund in that category`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), 5.0, "bar beta")),
            rules = listOf(Rule("bar", "DINING")),
        )
        assertEquals(TxKind.EXPENSE, result.expenses[0].kind)
        assertEquals("DINING", result.expenses[0].categoryTarget)
        assertEquals(-500L, result.expenses[0].amountCents)
    }

    @Test
    fun `card refund keeps CREDIT_CARD and is a refund`() {
        val result = importSheets(
            sheet("2024", header2024, listOf(serial(2024, 2, 1), 7.0, "rimborso carta di credito")),
        )
        assertEquals(PaymentMethod.CREDIT_CARD, result.expenses[0].method)
        assertEquals(TxKind.EXPENSE, result.expenses[0].kind)
        assertEquals(-700L, result.expenses[0].amountCents)
        assertEquals(OTHER_CATEGORY_KEY, result.expenses[0].categoryTarget)
    }

    @Test
    fun `amex refund is CORPORATE_CARD refund`() {
        val result = importSheets(sheet("2025", header2024, listOf(serial(2025, 4, 1), 30.0, "rimborso amex")))
        assertEquals(PaymentMethod.CORPORATE_CARD, result.expenses[0].method)
        assertEquals(TxKind.EXPENSE, result.expenses[0].kind)
        assertEquals(-3000L, result.expenses[0].amountCents)
    }

    @Test
    fun `gift rule is sign-aware - expense for purchases, income for gifts received`() {
        // Synthetic pair: "regalo" buys (expense) vs "regalo nonna" gifts received (income).
        val rules = listOf(Rule("regalo", "GIFTS"), Rule("regalo nonna", "GIFTS_RECEIVED"))
        val result = importSheets(
            sheet(
                "2021",
                header2020,
                listOf(serial(2021, 1, 1), -10.0, "regalo amico"),
                listOf(serial(2021, 1, 2), 50.0, "regalo nonna"),
                listOf(serial(2021, 1, 3), 8.0, "regalo amico"),
            ),
            rules = rules,
        )
        assertEquals(TxKind.EXPENSE, result.expenses[0].kind)
        assertEquals("GIFTS", result.expenses[0].categoryTarget)
        assertEquals(TxKind.INCOME, result.expenses[1].kind)
        assertEquals("GIFTS_RECEIVED", result.expenses[1].categoryTarget)
        // A positive row that matches only an expense rule is a refund in that category.
        assertEquals(TxKind.EXPENSE, result.expenses[2].kind)
        assertEquals("GIFTS", result.expenses[2].categoryTarget)
        assertEquals(-800L, result.expenses[2].amountCents)
    }

    @Test
    fun `income rule never applies to a negative row`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -30.0, "stipendio alfa")),
            rules = listOf(Rule("stipendio", "SALARY")),
        )
        assertEquals(TxKind.EXPENSE, result.expenses[0].kind)
        assertEquals(OTHER_CATEGORY_KEY, result.expenses[0].categoryTarget)
        assertEquals(3000L, result.expenses[0].amountCents)
        assertEquals(1, result.summary.unmatched)
    }

    @Test
    fun `custom income name makes its rule an income rule`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), 40.0, "lezioni private")),
            rules = listOf(Rule("lezioni", "Lezioni"), Rule("lezioni private", "Lezioni")),
            incomeNames = setOf("lezioni"),
        )
        assertEquals(TxKind.INCOME, result.expenses[0].kind)
        assertEquals("Lezioni", result.expenses[0].categoryTarget)
    }

    @Test
    fun `summary counts kinds and only reasons that occurred`() {
        val result = importSheets(
            sheet("2021", header2020, listOf(serial(2021, 1, 1), -10.0, "spesa alfa", 5.0, "rimborso", -3.0, "prestito amico")),
        )
        assertEquals(3, result.summary.imported)
        assertEquals(2, result.summary.countsByKind[TxKind.EXPENSE])
        assertEquals(1, result.summary.countsByKind[TxKind.TRANSFER])
        assertEquals(0, result.summary.countsByKind[TxKind.INCOME])
        assertEquals(1, result.summary.refunds)
        assertEquals(emptyMap<SkipReason, Int>(), result.summary.skipped)
        assertEquals(2, result.summary.unmatched)
    }

    // ---- Opening balances and reconciliation ----

    private val reconSheets = arrayOf(
        // 2021: opening 1000 / 200 / 300, one expense of 100 on BANK, totals 900 / 200 / 300.
        sheet(
            "2021", header2020,
            listOf(serial(2021, 1, 1), 1000.0, "Saldo iniziale", 200.0, "Saldo iniziale", 300.0, "Saldo iniziale"),
            listOf(serial(2021, 2, 1), -100.0, "spesa alfa"),
            listOf("Totali", 900.0, "somma", 200.0, "somma", 300.0, "somma"),
        ),
        // 2022: BANK opening 900 matches; CASH 200 matches; POSTAL opening 350 differs from 300 by 50.
        // One expense of 50 on BANK, totals 850 / 200 / 350.
        sheet(
            "2022", header2020,
            listOf(serial(2022, 1, 1), 900.0, "Saldo iniziale", 200.0, "Saldo iniziale", 350.0, "Saldo iniziale"),
            listOf(serial(2022, 2, 1), -50.0, "spesa beta"),
            listOf("Totali", 850.0, "somma", 200.0, "somma", 350.0, "somma"),
        ),
    )

    @Test
    fun `first year seeds the balances and later years only adjust what differs`() {
        val result = importSheets(*reconSheets)
        assertEquals(
            listOf(
                OpeningAdjustment(2021, Store.BANK, 100000L),
                OpeningAdjustment(2021, Store.CASH, 20000L),
                OpeningAdjustment(2021, Store.POSTAL, 30000L),
                OpeningAdjustment(2022, Store.POSTAL, 5000L),
            ),
            result.summary.openingAdjustments,
        )
        assertEquals(4, result.summary.countsByKind[TxKind.OPENING])
        val openings = result.expenses.filter { it.kind == TxKind.OPENING }
        assertEquals(listOf("2021!opening:BANK", "2021!opening:CASH", "2021!opening:POSTAL", "2022!opening:POSTAL"), openings.map { it.sourceRef })
        assertEquals(LocalDate.of(2022, 1, 1), openings.last().date)
        assertEquals(listOf(null, null, null, null), openings.map { it.categoryTarget })
    }

    @Test
    fun `year-end running balances equal the totals rows on a consistent workbook`() {
        val result = importSheets(*reconSheets)
        assertEquals(result.totalsRow, result.yearEndBalances.filterKeys { it in result.totalsRow.keys })
        assertEquals(
            mapOf(Store.BANK to 90000L, Store.CASH to 20000L, Store.POSTAL to 30000L),
            result.yearEndBalances[2021],
        )
        assertEquals(
            mapOf(Store.BANK to 85000L, Store.CASH to 20000L, Store.POSTAL to 35000L),
            result.yearEndBalances[2022],
        )
    }
}
