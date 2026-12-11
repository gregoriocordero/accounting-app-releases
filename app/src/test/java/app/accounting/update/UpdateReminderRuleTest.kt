package app.accounting.update

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The weekly reminder rule (plain JVM, no dates from the phone). Times are milliseconds. */
class UpdateReminderRuleTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    @Test
    fun offAndSevenDaysSinceTheLastCheckReminds() {
        assertTrue(UpdateChecker.shouldRemind(now, lastCheck = now - 7 * day, lastReminder = 0L, autoOn = false))
    }

    @Test
    fun offAndSixDaysSinceTheLastCheckDoesNotRemind() {
        assertFalse(UpdateChecker.shouldRemind(now, lastCheck = now - 6 * day, lastReminder = 0L, autoOn = false))
    }

    @Test
    fun theLaterOfCheckAndReminderCounts() {
        // A reminder 2 days ago resets the week, even though the last check was 30 days ago.
        assertFalse(UpdateChecker.shouldRemind(now, lastCheck = now - 30 * day, lastReminder = now - 2 * day, autoOn = false))
        assertTrue(UpdateChecker.shouldRemind(now, lastCheck = now - 30 * day, lastReminder = now - 8 * day, autoOn = false))
    }

    @Test
    fun onNeverReminds() {
        assertFalse(UpdateChecker.shouldRemind(now, lastCheck = now - 30 * day, lastReminder = now - 30 * day, autoOn = true))
    }

    @Test
    fun missingDatesDoNotRemind() {
        assertFalse(UpdateChecker.shouldRemind(now, lastCheck = 0L, lastReminder = 0L, autoOn = false))
    }
}
