package app.accounting.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.AssetClass
import app.accounting.model.Source
import app.accounting.model.TradeSide
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Synthetic rows only: tickers, coins and amounts are invented. */
@RunWith(RobolectricTestRunner::class)
class CryptoDaoTest {
    private lateinit var db: AppDatabase

    @Before
    fun setUp() {
        db = Room.inMemoryDatabaseBuilder(
            ApplicationProvider.getApplicationContext(),
            AppDatabase::class.java,
        ).allowMainThreadQueries().build()
    }

    @After
    fun tearDown() {
        db.close()
    }

    private fun trade(day: Int, asset: AssetClass, source: Source = Source.MANUAL, movementId: Long? = null) = TradeEntity(
        date = LocalDate.of(2035, 4, day),
        ticker = "SYNTH$day",
        side = TradeSide.BUY,
        quantity = 1.0,
        amountCents = 1000L,
        note = "",
        source = source,
        movementId = movementId,
        asset = asset,
    )

    private fun transfer(day: Int, source: Source, movementId: Long?) = CryptoTransferEntity(
        date = LocalDate.of(2035, 4, day),
        amountCents = 500L,
        note = "",
        source = source,
        movementId = movementId,
    )

    @Test
    fun observeByAssetReturnsOnlyThatAssetNewestFirst() = runTest {
        db.tradeDao().insert(trade(1, AssetClass.STOCK))
        db.tradeDao().insert(trade(3, AssetClass.CRYPTO))
        db.tradeDao().insert(trade(2, AssetClass.CRYPTO))
        db.tradeDao().insert(trade(5, AssetClass.STOCK))

        val crypto = db.tradeDao().observeByAsset(AssetClass.CRYPTO).first()
        assertEquals(listOf("SYNTH3", "SYNTH2"), crypto.map { it.ticker })
        assertEquals(listOf(AssetClass.CRYPTO, AssetClass.CRYPTO), crypto.map { it.asset })

        val stock = db.tradeDao().observeByAsset(AssetClass.STOCK).first()
        assertEquals(listOf("SYNTH5", "SYNTH1"), stock.map { it.ticker })
    }

    @Test
    fun idForMovementFindsTheTransferOrReturnsNull() = runTest {
        val dao = db.cryptoTransferDao()
        val id = dao.insert(transfer(6, Source.MANUAL, movementId = 77L))
        dao.insert(transfer(7, Source.MANUAL, movementId = null))

        assertEquals(id, dao.idForMovement(77L))
        assertNull(dao.idForMovement(78L))
    }

    @Test
    fun deleteBySourceImportKeepsManualRows() = runTest {
        val dao = db.cryptoTransferDao()
        val manual = dao.insert(transfer(8, Source.MANUAL, movementId = null))
        dao.insert(transfer(9, Source.IMPORT, movementId = null))
        dao.insert(transfer(10, Source.IMPORT, movementId = null))

        dao.deleteBySource(Source.IMPORT)

        assertEquals(listOf(manual), dao.observeAll().first().map { it.id })
    }
}
