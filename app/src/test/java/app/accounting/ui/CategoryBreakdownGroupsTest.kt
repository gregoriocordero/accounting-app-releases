package app.accounting.ui

import app.accounting.data.CategoryEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class CategoryBreakdownGroupsTest {
    private fun rows(n: Int) = (1..n).map { CategoryEntity(id = it.toLong(), key = null, customName = "C$it") to 100L }

    @Test
    fun fiveOrFewerCategoriesEachHaveTheirOwnRow() {
        val groups = legendGroups(rows(5))
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), groups.map { g -> g.single().id })
    }

    @Test
    fun moreCategoriesGroupTheRestIntoTheLastRow() {
        val groups = legendGroups(rows(7))
        assertEquals(6, groups.size)
        assertEquals(listOf(1L, 2L, 3L, 4L, 5L), groups.take(5).map { g -> g.single().id })
        assertEquals(listOf(6L, 7L), groups.last().map { it.id })
    }
}
