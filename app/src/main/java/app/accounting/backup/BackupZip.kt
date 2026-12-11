package app.accounting.backup

import app.accounting.data.AccountingRepository
import app.accounting.importer.RulesCsv
import java.io.ByteArrayInputStream
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** The backup file: a zip with the xlsx backup and the rules as a csv that Import can read. */
object BackupZip {
    const val XLSX_ENTRY = "accounting-backup.xlsx"
    const val RULES_ENTRY = "rules.csv"
    const val ZIP_MIME = "application/zip"

    /** Writes the backup to [out]. Does not close [out]: the caller owns it. */
    suspend fun write(out: OutputStream, repository: AccountingRepository, appVersion: String, created: String): BackupData {
        val data = repository.exportBackup(appVersion, created)
        val rules = repository.currentRules()
        val zip = ZipOutputStream(out)
        zip.putNextEntry(ZipEntry(XLSX_ENTRY))
        BackupXlsx.write(zip, data)
        zip.closeEntry()
        zip.putNextEntry(ZipEntry(RULES_ENTRY))
        zip.write(RulesCsv.write(rules).toByteArray(Charsets.UTF_8))
        zip.closeEntry()
        zip.finish()
        return data
    }

    /**
     * Reads a backup zip, or a plain xlsx backup from an older version. Throws [BackupFormatException] like [BackupXlsx.read].
     */
    fun read(input: InputStream, currentDatabaseVersion: Int): BackupData {
        val all = input.readBytes()
        // An .xlsx is itself a zip, so the entry name tells them apart.
        val xlsx = ZipInputStream(ByteArrayInputStream(all)).use { zip ->
            generateSequence { zip.nextEntry }.firstOrNull { it.name == XLSX_ENTRY }?.let { zip.readBytes() }
        }
        return BackupXlsx.read(ByteArrayInputStream(xlsx ?: all), currentDatabaseVersion)
    }
}
