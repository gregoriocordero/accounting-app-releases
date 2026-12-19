package app.accounting.ui

import androidx.arch.core.executor.ArchTaskExecutor
import androidx.compose.ui.test.junit4.v2.createComposeRule
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.model.Store
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.util.concurrent.atomic.AtomicBoolean
import java.time.LocalDate

/** The database waits of [waitsForDatabase]: a Room query goes through the counted executor; a slow disk task is awaited. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class DatabaseIdlingTest {

    @get:Rule
    val composeRule = createComposeRule().waitsForDatabase()

    @Test
    fun aRoomQueryRunsOnTheCountedExecutor() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        val db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java).allowMainThreadQueries().build()
        val repo = AccountingRepository(db)
        val before = DatabaseIdling.started
        runBlocking { repo.addCryptoTransfer(LocalDate.of(2031, 3, 10), 1_000, "", Store.BANK) }
        runBlocking { repo.observeCryptoTransfers().first() }
        assertTrue("Room did not use the counted executor", DatabaseIdling.started > before)
        db.close()
    }

    @Test
    fun waitForIdleWaitsForASlowDiskTask() {
        val done = AtomicBoolean(false)
        ArchTaskExecutor.getInstance().executeOnDiskIO {
            Thread.sleep(3_000)
            done.set(true)
        }
        composeRule.waitForIdle()
        assertTrue("waitForIdle returned before the disk task finished", done.get())
    }
}
