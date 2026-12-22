package app.accounting.backup

import android.content.ContentProvider
import android.content.ContentValues
import android.net.Uri
import android.os.ParcelFileDescriptor
import org.robolectric.Robolectric
import java.io.File
import java.io.FileNotFoundException

/** Serves one file of the test, as a storage app does; a missing file fails as with a real provider. */
class OneFileProvider : ContentProvider() {
    companion object {
        private const val AUTHORITY = "autobackup.test"
        val URI: Uri = Uri.parse("content://$AUTHORITY/accounting-backup.zip")
        lateinit var file: File

        /** A provider that only streams: no read and write descriptor. */
        var streamsOnly = false

        fun install(target: File) {
            file = target
            streamsOnly = false
            Robolectric.setupContentProvider(OneFileProvider::class.java, AUTHORITY)
        }
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (streamsOnly && mode == "rw") throw UnsupportedOperationException("streams only")
        if (!file.exists()) throw FileNotFoundException("deleted")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.parseMode(mode))
    }

    override fun onCreate() = true
    override fun query(uri: Uri, p: Array<String>?, s: String?, a: Array<String>?, o: String?) = null
    override fun getType(uri: Uri) = BackupZip.ZIP_MIME
    override fun insert(uri: Uri, values: ContentValues?) = null
    override fun delete(uri: Uri, s: String?, a: Array<String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<String>?) = 0
}
