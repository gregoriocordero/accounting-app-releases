package app.accounting.move

import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import androidx.annotation.VisibleForTesting
import androidx.core.content.pm.PackageInfoCompat
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.IOException
import java.io.InputStream

enum class OldAppState { NONE, TOO_OLD, READY }

/**
 * The previous app (`app.accounting`, same signing key) and its move provider. The provider refuses callers that are
 * not signed with the same key. Nothing here changes the previous app's data.
 */
object OldApp {
    const val PACKAGE = "app.accounting"
    /** The first version with the move provider (2.5.2). */
    const val MIN_VERSION_CODE = 20502L

    private val AUTHORITY = Uri.parse("content://$PACKAGE.move")
    private val BACKUP = Uri.parse("content://$PACKAGE.move/backup")
    private val FILES = listOf("settings", "trends", "market_symbols")

    /** Tests set this: Robolectric runs as app.accounting, so a test pretends to be the new app. */
    @VisibleForTesting
    var ownPackage: String? = null

    fun state(context: Context): OldAppState {
        val own = ownPackage ?: context.packageName
        if (own == PACKAGE) return OldAppState.NONE
        val pm = context.packageManager
        val info = try {
            pm.getPackageInfo(PACKAGE, 0)
        } catch (e: PackageManager.NameNotFoundException) {
            return OldAppState.NONE
        }
        if (pm.checkSignatures(own, PACKAGE) != PackageManager.SIGNATURE_MATCH) return OldAppState.NONE
        return if (PackageInfoCompat.getLongVersionCode(info) < MIN_VERSION_CODE) OldAppState.TOO_OLD else OldAppState.READY
    }

    /** The settings of the three preferences files: a Bundle per file. */
    suspend fun settings(context: Context): Bundle = withContext(Dispatchers.IO) {
        context.contentResolver.call(AUTHORITY, "settings", null, null) ?: throw IOException("The previous app sent no settings")
    }

    /** The backup zip, the same file as its Export. The caller closes it. */
    suspend fun openBackup(context: Context): InputStream = withContext(Dispatchers.IO) {
        context.contentResolver.openInputStream(BACKUP) ?: throw IOException("The previous app sent no backup")
    }

    /** Writes every Boolean and String value of the three files. Other types and other files are ignored. */
    fun applySettings(context: Context, bundle: Bundle) {
        for (file in FILES) {
            val values = bundle.getBundle(file) ?: continue
            val edit = context.getSharedPreferences(file, Context.MODE_PRIVATE).edit()
            for (key in values.keySet()) {
                when (val value = values.get(key)) {
                    is Boolean -> edit.putBoolean(key, value)
                    is String -> edit.putString(key, value)
                }
            }
            edit.commit()
        }
    }

    /** Tells the previous app that everything arrived. A failure here is ignored: the move is already complete. */
    suspend fun markDone(context: Context) {
        withContext(Dispatchers.IO) {
            try {
                context.contentResolver.call(AUTHORITY, "done", null, null)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Ignored: the previous app keeps its data either way.
            }
        }
    }
}
