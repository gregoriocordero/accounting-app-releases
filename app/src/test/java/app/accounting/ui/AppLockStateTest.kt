package app.accounting.ui

import org.junit.After
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The app lock state: a new process starts locked, a short leave keeps the unlock, a longer one locks again. */
class AppLockStateTest {

    @Before
    fun setUp() = AppLockState.reset()

    @After
    fun tearDown() = AppLockState.reset()

    @Test
    fun startsLocked() {
        assertFalse(AppLockState.unlocked)
    }

    @Test
    fun unlockUnlocks() {
        AppLockState.unlock()
        assertTrue(AppLockState.unlocked)
    }

    @Test
    fun leavingForUpToAMinuteKeepsTheUnlock() {
        AppLockState.unlock()
        AppLockState.onStop(now = 1_000L)
        AppLockState.onStart(now = 1_000L + AppLockState.GRACE_MILLIS)
        assertTrue(AppLockState.unlocked)
    }

    @Test
    fun leavingForMoreThanAMinuteLocks() {
        AppLockState.unlock()
        AppLockState.onStop(now = 1_000L)
        AppLockState.onStart(now = 1_000L + AppLockState.GRACE_MILLIS + 1)
        assertFalse(AppLockState.unlocked)
    }

    @Test
    fun startWithoutStopChangesNothing() {
        AppLockState.unlock()
        AppLockState.onStart(now = 500_000L)
        assertTrue(AppLockState.unlocked)
    }
}
