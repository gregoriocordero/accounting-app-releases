package app.accounting.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.accounting.model.AssetClass
import app.accounting.model.CategoryKind
import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS
import app.accounting.model.PaymentMethod
import app.accounting.model.Store
import app.accounting.model.TxKind
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import java.time.LocalDate

/** Builds a version 1 database file by hand, then opens it with Room version 2 and the migration. */
@RunWith(RobolectricTestRunner::class)
class AppDatabaseMigrationTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val name = "migration-test.db"

    @Before
    fun setUp() {
        context.deleteDatabase(name)
    }

    @After
    fun tearDown() {
        context.deleteDatabase(name)
    }

    @Test
    fun migrationKeepsRowsAndAddsKindsAndIncomeCategories() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            V1_SCHEMA.forEach { raw.execSQL(it) }
            // Synthetic rows only.
            raw.execSQL("INSERT INTO categories (id, key, customName) VALUES (1, 'HOME', NULL), (2, 'OTHER', NULL), (3, NULL, 'Synthetic gym')")
            raw.execSQL(
                "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef) VALUES " +
                    "(10, '2031-01-05', 1250, 'synthetic a', 1, 'BANK', 'CREDIT_CARD', 'IMPORT', 'synthetic!A1'), " +
                    "(11, '2031-02-06', 300, 'synthetic b', 3, 'CASH', 'DIRECT', 'MANUAL', NULL)",
            )
            raw.execSQL("INSERT INTO rules (id, pattern, categoryId) VALUES (5, 'SYNTHETIC', 3)")
            raw.version = 1
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_1_2, AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()
        try {
            val expenses = db.expenseDao().getAll()
            assertEquals(listOf(10L, 11L), expenses.map { it.id })
            assertEquals(listOf(1250L, 300L), expenses.map { it.amountCents })
            assertEquals(listOf(1L, 3L), expenses.map { it.categoryId })
            assertEquals(listOf(PaymentMethod.CREDIT_CARD, PaymentMethod.DIRECT), expenses.map { it.method })
            assertEquals("synthetic!A1", expenses[0].sourceRef)
            assertTrue(expenses.all { it.kind == TxKind.EXPENSE })

            val categories = db.categoryDao().getAll()
            // 3 rows, 6 income defaults, and MORTGAGE added by the 3 -> 4 step.
            assertEquals(3 + DEFAULT_INCOME_CATEGORY_KEYS.size + 1, categories.size)
            assertTrue(categories.filter { it.id <= 3 }.all { it.kind == CategoryKind.EXPENSE })
            assertEquals(
                DEFAULT_INCOME_CATEGORY_KEYS.toSet(),
                db.categoryDao().observeByKind(CategoryKind.INCOME).first().mapNotNull { it.key }.toSet(),
            )

            assertEquals(listOf(3L), db.ruleDao().getAll().map { it.categoryId })

            // The rebuilt tables accept transfer rows without a category.
            db.expenseDao().insert(
                ExpenseEntity(
                    date = java.time.LocalDate.of(2031, 3, 1),
                    amountCents = -700,
                    description = "",
                    categoryId = null,
                    store = app.accounting.model.Store.BANK,
                    method = PaymentMethod.DIRECT,
                    source = app.accounting.model.Source.IMPORT,
                    sourceRef = null,
                    kind = TxKind.TRANSFER,
                ),
            )
            assertNull(db.expenseDao().getAll().last().categoryId)
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV2ToV3KeepsLedgerRowsAndAddsInvestmentTables() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            V2_SCHEMA.forEach { raw.execSQL(it) }
            // Synthetic rows only.
            raw.execSQL("INSERT INTO categories (id, key, customName, kind) VALUES (1, 'HOME', NULL, 'EXPENSE')")
            raw.execSQL(
                "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef, kind) VALUES " +
                    "(20, '2032-01-05', 1250, 'synthetic a', 1, 'BANK', 'DIRECT', 'IMPORT', 'synthetic!A1', 'EXPENSE'), " +
                    "(21, '2032-01-06', 5000, 'synthetic b', NULL, 'BANK', 'DIRECT', 'MANUAL', NULL, 'TRANSFER')",
            )
            raw.version = 2
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(AppDatabase.MIGRATION_2_3, AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
            .allowMainThreadQueries()
            .build()
        try {
            val expenses = db.expenseDao().getAll()
            assertEquals(listOf(20L, 21L), expenses.map { it.id })
            assertEquals(listOf(TxKind.EXPENSE, TxKind.TRANSFER), expenses.map { it.kind })
            assertEquals(listOf(1250L, 5000L), expenses.map { it.amountCents })

            // The new tables accept a trade linked to its movement, and a price.
            val movementId = db.expenseDao().insert(expenses[1].copy(id = 0))
            db.tradeDao().insert(
                TradeEntity(
                    date = java.time.LocalDate.of(2032, 1, 6),
                    ticker = "SYNTH",
                    side = app.accounting.model.TradeSide.BUY,
                    quantity = 2.5,
                    amountCents = 5000,
                    note = "",
                    source = app.accounting.model.Source.MANUAL,
                    movementId = movementId,
                ),
            )
            db.priceDao().upsert(PriceEntity(ticker = "SYNTH", priceCents = 2100, updated = java.time.LocalDate.of(2032, 1, 6)))
            assertEquals(listOf(movementId), db.tradeDao().observeAll().first().map { it.movementId })
            assertEquals(listOf(2100L), db.priceDao().observeAll().first().map { it.priceCents })
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV3ToV4AddsMortgageAndKeepsRows() = runTest {
        buildV3(
            categoryRows = "(1, 'HOME', NULL, 'EXPENSE'), (2, 'OTHER', NULL, 'EXPENSE')",
            expenseRows = "(30, '2033-01-05', 1250, 'synthetic a', 1, 'BANK', 'DIRECT', 'MANUAL', NULL, 'EXPENSE')",
        )
        val db = openWithMigration34()
        try {
            val categories = db.categoryDao().getAll()
            val mortgage = categories.filter { it.key == "MORTGAGE" }
            assertEquals(1, mortgage.size)
            assertEquals(CategoryKind.EXPENSE, mortgage[0].kind)
            assertNull(mortgage[0].customName)
            assertEquals(setOf("HOME", "OTHER", "MORTGAGE"), categories.mapNotNull { it.key }.toSet())
            assertEquals(listOf(30L), db.expenseDao().getAll().map { it.id })
            assertEquals(listOf(1L), db.expenseDao().getAll().map { it.categoryId })
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV3ToV4SkipsCustomMutuoCategory() = runTest {
        buildV3(categoryRows = "(1, 'HOME', NULL, 'EXPENSE'), (2, NULL, 'Mutuo', 'EXPENSE')")
        val db = openWithMigration34()
        try {
            val categories = db.categoryDao().getAll()
            assertTrue(categories.none { it.key == "MORTGAGE" })
            assertEquals(2, categories.size)
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV3ToV4LeavesEmptyCategoriesEmpty() = runTest {
        buildV3(categoryRows = "")
        val db = openWithMigration34()
        try {
            assertTrue(db.categoryDao().getAll().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV4ToV5AddsAssetAndCryptoTransfersAndKeepsTrades() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            // Version 4 has the same tables as version 3 (the 3 -> 4 step changes rows only).
            V3_SCHEMA.forEach { raw.execSQL(it) }
            // Synthetic row only.
            raw.execSQL(
                "INSERT INTO trades (id, date, ticker, side, quantity, amountCents, note, source, movementId) VALUES " +
                    "(40, '2034-03-02', 'SYNTH', 'BUY', 3.0, 9000, '', 'MANUAL', NULL)",
            )
            raw.version = 4
        }

        val db = Room.databaseBuilder(context, AppDatabase::class.java, name)
            .addMigrations(*AppDatabase.ALL_MIGRATIONS)
            .allowMainThreadQueries()
            .build()
        try {
            val trades = db.tradeDao().observeAll().first()
            assertEquals(listOf(40L), trades.map { it.id })
            assertEquals(listOf(AssetClass.STOCK), trades.map { it.asset })

            val transferDao = db.cryptoTransferDao()
            val id = transferDao.insert(
                CryptoTransferEntity(
                    date = java.time.LocalDate.of(2034, 3, 3),
                    amountCents = 2500,
                    note = "synthetic deposit",
                    source = app.accounting.model.Source.MANUAL,
                    movementId = null,
                ),
            )
            val read = transferDao.getById(id)
            assertEquals(2500L, read?.amountCents)
            assertEquals("synthetic deposit", read?.note)
            assertEquals(listOf(id), transferDao.observeAll().first().map { it.id })
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV5ToV6WithPostalRowsGivesThePostalAccountAndKeepsRows() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            createV5(raw)
            // Synthetic rows only.
            raw.execSQL(
                "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef, kind) VALUES " +
                    "(50, '2035-01-05', 1200, 'synthetic post', NULL, 'POSTAL', 'DIRECT', 'MANUAL', NULL, 'INCOME'), " +
                    "(51, '2035-01-06', -300, 'synthetic bank', NULL, 'BANK', 'DIRECT', 'MANUAL', NULL, 'TRANSFER')",
            )
            raw.version = 5
        }

        val db = openWithAllMigrations()
        try {
            val expenses = db.expenseDao().getAll()
            assertEquals(listOf(50L, 51L), expenses.map { it.id })
            assertEquals(listOf(1200L, -300L), expenses.map { it.amountCents })
            assertTrue(expenses.all { it.peerId == null })
            assertEquals(listOf(AccountEntity(Store.POSTAL, null, closed = false)), db.accountDao().getAll())
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV5ToV6WithoutPostalRowsAddsNoAccount() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            createV5(raw)
            raw.execSQL(
                "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef, kind) VALUES " +
                    "(52, '2035-01-07', 900, 'synthetic bank', NULL, 'BANK', 'DIRECT', 'MANUAL', NULL, 'INCOME')",
            )
            raw.version = 5
        }

        val db = openWithAllMigrations()
        try {
            assertEquals(listOf(52L), db.expenseDao().getAll().map { it.id })
            assertTrue(db.accountDao().getAll().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV6ToV7KeepsEveryCategoryWithNoBudget() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            createV5(raw)
            // Synthetic categories only.
            raw.execSQL(
                "INSERT INTO categories (id, key, customName, kind) VALUES " +
                    "(1, 'HOME', NULL, 'EXPENSE'), (2, NULL, 'Synthetic gym', 'EXPENSE'), (3, NULL, 'Synthetic pay', 'INCOME')",
            )
            raw.version = 5
        }

        val db = openWithAllMigrations()
        try {
            val categories = db.categoryDao().getAll().sortedBy { it.id }
            assertEquals(listOf(1L, 2L, 3L), categories.map { it.id })
            assertEquals(listOf("HOME", null, null), categories.map { it.key })
            assertEquals(listOf("Synthetic gym", "Synthetic pay"), categories.mapNotNull { it.customName })
            assertTrue(categories.all { it.budgetCents == null })
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV7ToV8KeepsEveryRowAndAddsCurrencyColumnsAndTables() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            createV7(raw)
            // Synthetic rows only.
            raw.execSQL(
                "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef, kind) VALUES " +
                    "(60, '2035-02-05', 1500, 'synthetic shop', NULL, 'BANK', 'DIRECT', 'MANUAL', NULL, 'EXPENSE')",
            )
            raw.execSQL(
                "INSERT INTO trades (id, date, ticker, side, quantity, amountCents, note, source, movementId, asset) VALUES " +
                    "(1, '2035-02-08', 'SYNTH', 'BUY', 2.0, 2000, '', 'MANUAL', NULL, 'STOCK')",
            )
            raw.execSQL(
                "INSERT INTO crypto_transfers (id, date, amountCents, note, source, movementId) VALUES " +
                    "(2, '2035-02-09', 700, '', 'MANUAL', NULL)",
            )
            raw.version = 7
        }

        val db = openWithAllMigrations()
        try {
            val expense = db.expenseDao().getById(60)!!
            assertEquals(1500L, expense.amountCents)
            assertEquals(listOf(null, null, null), listOf(expense.currency, expense.nativeCents, expense.rateState))
            val trade = db.tradeDao().getById(1)!!
            assertEquals(2000L, trade.amountCents)
            assertEquals(listOf(null, null, null), listOf(trade.currency, trade.nativeCents, trade.rateState))
            val crypto = db.cryptoTransferDao().getById(2)!!
            assertEquals(700L, crypto.amountCents)
            assertEquals(listOf(null, null, null), listOf(crypto.currency, crypto.nativeCents, crypto.rateState))
            assertTrue(db.accountCurrencyDao().getAll().isEmpty())
            assertTrue(db.currencyDao().getAll().isEmpty())
            assertTrue(db.rateDao().getAll().isEmpty())
        } finally {
            db.close()
        }
    }

    @Test
    fun migrationV8ToV9KeepsEveryRowAndAddsPotTablesAndColumns() = runTest {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            createV8(raw)
            // Synthetic rows only.
            raw.execSQL(
                "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef, kind) VALUES " +
                    "(80, '2036-03-05', 4200, 'synthetic shop', NULL, 'BANK', 'DIRECT', 'MANUAL', NULL, 'EXPENSE')",
            )
            raw.version = 8
        }

        val db = openWithAllMigrations()
        try {
            val expense = db.expenseDao().getById(80)!!
            assertEquals(4200L, expense.amountCents)
            assertEquals(listOf(null, null), listOf(expense.potId, expense.potCents))
            assertTrue(db.potDao().getAll().isEmpty())
            assertTrue(db.potMoveDao().getAll().isEmpty())

            val pot = db.potDao().insert(PotEntity(name = "Synthetic pot"))
            db.potMoveDao().insert(PotMoveEntity(potId = pot, date = LocalDate.of(2036, 3, 1), cents = 1000, store = Store.BANK, currency = "EUR"))
            db.expenseDao().update(expense.copy(potId = pot, potCents = 1000))
            val paid = db.expenseDao().getById(80)!!
            assertEquals(listOf(pot, 1000L, 4200L), listOf(paid.potId, paid.potCents, paid.amountCents))
            assertEquals(1000L, db.potMoveDao().getAll().single().cents)
        } finally {
            db.close()
        }
    }

    private fun openWithAllMigrations() = Room.databaseBuilder(context, AppDatabase::class.java, name)
        .addMigrations(*AppDatabase.ALL_MIGRATIONS)
        .allowMainThreadQueries()
        .build()

    /** Version 5 tables: the v3 tables, trades.asset and crypto_transfers (as the 4 -> 5 step leaves them). */
    private fun createV5(raw: SQLiteDatabase) {
        V3_SCHEMA.forEach { raw.execSQL(it) }
        raw.execSQL("ALTER TABLE trades ADD COLUMN `asset` TEXT NOT NULL DEFAULT 'STOCK'")
        raw.execSQL(
            "CREATE TABLE IF NOT EXISTS `crypto_transfers` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, " +
                "`amountCents` INTEGER NOT NULL, `note` TEXT NOT NULL, `source` TEXT NOT NULL, `movementId` INTEGER)",
        )
        raw.execSQL("CREATE INDEX IF NOT EXISTS `index_crypto_transfers_date` ON `crypto_transfers` (`date`)")
    }

    /** Version 7 tables: the version 5 tables plus expenses.peerId, the accounts table and categories.budgetCents. */
    private fun createV7(raw: SQLiteDatabase) {
        createV5(raw)
        raw.execSQL("ALTER TABLE expenses ADD COLUMN `peerId` INTEGER")
        raw.execSQL("ALTER TABLE categories ADD COLUMN `budgetCents` INTEGER")
        raw.execSQL(
            "CREATE TABLE IF NOT EXISTS `accounts` (`store` TEXT NOT NULL, `name` TEXT, `closed` INTEGER NOT NULL, PRIMARY KEY(`store`))",
        )
    }

    /** Version 8 tables: the version 7 tables plus the currency columns and tables (as the 7 -> 8 step leaves them). */
    private fun createV8(raw: SQLiteDatabase) {
        createV7(raw)
        for (table in listOf("expenses", "trades", "crypto_transfers")) {
            raw.execSQL("ALTER TABLE `$table` ADD COLUMN `currency` TEXT")
            raw.execSQL("ALTER TABLE `$table` ADD COLUMN `nativeCents` INTEGER")
            raw.execSQL("ALTER TABLE `$table` ADD COLUMN `rateState` TEXT")
        }
        raw.execSQL("CREATE TABLE IF NOT EXISTS `account_currencies` (`store` TEXT NOT NULL, `currency` TEXT NOT NULL, `position` INTEGER NOT NULL, PRIMARY KEY(`store`, `currency`))")
        raw.execSQL("CREATE TABLE IF NOT EXISTS `currencies` (`code` TEXT NOT NULL, `main` INTEGER NOT NULL, `ratesThrough` TEXT, PRIMARY KEY(`code`))")
        raw.execSQL("CREATE TABLE IF NOT EXISTS `rates` (`currency` TEXT NOT NULL, `date` TEXT NOT NULL, `perUsd` REAL NOT NULL, PRIMARY KEY(`currency`, `date`))")
    }

    /** Builds a version 3 database file by hand with the given synthetic rows, as Room generated v3. */
    private fun buildV3(categoryRows: String, expenseRows: String? = null) {
        SQLiteDatabase.openOrCreateDatabase(context.getDatabasePath(name), null).use { raw ->
            V3_SCHEMA.forEach { raw.execSQL(it) }
            if (categoryRows.isNotEmpty()) {
                raw.execSQL("INSERT INTO categories (id, key, customName, kind) VALUES $categoryRows")
            }
            expenseRows?.let {
                raw.execSQL(
                    "INSERT INTO expenses (id, date, amountCents, description, categoryId, store, method, source, sourceRef, kind) VALUES $it",
                )
            }
            raw.version = 3
        }
    }

    private fun openWithMigration34() = Room.databaseBuilder(context, AppDatabase::class.java, name)
        .addMigrations(AppDatabase.MIGRATION_3_4, AppDatabase.MIGRATION_4_5, AppDatabase.MIGRATION_5_6, AppDatabase.MIGRATION_6_7, AppDatabase.MIGRATION_7_8, AppDatabase.MIGRATION_8_9)
        .allowMainThreadQueries()
        .build()

    private companion object {
        /** Version 2 schema as Room generated it (statements from the v2 entities). */
        val V2_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT, `customName` TEXT, " +
                "`kind` TEXT NOT NULL DEFAULT 'EXPENSE')",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_key` ON `categories` (`key`)",
            "CREATE TABLE IF NOT EXISTS `expenses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, " +
                "`amountCents` INTEGER NOT NULL, `description` TEXT NOT NULL, `categoryId` INTEGER, `store` TEXT NOT NULL, " +
                "`method` TEXT NOT NULL, `source` TEXT NOT NULL, `sourceRef` TEXT, `kind` TEXT NOT NULL DEFAULT 'EXPENSE', " +
                "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION)",
            "CREATE INDEX IF NOT EXISTS `index_expenses_date` ON `expenses` (`date`)",
            "CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)",
            "CREATE TABLE IF NOT EXISTS `rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `pattern` TEXT NOT NULL, `categoryId` INTEGER)",
        )

        /** Version 3 schema: the v2 tables plus the investment tables (statements from the v3 entities). */
        val V3_SCHEMA = V2_SCHEMA + listOf(
            "CREATE TABLE IF NOT EXISTS `trades` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, " +
                "`ticker` TEXT NOT NULL, `side` TEXT NOT NULL, `quantity` REAL NOT NULL, `amountCents` INTEGER NOT NULL, " +
                "`note` TEXT NOT NULL, `source` TEXT NOT NULL, `movementId` INTEGER)",
            "CREATE INDEX IF NOT EXISTS `index_trades_date` ON `trades` (`date`)",
            "CREATE INDEX IF NOT EXISTS `index_trades_ticker` ON `trades` (`ticker`)",
            "CREATE TABLE IF NOT EXISTS `prices` (`ticker` TEXT NOT NULL, `priceCents` INTEGER NOT NULL, " +
                "`updated` TEXT NOT NULL, PRIMARY KEY(`ticker`))",
        )

        /** Version 1 schema as Room generated it (statements copied from the v1 entities). */
        val V1_SCHEMA = listOf(
            "CREATE TABLE IF NOT EXISTS `categories` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `key` TEXT, `customName` TEXT)",
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_categories_key` ON `categories` (`key`)",
            "CREATE TABLE IF NOT EXISTS `expenses` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `date` TEXT NOT NULL, " +
                "`amountCents` INTEGER NOT NULL, `description` TEXT NOT NULL, `categoryId` INTEGER NOT NULL, `store` TEXT NOT NULL, " +
                "`method` TEXT NOT NULL, `source` TEXT NOT NULL, `sourceRef` TEXT, " +
                "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION)",
            "CREATE INDEX IF NOT EXISTS `index_expenses_date` ON `expenses` (`date`)",
            "CREATE INDEX IF NOT EXISTS `index_expenses_categoryId` ON `expenses` (`categoryId`)",
            "CREATE TABLE IF NOT EXISTS `rules` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `pattern` TEXT NOT NULL, `categoryId` INTEGER NOT NULL)",
        )
    }
}
