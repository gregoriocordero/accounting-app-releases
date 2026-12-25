package app.accounting.backup

import app.accounting.data.CategoryEntity
import app.accounting.data.ExpenseEntity
import app.accounting.data.PotEntity
import app.accounting.data.PotMoveEntity
import app.accounting.importer.XlsxReader
import app.accounting.model.CategoryKind
import app.accounting.model.PaymentMethod
import app.accounting.model.Source
import app.accounting.model.Store
import app.accounting.model.TxKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.time.LocalDate

/** Synthetic data only: pot names and amounts are invented. */
class BackupPotsTest {

    private fun bytesOf(data: BackupData): ByteArray = ByteArrayOutputStream().also { BackupXlsx.write(it, data) }.toByteArray()

    private fun read(bytes: ByteArray, current: Int = 9): BackupData = BackupXlsx.read(ByteArrayInputStream(bytes), current)

    private fun potData(
        expenses: List<ExpenseEntity> = listOf(potExpense()),
        pots: List<PotEntity> = listOf(PotEntity(id = 1, name = "Synthetic pot")),
        moves: List<PotMoveEntity> = listOf(
            PotMoveEntity(id = 1, potId = 1, date = LocalDate.of(2031, 5, 1), cents = 30_000, store = Store.BANK, currency = "EUR"),
            PotMoveEntity(id = 2, potId = 1, date = LocalDate.of(2031, 5, 2), cents = -5_000, store = Store.BANK, currency = "EUR"),
        ),
    ) = BackupData(
        databaseVersion = 9,
        created = "2031-05-03T10:00:00",
        appVersion = "3.2.0",
        categories = listOf(CategoryEntity(id = 1, key = "SYNTH_A", customName = null, kind = CategoryKind.EXPENSE)),
        expenses = expenses,
        rules = emptyList(),
        trades = emptyList(),
        prices = emptyList(),
        cryptoTransfers = emptyList(),
        accounts = emptyList(),
        pots = pots,
        potMoves = moves,
    )

    private fun potExpense(id: Long = 1, potId: Long? = 1, potCents: Long? = 3_000) = ExpenseEntity(
        id = id, date = LocalDate.of(2031, 5, 4), amountCents = 5_000, description = "Synthetic repair",
        categoryId = 1, store = Store.BANK, method = PaymentMethod.DIRECT, source = Source.MANUAL, sourceRef = null,
        kind = TxKind.EXPENSE, potId = potId, potCents = potCents,
    )

    /** The sheets of a backup written by [bytesOf], as a map, so a test can change them and write them again. */
    private fun sheetsOf(bytes: ByteArray): LinkedHashMap<String, List<List<Any?>>> {
        val out = LinkedHashMap<String, List<List<Any?>>>()
        for (sheet in XlsxReader.read(ByteArrayInputStream(bytes)).sheets) {
            val rows = sheet.rows.keys.sorted().map { r -> (1..(sheet.rows.getValue(r).keys.maxOrNull() ?: 0)).map { c -> sheet.rows.getValue(r)[c] } }
            out[sheet.name] = rows
        }
        return out
    }

    private fun workbook(sheets: Map<String, List<List<Any?>>>): ByteArray {
        val out = ByteArrayOutputStream()
        XlsxWriter.write(out, sheets.map { it.key to it.value })
        return out.toByteArray()
    }

    /** The same file without the pot sheets and the pot columns of expenses, with the version set to 8. */
    private fun version8Bytes(): ByteArray {
        val sheets = sheetsOf(bytesOf(potData(potExpenseFree())))
        sheets.remove("pots")
        sheets.remove("pot_moves")
        sheets["Backup"] = sheets.getValue("Backup").map { if (it[0] == "databaseVersion") listOf("databaseVersion", 8L) else it }
        val expenses = sheets.getValue("expenses")
        val drop = expenses.first().indices.filter { expenses.first()[it] == "potId" || expenses.first()[it] == "potCents" }.toSet()
        sheets["expenses"] = expenses.map { row -> row.filterIndexed { i, _ -> i !in drop } }
        return workbook(sheets)
    }

    private fun potExpenseFree() = listOf(potExpense(potId = null, potCents = null))

    @Test
    fun potsMovesAndPartlyPaidExpenseRoundTrip() {
        val data = potData()
        assertEquals(data, read(bytesOf(data)))
    }

    @Test
    fun version8FileReadsWithoutPots() {
        val data = read(version8Bytes(), current = 9)
        assertEquals(emptyList<PotEntity>(), data.pots)
        assertEquals(emptyList<PotMoveEntity>(), data.potMoves)
        assertEquals(listOf(null), data.expenses.map { it.potId })
        assertEquals(listOf(null), data.expenses.map { it.potCents })
    }

    @Test
    fun missingPotIsRefused() {
        val data = potData(moves = listOf(PotMoveEntity(id = 1, potId = 99, date = LocalDate.of(2031, 5, 1), cents = 100, store = Store.BANK, currency = "EUR")))
        assertThrows(BackupFormatException::class.java) { read(bytesOf(data)) }
    }

    @Test
    fun expenseWithMissingPotIsRefused() {
        val data = potData(expenses = listOf(potExpense(potId = 99, potCents = 100)))
        assertThrows(BackupFormatException::class.java) { read(bytesOf(data)) }
    }

    @Test
    fun potIdWithoutPotCentsIsRefused() {
        assertThrows(BackupFormatException::class.java) { read(bytesOf(potData(expenses = listOf(potExpense(potCents = null))))) }
    }

    @Test
    fun potCentsWithoutPotIdIsRefused() {
        assertThrows(BackupFormatException::class.java) { read(bytesOf(potData(expenses = listOf(potExpense(potId = null))))) }
    }

    @Test
    fun coverAboveTheAmountIsRefused() {
        assertThrows(BackupFormatException::class.java) { read(bytesOf(potData(expenses = listOf(potExpense(potCents = 5_001))))) }
    }

    @Test
    fun zeroCoverIsRefused() {
        assertThrows(BackupFormatException::class.java) { read(bytesOf(potData(expenses = listOf(potExpense(potCents = 0))))) }
    }

    @Test
    fun zeroMoveIsRefused() {
        val data = potData(moves = listOf(PotMoveEntity(id = 1, potId = 1, date = LocalDate.of(2031, 5, 1), cents = 0, store = Store.BANK, currency = "EUR")))
        assertThrows(BackupFormatException::class.java) { read(bytesOf(data)) }
    }

    @Test
    fun version9FileWithoutPotSheetsIsRefused() {
        val sheets = sheetsOf(bytesOf(potData()))
        sheets.remove("pots")
        assertThrows(BackupFormatException::class.java) { read(workbook(sheets)) }
    }

    @Test
    fun version9FileWithoutPotColumnsIsRefused() {
        val sheets = sheetsOf(bytesOf(potData()))
        val expenses = sheets.getValue("expenses")
        val drop = expenses.first().indices.filter { expenses.first()[it] == "potCents" }.toSet()
        sheets["expenses"] = expenses.map { row -> row.filterIndexed { i, _ -> i !in drop } }
        assertThrows(BackupFormatException::class.java) { read(workbook(sheets)) }
    }
}
