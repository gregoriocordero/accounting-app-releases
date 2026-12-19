package app.accounting.ui

import app.accounting.data.CategoryEntity
import app.accounting.importer.CashewRow
import app.accounting.model.CategoryKind
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

/** Synthetic data only. */
class CashewImportLogicTest {
    private val day = LocalDate.of(2026, 3, 2)
    private val categories = listOf(
        CategoryEntity(id = 1, key = "GROCERIES", customName = null, kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 2, key = null, customName = "Pets", kind = CategoryKind.EXPENSE),
        CategoryEntity(id = 3, key = "SALARY", customName = null, kind = CategoryKind.INCOME),
    )
    /** Shown names: the default "Groceries" and "Salary"; a custom name is shown as itself. */
    private val shown: (CategoryEntity) -> String = { it.key?.let { k -> if (k == "GROCERIES") "Groceries" else "Salary" } ?: it.customName!! }

    private fun row(kind: TxKind, category: String?) = CashewRow(day, 100, kind, "synthetic", "Main Account", category, 2, "EUR")

    @Test
    fun shownNameOfADefaultCategoryBecomesItsKey() {
        val rows = listOf(
            row(TxKind.EXPENSE, " groceries "),
            row(TxKind.INCOME, "Groceries"),
            row(TxKind.EXPENSE, "Pets"),
            row(TxKind.TRANSFER, null),
            row(TxKind.EXPENSE, ""),
            row(TxKind.INCOME, "salary"),
        )
        assertEquals(
            listOf("GROCERIES", "Groceries", "Pets", null, "", "SALARY"),
            toAppCategories(rows, categories, shown).map { it.category },
        )
    }

    @Test
    fun newCategoryNamesAreTheNamesReplaceCashewWouldCreate() {
        val rows = listOf(
            row(TxKind.EXPENSE, "Gifts"),
            row(TxKind.EXPENSE, "gifts"),
            row(TxKind.EXPENSE, ""),
            row(TxKind.EXPENSE, "GROCERIES"),
            row(TxKind.EXPENSE, "Pets"),
            row(TxKind.INCOME, "Bonus"),
            row(TxKind.INCOME, "Pets"),
            row(TxKind.TRANSFER, null),
        )
        assertEquals(listOf("Gifts", "Bonus", "Pets"), newCategoryNames(rows, categories))
    }
}
