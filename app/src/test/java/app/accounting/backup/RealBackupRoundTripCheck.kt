package app.accounting.backup

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.ui.analyzeImport
import kotlinx.coroutines.runBlocking
import org.junit.Assume
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File

/**
 * Opt-in local check against the owner's private file: runs only when env var REAL_XLSX is set (REAL_RULES optional).
 * Imports the workbook as the app does, exports a backup, reads it back and restores it into a second database.
 * Prints one line with counts and a flag only; never a row, name or amount, and never writes a file.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class RealBackupRoundTripCheck {

    private val context = ApplicationProvider.getApplicationContext<android.content.Context>()

    @Test
    fun realFileBackupRoundTrip() {
        val path = System.getenv("REAL_XLSX")
        Assume.assumeTrue(path != null)
        val rulesCsv = System.getenv("REAL_RULES")?.let { File(it).readText(Charsets.UTF_8) }

        val first = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val second = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        try {
            runBlocking {
                val repo = AccountingRepository(first)
                val plan = File(checkNotNull(path)).inputStream().use {
                    analyzeImport(it, rulesCsv, repo.currentRules(), repo.customIncomeNames())
                }
                repo.replaceImported(
                    plan.result.expenses,
                    plan.rules,
                    plan.trades,
                    plan.tradeRows,
                    plan.cryptoTrades,
                    plan.cryptoTransfers,
                )

                val out = ByteArrayOutputStream()
                BackupXlsx.write(out, repo.exportBackup("check", "2031-01-01T00:00:00"))
                val bytes = out.toByteArray()
                val restored = BackupXlsx.read(ByteArrayInputStream(bytes), AppDatabase.VERSION)
                AccountingRepository(second).restoreBackup(restored)

                val same = listOf(
                    first.categoryDao().getAll() == second.categoryDao().getAll(),
                    first.expenseDao().getAll() == second.expenseDao().getAll(),
                    first.ruleDao().getAll() == second.ruleDao().getAll(),
                    first.tradeDao().getAll() == second.tradeDao().getAll(),
                    first.priceDao().getAll() == second.priceDao().getAll(),
                    first.cryptoTransferDao().getAll() == second.cryptoTransferDao().getAll(),
                ).all { it }

                println(
                    "REALCHECK backup roundTrip=$same expenses=${restored.expenses.size} trades=${restored.trades.size} " +
                        "cryptoTransfers=${restored.cryptoTransfers.size} categories=${restored.categories.size} " +
                        "rules=${restored.rules.size} prices=${restored.prices.size} bytes=${bytes.size}",
                )
            }
        } finally {
            first.close()
            second.close()
        }
    }
}
