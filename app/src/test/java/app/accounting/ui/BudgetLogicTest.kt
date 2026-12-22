package app.accounting.ui

import app.accounting.data.CategoryEntity
import app.accounting.data.CategoryTotal
import app.accounting.model.CategoryKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The budget amount rule and the Summary's budget rows, on synthetic values. */
class BudgetLogicTest {

    private fun category(id: Long, budget: Long?) =
        CategoryEntity(id = id, key = null, customName = "C$id", kind = CategoryKind.EXPENSE, budgetCents = budget)

    @Test
    fun validAmountsAreAccepted() {
        assertEquals(1250L, budgetInputCents("12,50"))
        assertEquals(1250L, budgetInputCents("12.50"))
        assertEquals(12000L, budgetInputCents("120"))
        assertEquals(123450L, budgetInputCents("1.234,50"))
        assertEquals(5L, budgetInputCents("0,05"))
    }

    @Test
    fun zeroNegativeAndGarbageAreRejected() {
        assertNull(budgetInputCents("0"))
        assertNull(budgetInputCents("0,00"))
        assertNull(budgetInputCents("-5"))
        assertNull(budgetInputCents(""))
        assertNull(budgetInputCents("abc"))
        assertNull(budgetInputCents("12,3456"))
        assertNull(budgetInputCents("12a"))
    }

    @Test
    fun usageSkipsCategoriesWithoutBudgetAndSortsByShareUsed() {
        val categories = listOf(
            category(1, 40_000),
            category(2, null),
            category(3, 10_000),
            category(4, 50_000),
        )
        val totals = listOf(CategoryTotal(1, 30_000), CategoryTotal(2, 99_999), CategoryTotal(3, 12_500))
        val usage = budgetUsageOf(totals, categories)
        // Category 3 is 125% used, category 1 is 75%, category 4 has no total: 0%.
        assertEquals(listOf(3L, 1L, 4L), usage.map { it.category.id })
        assertEquals(listOf(12_500L, 30_000L, 0L), usage.map { it.spentCents })
    }

    @Test
    fun yearUsageIsTwelveTimesTheMonthlyBudget() {
        val categories = listOf(category(1, 40_000), category(2, null), category(3, 10_000))
        val totals = listOf(CategoryTotal(1, 300_000), CategoryTotal(3, 125_000))
        val usage = budgetUsageOf(totals, categories, months = 12)
        // Category 3: 1250,00 of 1200,00 (104%) first; category 1: 3000,00 of 4800,00 (62.5%).
        assertEquals(listOf(3L, 1L), usage.map { it.category.id })
        assertEquals(listOf(125_000L, 300_000L), usage.map { it.spentCents })
        assertEquals(listOf(120_000L, 480_000L), usage.map { it.budgetCents })
    }

    @Test
    fun negativeTotalCountsAsZeroAndZeroBudgetIsSkipped() {
        val categories = listOf(category(1, 20_000), category(2, 0))
        val usage = budgetUsageOf(listOf(CategoryTotal(1, -5_000), CategoryTotal(2, 1_000)), categories)
        assertEquals(listOf(1L), usage.map { it.category.id })
        assertEquals(0L, usage.single().spentCents)
        assertEquals(20_000L, usage.single().budgetCents)
    }
}
