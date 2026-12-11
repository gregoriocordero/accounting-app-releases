package app.accounting.importer

import app.accounting.model.DEFAULT_CATEGORY_KEYS
import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS
import app.accounting.model.PaymentMethod
import app.accounting.model.TRANSFER_RULE_TARGET
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.temporal.ChronoUnit

/** Checks the shipped example rules file. Synthetic data only. */
class RulesExampleTest {

    private fun exampleFile(): File = listOf(
        File("../docs/examples/rules-example.csv"),
        File("docs/examples/rules-example.csv"),
    ).first { it.exists() }

    private fun sheet(name: String, vararg rows: List<Any?>): Sheet = Sheet(
        name,
        rows.withIndex().associate { (ri, cells) ->
            (ri + 1) to cells.withIndex().filter { it.value != null }.associate { (ci, v) -> (ci + 1) to v!! }
        },
    )

    private fun serial(y: Int, m: Int, d: Int): Double =
        ChronoUnit.DAYS.between(LocalDate.of(1899, 12, 30), LocalDate.of(y, m, d)).toDouble()

    @Test
    fun `example file has 37 valid rules with known targets and unique patterns`() {
        val rules = RulesCsv.parse(exampleFile().readText())
        assertEquals(37, rules.size)
        assertTrue(rules.none { it.pattern.equals("pattern", ignoreCase = true) })
        assertEquals(rules.size, rules.map { it.pattern.lowercase() }.toSet().size)
        val known = DEFAULT_CATEGORY_KEYS + DEFAULT_INCOME_CATEGORY_KEYS + TRANSFER_RULE_TARGET
        rules.forEach { assertTrue("unknown target ${it.target}", it.target in known) }
    }

    @Test
    fun `example rules classify synthetic rows`() {
        val header = listOf(null, "Conto Corrente", "Causale", "Contanti", "Causale")
        val rows = listOf(
            listOf(serial(2020, 3, 1), -50.0, "Spesa supermercato"),
            listOf(serial(2020, 3, 2), 2000.0, "Stipendio"),
            listOf(serial(2020, 3, 3), -100.0, "Giroconto"),
            listOf(serial(2020, 3, 4), 30.0, "Regalo ricevuto"),
            listOf(serial(2020, 3, 5), -20.0, "Regalo"),
        )
        val wb = Workbook(listOf(sheet("2020", header, *rows.toTypedArray())))
        val result = SpreadsheetImporter.import(wb, RulesCsv.parse(exampleFile().readText()))
        fun row(cents: Long) = result.expenses.single { it.amountCents == cents }

        row(5000L).let {
            assertEquals(TxKind.EXPENSE, it.kind)
            assertEquals("GROCERIES", it.categoryTarget)
            assertEquals(PaymentMethod.DIRECT, it.method)
        }
        row(200000L).let {
            assertEquals(TxKind.INCOME, it.kind)
            assertEquals("SALARY", it.categoryTarget)
        }
        assertEquals(TxKind.TRANSFER, row(-10000L).kind)
        row(3000L).let {
            assertEquals(TxKind.INCOME, it.kind)
            assertEquals("GIFTS_RECEIVED", it.categoryTarget)
        }
        row(2000L).let {
            assertEquals(TxKind.EXPENSE, it.kind)
            assertEquals("GIFTS", it.categoryTarget)
        }
    }
}
