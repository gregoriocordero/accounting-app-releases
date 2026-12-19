package app.accounting.move

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The move notice rule and the 3.0.0 check (plain JVM, no dates from the phone). Times are milliseconds. */
class MoveNoticeTest {

    private val day = 24L * 60 * 60 * 1000
    private val now = 1_000 * day

    @Test
    fun installedAndDoneIsDoneAtEveryStart() {
        assertEquals(MoveNotice.DONE, MoveState.decide(installed = true, done = true, lastAnswered = 0L, now = now))
        assertEquals(MoveNotice.DONE, MoveState.decide(installed = true, done = true, lastAnswered = now, now = now))
    }

    @Test
    fun installedNotDoneIsInstalledWhateverTheAnswerDate() {
        assertEquals(MoveNotice.INSTALLED, MoveState.decide(installed = true, done = false, lastAnswered = 0L, now = now))
        assertEquals(MoveNotice.INSTALLED, MoveState.decide(installed = true, done = false, lastAnswered = now, now = now))
    }

    @Test
    fun notInstalledShowsAtTheFirstStart() {
        assertEquals(MoveNotice.NOT_INSTALLED, MoveState.decide(installed = false, done = false, lastAnswered = 0L, now = now))
    }

    @Test
    fun notInstalledWaitsSevenDaysAfterAnAnswer() {
        assertEquals(MoveNotice.NONE, MoveState.decide(false, false, lastAnswered = now - 6 * day, now = now))
        assertEquals(MoveNotice.NOT_INSTALLED, MoveState.decide(false, false, lastAnswered = now - 7 * day, now = now))
        assertEquals(MoveNotice.NOT_INSTALLED, MoveState.decide(false, false, lastAnswered = now - 8 * day, now = now))
    }

    @Test
    fun doneButUninstalledFollowsTheNotInstalledRule() {
        assertEquals(MoveNotice.NOT_INSTALLED, MoveState.decide(installed = false, done = true, lastAnswered = 0L, now = now))
        assertEquals(MoveNotice.NONE, MoveState.decide(installed = false, done = true, lastAnswered = now - day, now = now))
    }

    @Test
    fun versionThreeAndLaterInstallTheNewApp() {
        assertTrue(MoveState.installsNewApp("v3.0.0"))
        assertTrue(MoveState.installsNewApp("3.0"))
        assertTrue(MoveState.installsNewApp("v10.0.0"))
        assertFalse(MoveState.installsNewApp("v2.5.2"))
        assertFalse(MoveState.installsNewApp("latest"))
        assertFalse(MoveState.installsNewApp(""))
    }
}
