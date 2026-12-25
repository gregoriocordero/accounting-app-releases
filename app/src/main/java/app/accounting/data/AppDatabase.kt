package app.accounting.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import app.accounting.model.DEFAULT_INCOME_CATEGORY_KEYS

@Database(
    entities = [
        CategoryEntity::class,
        ExpenseEntity::class,
        RuleEntity::class,
        TradeEntity::class,
        PriceEntity::class,
        CryptoTransferEntity::class,
        AccountEntity::class,
        AccountCurrencyEntity::class,
        CurrencyEntity::class,
        RateEntity::class,
        PotEntity::class,
        PotMoveEntity::class,
    ],
    version = AppDatabase.VERSION,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun categoryDao(): CategoryDao

    abstract fun expenseDao(): ExpenseDao

    abstract fun ruleDao(): RuleDao

    abstract fun tradeDao(): TradeDao

    abstract fun priceDao(): PriceDao

    abstract fun cryptoTransferDao(): CryptoTransferDao

    abstract fun accountDao(): AccountDao

    abstract fun accountCurrencyDao(): AccountCurrencyDao

    abstract fun currencyDao(): CurrencyDao

    abstract fun rateDao(): RateDao

    abstract fun potDao(): PotDao

    abstract fun potMoveDao(): PotMoveDao

    companion object {
        /** Schema version. Bump it with a migration added to ALL_MIGRATIONS and a new committed schema JSON. */
        const val VERSION = 9

        /**
         * v1 -> v2: categories get a kind, expenses get a kind and a nullable category, rules get a nullable
         * category (null = transfer), and the default income categories are added. Rows are kept.
         * SQLite cannot drop NOT NULL, so expenses and rules are rebuilt and renamed.
         */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN kind TEXT NOT NULL DEFAULT 'EXPENSE'")

                db.execSQL(
                    "CREATE TABLE expenses_new (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`amountCents` INTEGER NOT NULL, " +
                        "`description` TEXT NOT NULL, " +
                        "`categoryId` INTEGER, " +
                        "`store` TEXT NOT NULL, " +
                        "`method` TEXT NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "`sourceRef` TEXT, " +
                        "`kind` TEXT NOT NULL DEFAULT 'EXPENSE', " +
                        "FOREIGN KEY(`categoryId`) REFERENCES `categories`(`id`) ON UPDATE NO ACTION ON DELETE NO ACTION)",
                )
                db.execSQL(
                    "INSERT INTO expenses_new (id, date, amountCents, description, categoryId, store, method, source, sourceRef) " +
                        "SELECT id, date, amountCents, description, categoryId, store, method, source, sourceRef FROM expenses",
                )
                db.execSQL("DROP TABLE expenses")
                db.execSQL("ALTER TABLE expenses_new RENAME TO expenses")
                db.execSQL("CREATE INDEX `index_expenses_date` ON `expenses` (`date`)")
                db.execSQL("CREATE INDEX `index_expenses_categoryId` ON `expenses` (`categoryId`)")

                db.execSQL("CREATE TABLE rules_new (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `pattern` TEXT NOT NULL, `categoryId` INTEGER)")
                db.execSQL("INSERT INTO rules_new (id, pattern, categoryId) SELECT id, pattern, categoryId FROM rules")
                db.execSQL("DROP TABLE rules")
                db.execSQL("ALTER TABLE rules_new RENAME TO rules")

                DEFAULT_INCOME_CATEGORY_KEYS.forEach { key ->
                    db.execSQL(
                        "INSERT INTO categories (`key`, customName, kind) SELECT '$key', NULL, 'INCOME' " +
                            "WHERE NOT EXISTS (SELECT 1 FROM categories WHERE `key` = '$key')",
                    )
                }
            }
        }

        /** v2 -> v3: adds the investment tables (trades, prices). Existing rows are untouched. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `trades` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`ticker` TEXT NOT NULL, " +
                        "`side` TEXT NOT NULL, " +
                        "`quantity` REAL NOT NULL, " +
                        "`amountCents` INTEGER NOT NULL, " +
                        "`note` TEXT NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "`movementId` INTEGER)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trades_date` ON `trades` (`date`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_trades_ticker` ON `trades` (`ticker`)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `prices` (" +
                        "`ticker` TEXT NOT NULL, " +
                        "`priceCents` INTEGER NOT NULL, " +
                        "`updated` TEXT NOT NULL, " +
                        "PRIMARY KEY(`ticker`))",
                )
            }
        }

        /**
         * v3 -> v4: adds the default expense category MORTGAGE to a database that already has categories,
         * unless one has that key or the custom name "Mortgage" / "Mutuo". The schema is unchanged.
         * An empty table is left alone: ensureDefaultCategories seeds every default there.
         */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "INSERT INTO categories (`key`, customName, kind) SELECT 'MORTGAGE', NULL, 'EXPENSE' " +
                        "WHERE EXISTS (SELECT 1 FROM categories) AND NOT EXISTS (SELECT 1 FROM categories " +
                        "WHERE `key` = 'MORTGAGE' OR lower(trim(customName)) IN ('mortgage', 'mutuo'))",
                )
            }
        }

        /**
         * v4 -> v5: trades get an asset column (existing trades are stocks) and the crypto_transfers table is added.
         * Rows are kept.
         */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE trades ADD COLUMN `asset` TEXT NOT NULL DEFAULT 'STOCK'")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `crypto_transfers` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`date` TEXT NOT NULL, " +
                        "`amountCents` INTEGER NOT NULL, " +
                        "`note` TEXT NOT NULL, " +
                        "`source` TEXT NOT NULL, " +
                        "`movementId` INTEGER)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_crypto_transfers_date` ON `crypto_transfers` (`date`)")
            }
        }

        /**
         * v5 -> v6: expenses get peerId (the other row of a transfer between accounts) and the accounts table is added.
         * A database with postal rows gets the POSTAL account row, so those rows keep their account; others get none.
         */
        val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE expenses ADD COLUMN `peerId` INTEGER")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `accounts` (" +
                        "`store` TEXT NOT NULL, " +
                        "`name` TEXT, " +
                        "`closed` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`store`))",
                )
                db.execSQL(
                    "INSERT INTO accounts (store, name, closed) SELECT 'POSTAL', NULL, 0 " +
                        "WHERE EXISTS (SELECT 1 FROM expenses WHERE store = 'POSTAL')",
                )
            }
        }

        /** v6 -> v7: categories get budgetCents (monthly budget, null = none). Rows are kept. */
        val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE categories ADD COLUMN `budgetCents` INTEGER")
            }
        }

        /**
         * v7 -> v8: expenses, trades and crypto_transfers get the currency columns (all null = main currency), and the
         * account_currencies, currencies and rates tables are added. Rows are kept; no row is rewritten.
         */
        val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                for (table in listOf("expenses", "trades", "crypto_transfers")) {
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `currency` TEXT")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `nativeCents` INTEGER")
                    db.execSQL("ALTER TABLE `$table` ADD COLUMN `rateState` TEXT")
                }
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `account_currencies` (`store` TEXT NOT NULL, `currency` TEXT NOT NULL, " +
                        "`position` INTEGER NOT NULL, PRIMARY KEY(`store`, `currency`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `currencies` (`code` TEXT NOT NULL, `main` INTEGER NOT NULL, " +
                        "`ratesThrough` TEXT, PRIMARY KEY(`code`))",
                )
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `rates` (`currency` TEXT NOT NULL, `date` TEXT NOT NULL, " +
                        "`perUsd` REAL NOT NULL, PRIMARY KEY(`currency`, `date`))",
                )
            }
        }

        /**
         * v8 -> v9: adds the pots and pot_moves tables (with the index on potId) and the expenses columns potId and
         * potCents (both null = not paid from a pot). Rows are kept.
         */
        val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `pots` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL)")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `pot_moves` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`potId` INTEGER NOT NULL, `date` TEXT NOT NULL, `cents` INTEGER NOT NULL, " +
                        "`store` TEXT NOT NULL, `currency` TEXT NOT NULL)",
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_pot_moves_potId` ON `pot_moves` (`potId`)")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `potId` INTEGER")
                db.execSQL("ALTER TABLE `expenses` ADD COLUMN `potCents` INTEGER")
            }
        }

        /** Every migration. Opening an older database runs the chain from its version to the current one. */
        val ALL_MIGRATIONS: Array<Migration> = arrayOf(
            MIGRATION_1_2,
            MIGRATION_2_3,
            MIGRATION_3_4,
            MIGRATION_4_5,
            MIGRATION_5_6,
            MIGRATION_6_7,
            MIGRATION_7_8,
            MIGRATION_8_9,
        )

        @Volatile
        private var instance: AppDatabase? = null

        // A closed instance (a Robolectric test that ended its app) is replaced; the app itself never closes it.
        fun get(context: Context): AppDatabase =
            instance?.takeIf { it.isOpen } ?: synchronized(this) {
                instance?.takeIf { it.isOpen } ?: Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    "accounting.db",
                ).addMigrations(*ALL_MIGRATIONS).build().also { instance = it }
            }
    }
}
