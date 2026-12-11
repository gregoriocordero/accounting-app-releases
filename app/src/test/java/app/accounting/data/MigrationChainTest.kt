package app.accounting.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** Fails when AppDatabase gets a new version without a migration from every older version. */
class MigrationChainTest {
    @Test
    fun migrationChainReachesCurrentVersionFromEveryOlderVersion() {
        val current = AppDatabase.VERSION
        assertEquals(7, current)
        val byStart = AppDatabase.ALL_MIGRATIONS.associateBy { it.startVersion }
        for (from in 1 until current) {
            var version = from
            while (version < current) {
                val step = byStart[version]
                    ?: throw AssertionError("No migration from version $version (needed to open version $from as $current)")
                assertTrue("Migration $version -> ${step.endVersion} does not move forward", step.endVersion > version)
                version = step.endVersion
            }
            assertEquals("Migration chain from $from ends at the wrong version", current, version)
        }
    }
}
