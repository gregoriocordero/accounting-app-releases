package app.accounting.ui

import app.accounting.data.ExpenseEntity
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ExpenseFormTest {
    private val day = LocalDate.of(2030, 1, 15)
    private val stored = ExpenseEntity(
        id = 42,
        date = LocalDate.of(2029, 5, 3),
        amountCents = 1000,
        description = "Synthetic old",
        categoryId = 7,
        store = Store.CASH,
        method = PaymentMethod.DIRECT,
        source = Source.IMPORT,
        sourceRef = "row-9",
    )

    @Test
    fun newExpenseIsManualWithoutSourceRef() {
        val e = buildExpense(null, TxKind.EXPENSE, "12,50", false, "  Synthetic item  ", 3, Store.BANK, PaymentMethod.CREDIT_CARD, day)
        assertEquals(
            ExpenseEntity(0, day, 1250, "Synthetic item", 3, Store.BANK, PaymentMethod.CREDIT_CARD, Source.MANUAL, null, TxKind.EXPENSE),
            e,
        )
    }

    @Test
    fun newIncomeIsPositiveAndKeepsCategory() {
        val e = buildExpense(null, TxKind.INCOME, "1.200,00", true, "Synthetic pay", 9, Store.POSTAL, PaymentMethod.CORPORATE_CARD, day)
        // The refund flag never applies to an income; method is forced DIRECT outside a bank expense.
        assertEquals(
            ExpenseEntity(0, day, 120000, "Synthetic pay", 9, Store.POSTAL, PaymentMethod.DIRECT, Source.MANUAL, null, TxKind.INCOME),
            e,
        )
    }

    @Test
    fun refundNegatesAnExpense() {
        val e = buildExpense(stored, TxKind.EXPENSE, "3", true, "x", 7, Store.CASH, PaymentMethod.DIRECT, day)
        assertEquals(-300L, e?.amountCents)
        assertEquals(TxKind.EXPENSE, e?.kind)
    }

    @Test
    fun expenseIsPositiveWithoutRefundAndNegativeWithIt() {
        assertEquals(300L, amountCentsFor(TxKind.EXPENSE, "3", false))
        assertEquals(-300L, amountCentsFor(TxKind.EXPENSE, "3", true))
        val saved = buildExpense(null, TxKind.EXPENSE, "5,00", true, "x", 3, Store.BANK, PaymentMethod.DIRECT, day)
        assertEquals(-500L, saved?.amountCents)
        assertEquals(TxKind.EXPENSE, saved?.kind)
    }

    @Test
    fun invalidAmountGivesNull() {
        assertNull(buildExpense(null, TxKind.EXPENSE, "abc", false, "x", 3, Store.BANK, PaymentMethod.DIRECT, day))
        assertNull(buildExpense(stored, TxKind.EXPENSE, "", false, "x", 3, Store.BANK, PaymentMethod.DIRECT, day))
        assertNull(buildExpense(null, TxKind.INCOME, "0", false, "x", 3, Store.BANK, PaymentMethod.DIRECT, day))
    }

    @Test
    fun missingCategoryGivesNullForCategoryKinds() {
        assertNull(buildExpense(null, TxKind.EXPENSE, "5", false, "x", null, Store.BANK, PaymentMethod.DIRECT, day))
        assertNull(buildExpense(null, TxKind.INCOME, "5", false, "x", null, Store.BANK, PaymentMethod.DIRECT, day))
    }

    @Test
    fun transferAndOpeningAreSignedWithoutCategory() {
        val out = buildExpense(stored.copy(kind = TxKind.TRANSFER, categoryId = null), TxKind.TRANSFER, "-250", false, "Synthetic move", 5, Store.BANK, PaymentMethod.CREDIT_CARD, day)
        assertEquals(-25000L, out?.amountCents)
        assertNull(out?.categoryId)
        assertEquals(PaymentMethod.DIRECT, out?.method)
        assertEquals(TxKind.TRANSFER, out?.kind)

        val opening = buildExpense(null, TxKind.OPENING, "1000", false, "", null, Store.CASH, PaymentMethod.DIRECT, day)
        assertEquals(100000L, opening?.amountCents)
        assertEquals(TxKind.OPENING, opening?.kind)
        assertNull(buildExpense(null, TxKind.OPENING, "0", false, "", null, Store.CASH, PaymentMethod.DIRECT, day))
    }

    @Test
    fun methodIsForcedDirectOutsideBank() {
        val cash = buildExpense(null, TxKind.EXPENSE, "5", false, "x", 3, Store.CASH, PaymentMethod.CORPORATE_CARD, day)
        assertEquals(PaymentMethod.DIRECT, cash?.method)
        val postal = buildExpense(null, TxKind.EXPENSE, "5", false, "x", 3, Store.POSTAL, PaymentMethod.CREDIT_CARD, day)
        assertEquals(PaymentMethod.DIRECT, postal?.method)
    }

    @Test
    fun existingExpenseKeepsIdSourceAndSourceRef() {
        val e = buildExpense(stored, TxKind.EXPENSE, "7.25", false, "  New text ", 8, Store.BANK, PaymentMethod.CORPORATE_CARD, day)
        assertEquals(
            ExpenseEntity(42, day, 725, "New text", 8, Store.BANK, PaymentMethod.CORPORATE_CARD, Source.IMPORT, "row-9", TxKind.EXPENSE),
            e,
        )
    }

    @Test
    fun parseSignedCentsReadsSignAndZero() {
        assertEquals(1250L, parseSignedCents("12.50"))
        assertEquals(-1250L, parseSignedCents("-12,50"))
        assertEquals(-1250L, parseSignedCents("−12.50"))
        assertEquals(0L, parseSignedCents(""))
        assertEquals(0L, parseSignedCents("0"))
        assertEquals(0L, parseSignedCents("0,00"))
        assertNull(parseSignedCents("-"))
        assertNull(parseSignedCents("--5"))
        assertNull(parseSignedCents("abc"))
    }

    @Test
    fun centsToInputTextIsParseable() {
        assertEquals("12.50", centsToInputText(1250))
        assertEquals("0.05", centsToInputText(5))
        assertEquals("-12.50", centsToInputText(-1250))
        assertEquals(1250L, parseAmountToCents(centsToInputText(1250)))
        assertEquals(123456L, parseAmountToCents(centsToInputText(123456)))
        assertEquals(-1250L, parseSignedCents(centsToInputText(-1250)))
    }

    @Test
    fun categoryKindsFollowRowKind() {
        assertEquals(CategoryKind.EXPENSE, categoryKindOf(TxKind.EXPENSE))
        assertEquals(CategoryKind.INCOME, categoryKindOf(TxKind.INCOME))
        assertNull(categoryKindOf(TxKind.TRANSFER))
        assertNull(categoryKindOf(TxKind.OPENING))
    }

    @Test
    fun utcMillisRoundTrip() {
        val millis = day.toUtcMillis()
        assertEquals(day, utcMillisToLocalDate(millis))
        assertEquals(LocalDate.of(2030, 12, 31), utcMillisToLocalDate(LocalDate.of(2030, 12, 31).toUtcMillis()))
    }

    @Test
    fun potIsPassedToNewAndExistingRowsAndNoCoverIsSetByTheForm() {
        val none = buildExpense(null, TxKind.EXPENSE, "5", false, "x", 3, Store.BANK, PaymentMethod.DIRECT, day)
        assertNull(none?.potId)
        val paid = buildExpense(null, TxKind.EXPENSE, "5", false, "x", 3, Store.BANK, PaymentMethod.DIRECT, day, potId = 6)
        assertEquals(6L, paid?.potId)
        assertNull(paid?.potCents)
        val edited = buildExpense(stored.copy(potId = 2, potCents = 300), TxKind.EXPENSE, "3", false, "x", 7, Store.CASH, PaymentMethod.DIRECT, day, potId = 6)
        assertEquals(6L, edited?.potId)
        assertNull(edited?.potCents)
        val cleared = buildExpense(stored.copy(potId = 2, potCents = 300), TxKind.EXPENSE, "3", false, "x", 7, Store.CASH, PaymentMethod.DIRECT, day)
        assertNull(cleared?.potId)
    }

    @Test
    fun potCoverKeepsTheStoredCoverWhenNothingChanged() {
        val parts = listOf(app.accounting.data.PotPart(6, Store.BANK, "EUR", 20000L))
        val row = stored.copy(store = Store.BANK, currency = "EUR", nativeCents = 1000, amountCents = 1000, potId = 6, potCents = 400)
        // Same pot, account, currency and amount: the stored cover stands, even though the part is now smaller.
        assertEquals(400L, potCoverFor(parts, row, 6, Store.BANK, "EUR", "EUR", 1000))
        // Amount changed: what the pot holds, plus the stored cover, at most the amount.
        assertEquals(1500L, potCoverFor(parts, row, 6, Store.BANK, "EUR", "EUR", 1500))
        // Another pot: only its own part, capped by the amount.
        assertEquals(300L, potCoverFor(listOf(app.accounting.data.PotPart(9, Store.BANK, "EUR", 300L)), row, 9, Store.BANK, "EUR", "EUR", 1000))
    }

    @Test
    fun potToSaveFollowsPotsSettingAndLoadState() {
        // Pots off: a stored row keeps its pot; a new row or a copy (no original) has none, whatever the form shows.
        assertEquals(6L, potToSave(potsOn = false, loaded = true, chosen = 9L, paid = 9L, original = stored.copy(potId = 6)))
        assertNull(potToSave(potsOn = false, loaded = true, chosen = 9L, paid = null, original = null))
        // Pots on, not loaded yet: the chosen pot is saved, so a fast Save does not drop the stored pot.
        assertEquals(6L, potToSave(potsOn = true, loaded = false, chosen = 6L, paid = null, original = stored.copy(potId = 6)))
        // Loaded: only the pot that pays counts.
        assertEquals(6L, potToSave(potsOn = true, loaded = true, chosen = 6L, paid = 6L, original = null))
        assertNull(potToSave(potsOn = true, loaded = true, chosen = 6L, paid = null, original = null))
    }
}
