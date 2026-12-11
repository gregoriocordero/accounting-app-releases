package app.accounting

import android.app.Application
import app.accounting.data.AccountingRepository
import app.accounting.data.AppDatabase
import app.accounting.backup.AutoBackup
import app.accounting.data.DatabaseBackup

class AccountingApp : Application() {
    val repository by lazy { AccountingRepository(AppDatabase.get(this)) }

    override fun onCreate() {
        super.onCreate()
        // Must run before the repository opens the database.
        DatabaseBackup.backupBeforeUpdate(this)
        // A force stop can drop the scheduled job, so check it at every start.
        AutoBackup.ensureScheduled(this)
    }
}
