package app.accounting.update

import org.junit.Assert.assertEquals
import org.junit.Test

/** The What's new rule and the version name (plain JVM). Codes are major*10000 + minor*100 + patch. */
class WhatsNewRuleTest {

    private val all = setOf(30000L, 30001L, 30002L)

    @Test
    fun versionCodeReadsAsVersionName() {
        assertEquals("3.0.1", WhatsNew.versionName(30001))
        assertEquals("2.5.12", WhatsNew.versionName(20512))
        assertEquals("10.0.0", WhatsNew.versionName(100000))
    }

    @Test
    fun anUpdateShowsOnlyTheInstalledVersion() {
        assertEquals(listOf(30001L), WhatsNew.pending(stored = 30000, installed = 30001, newInstall = false, available = all))
    }

    @Test
    fun aSkippedVersionShowsEveryVersionAboveTheStoredOneNewestFirst() {
        assertEquals(listOf(30002L, 30001L), WhatsNew.pending(stored = 30000, installed = 30002, newInstall = false, available = all))
    }

    @Test
    fun aVersionWithoutTextIsSkipped() {
        assertEquals(listOf(30002L), WhatsNew.pending(stored = 30000, installed = 30002, newInstall = false, available = setOf(30000L, 30002L)))
    }

    @Test
    fun noTextForTheInstalledVersionShowsNothing() {
        assertEquals(emptyList<Long>(), WhatsNew.pending(stored = null, installed = 30003, newInstall = false, available = all))
        assertEquals(listOf(30002L, 30001L), WhatsNew.pending(stored = 30000, installed = 30003, newInstall = false, available = all))
    }

    @Test
    fun aNewInstallationShowsNothing() {
        assertEquals(emptyList<Long>(), WhatsNew.pending(stored = null, installed = 30001, newInstall = true, available = all))
    }

    @Test
    fun aMissingKeyOnAnUpdateShowsTheInstalledVersionOnly() {
        assertEquals(listOf(30001L), WhatsNew.pending(stored = null, installed = 30001, newInstall = false, available = all))
    }

    @Test
    fun anEqualOrHigherStoredCodeShowsNothing() {
        assertEquals(emptyList<Long>(), WhatsNew.pending(stored = 30001, installed = 30001, newInstall = false, available = all))
        assertEquals(emptyList<Long>(), WhatsNew.pending(stored = 30002, installed = 30001, newInstall = false, available = all))
    }
}
