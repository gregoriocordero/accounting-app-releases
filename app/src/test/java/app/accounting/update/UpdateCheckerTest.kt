package app.accounting.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UpdateCheckerTest {

    @Test
    fun parsesTagsWithOrWithoutVPrefixAndPadsMissingParts() {
        assertEquals(listOf(1, 2, 3), UpdateChecker.parseVersion("v1.2.3"))
        assertEquals(listOf(1, 0, 0), UpdateChecker.parseVersion("1"))
        assertEquals(listOf(1, 2, 0), UpdateChecker.parseVersion("v1.2"))
        assertEquals(listOf(1, 0, 0), UpdateChecker.parseVersion("1.0"))
    }

    @Test
    fun rejectsGarbage() {
        listOf("", "v", "x1.0", "1.2.3.4", "1..2", "1.a", "1.-2", "+1.0", "vv1.0", "1.0-beta", "99999999999999").forEach {
            assertNull(it, UpdateChecker.parseVersion(it))
        }
    }

    @Test
    fun comparesNumerically() {
        assertTrue(UpdateChecker.isNewer("v1.10.0", "v1.9.9"))
        assertTrue(UpdateChecker.isNewer("v2.0", "1.9.9"))
        assertTrue(UpdateChecker.isNewer("v1.0.1", "1.0"))
        assertFalse(UpdateChecker.isNewer("1.0", "1.0.0"))
        assertFalse(UpdateChecker.isNewer("v1.9.9", "v1.10.0"))
    }

    @Test
    fun aNewerMajorVersionIsNewer() {
        assertTrue(UpdateChecker.isNewer("v3.0.0", "2.5.2"))
        assertFalse(UpdateChecker.isNewer("v2.5.2", "2.5.2"))
    }

    @Test
    fun garbageIsNeverNewer() {
        assertFalse(UpdateChecker.isNewer("latest", "1.0"))
        assertFalse(UpdateChecker.isNewer("v2.0.0", "1.x"))
        assertFalse(UpdateChecker.isNewer("", ""))
    }
}
