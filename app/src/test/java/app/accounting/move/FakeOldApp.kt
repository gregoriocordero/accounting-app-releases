package app.accounting.move

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.database.Cursor
import android.net.Uri
import android.os.Bundle
import android.os.ParcelFileDescriptor
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import java.io.File
import java.io.FileNotFoundException

/** The previous app's move provider, for Robolectric: it answers with the settings and backup bytes the test sets. */
class FakeOldProvider : ContentProvider() {
    override fun onCreate() = true

    override fun call(method: String, arg: String?, extras: Bundle?): Bundle? {
        FakeOldApp.calls += method
        return if (method == "settings") FakeOldApp.settings else null
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        val bytes = FakeOldApp.backup ?: throw FileNotFoundException("no backup set")
        val file = File.createTempFile("old-backup", ".zip", context!!.cacheDir)
        file.writeBytes(bytes)
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun query(uri: Uri, projection: Array<out String>?, selection: String?, selectionArgs: Array<out String>?, sortOrder: String?): Cursor? = null
    override fun getType(uri: Uri): String? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = 0
}

/** What the fake previous app gives: set by each test, cleared before it. */
object FakeOldApp {
    val SIGNATURE = byteArrayOf(1, 2, 3)
    var settings: Bundle? = null
    var backup: ByteArray? = null
    val calls = mutableListOf<String>()

    /** This app, as the new one: Robolectric runs as app.accounting. */
    const val NEW_PACKAGE = "io.github.gregoriocordero.accounting"

    /** Registers the provider, pretends to be the new app and clears what the earlier test left. */
    fun setUp() {
        Robolectric.setupContentProvider(FakeOldProvider::class.java, OldApp.PACKAGE + ".move")
        OldApp.ownPackage = NEW_PACKAGE
        settings = null
        backup = null
        calls.clear()
    }

    fun tearDown() {
        OldApp.ownPackage = null
    }

    /** Installs the previous app with [versionCode] and [signature], and this app with the matching signature. */
    @Suppress("DEPRECATION")
    fun install(context: Context, versionCode: Long, signature: ByteArray = SIGNATURE) {
        val pm = shadowOf(context.packageManager)
        pm.installPackage(PackageInfo().apply {
            packageName = OldApp.PACKAGE
            longVersionCode = versionCode
            signatures = arrayOf(Signature(signature))
        })
        pm.installPackage(PackageInfo().apply {
            packageName = NEW_PACKAGE
            longVersionCode = 1
            signatures = arrayOf(Signature(SIGNATURE))
        })
    }
}
