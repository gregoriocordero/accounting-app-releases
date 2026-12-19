package app.accounting.move

import android.content.Context
import android.os.Bundle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The previous app's state and the settings it hands over, on Robolectric. Synthetic values only. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36])
class OldAppTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Before
    fun setUp() {
        FakeOldApp.setUp()
        listOf("settings", "trends", "market_symbols", "auto_backup", "updates", "tutorial").forEach {
            context.getSharedPreferences(it, Context.MODE_PRIVATE).edit().clear().commit()
        }
    }

    @After
    fun tearDown() {
        FakeOldApp.tearDown()
    }

    @Test
    fun stateIsNoneWhenThePreviousAppIsNotInstalled() {
        assertEquals(OldAppState.NONE, OldApp.state(context))
    }

    @Test
    fun stateIsNoneInThePreviousAppItself() {
        FakeOldApp.install(context, versionCode = 20502)
        OldApp.ownPackage = OldApp.PACKAGE
        assertEquals(OldAppState.NONE, OldApp.state(context))
    }

    @Test
    fun stateIsTooOldBelowVersion20502() {
        FakeOldApp.install(context, versionCode = 20501)
        assertEquals(OldAppState.TOO_OLD, OldApp.state(context))
    }

    @Test
    fun stateIsReadyFromVersion20502WithTheSameSignature() {
        FakeOldApp.install(context, versionCode = 20502)
        assertEquals(OldAppState.READY, OldApp.state(context))
    }

    @Test
    fun stateIsNoneWhenTheSignatureDiffers() {
        FakeOldApp.install(context, versionCode = 20502, signature = byteArrayOf(9, 9))
        assertEquals(OldAppState.NONE, OldApp.state(context))
    }

    @Test
    fun applySettingsWritesBooleansAndStringsOfTheThreeFilesOnly() {
        val bundle = Bundle().apply {
            putBundle("settings", Bundle().apply {
                putBoolean("app_lock", true)
                putString("chosen", "dark")
                putInt("number", 3)
            })
            putBundle("trends", Bundle().apply { putBoolean("trend_flag", true) })
            putBundle("market_symbols", Bundle().apply { putString("symbol", "SYN") })
            putBundle("auto_backup", Bundle().apply { putString("uri", "content://synthetic") })
            putBundle("updates", Bundle().apply { putString("skip", "v9.9.9") })
            putBundle("tutorial", Bundle().apply { putBoolean("done", true) })
            putBundle("db_guard", Bundle().apply { putBoolean("flag", true) })
        }

        OldApp.applySettings(context, bundle)

        val settings = context.getSharedPreferences("settings", Context.MODE_PRIVATE)
        assertTrue(settings.getBoolean("app_lock", false))
        assertEquals("dark", settings.getString("chosen", null))
        assertFalse(settings.contains("number"))
        assertTrue(context.getSharedPreferences("trends", Context.MODE_PRIVATE).getBoolean("trend_flag", false))
        assertEquals("SYN", context.getSharedPreferences("market_symbols", Context.MODE_PRIVATE).getString("symbol", null))
        assertNull(context.getSharedPreferences("auto_backup", Context.MODE_PRIVATE).getString("uri", null))
        assertNull(context.getSharedPreferences("updates", Context.MODE_PRIVATE).getString("skip", null))
        assertFalse(context.getSharedPreferences("tutorial", Context.MODE_PRIVATE).contains("done"))
        assertFalse(context.getSharedPreferences("db_guard", Context.MODE_PRIVATE).contains("flag"))
    }
}
