package app.accounting

import android.graphics.drawable.AdaptiveIconDrawable
import androidx.core.content.ContextCompat
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The launcher icon is wired in the manifest and is an adaptive icon with a monochrome layer. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class LauncherIconTest {

    private val context = ApplicationProvider.getApplicationContext<AccountingApp>()

    @Test
    fun manifestUsesLauncherIcon() {
        assertEquals(R.mipmap.ic_launcher, context.applicationInfo.icon)
    }

    @Test
    fun launcherIconIsAdaptiveWithMonochromeLayer() {
        val drawable = ContextCompat.getDrawable(context, R.mipmap.ic_launcher)
        assertTrue(drawable is AdaptiveIconDrawable)
        val icon = drawable as AdaptiveIconDrawable
        assertNotNull(icon.background)
        assertNotNull(icon.foreground)
        assertNotNull(icon.monochrome)
    }
}
