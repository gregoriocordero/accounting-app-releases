package app.accounting

import android.content.ComponentName
import android.content.pm.ActivityInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** MainActivity is locked to portrait in the manifest, so a phone lying on its side stays upright. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class ManifestOrientationTest {

    @Test
    fun mainActivityIsPortraitOnly() {
        val context = ApplicationProvider.getApplicationContext<AccountingApp>()
        val info = context.packageManager.getActivityInfo(
            ComponentName(context, MainActivity::class.java),
            0,
        )
        assertEquals(ActivityInfo.SCREEN_ORIENTATION_PORTRAIT, info.screenOrientation)
    }
}
