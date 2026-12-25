package app.multidrive

import app.multidrive.lock.Hashed
import app.multidrive.lock.LockMethod
import app.multidrive.lock.MAX_WAIT_MS
import app.multidrive.lock.extendPattern
import app.multidrive.lock.waitAfter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LockTest {
    @Test
    fun `a stored hash matches only its own secret and is salted`() {
        val stored = Hashed.of("correct horse")
        assertTrue(stored.matches("correct horse"))
        assertFalse(stored.matches("correct Horse"))
        assertNotEquals(stored.hash, Hashed.of("correct horse").hash)
    }

    @Test
    fun `secrets have a minimum shape`() {
        assertNull(LockMethod.Pin.problem("0000"))
        assertNotNull(LockMethod.Pin.problem("123"))
        assertNotNull(LockMethod.Pin.problem("12a4"))
        assertNull(LockMethod.Password.problem("abcdef"))
        assertNotNull(LockMethod.Password.problem("abcde"))
        assertNull(LockMethod.Pattern.problem("0125"))
        assertNotNull(LockMethod.Pattern.problem("012"))
    }

    @Test
    fun `repeated wrong tries wait longer, up to a limit`() {
        assertEquals(0L, waitAfter(4))
        assertEquals(30_000L, waitAfter(5))
        assertEquals(60_000L, waitAfter(6))
        assertEquals(MAX_WAIT_MS, waitAfter(1000))
    }

    @Test
    fun `a line over an unused dot picks it up`() {
        assertEquals(listOf(0, 1, 2), extendPattern(listOf(0), 2))
        assertEquals(listOf(0, 4, 8), extendPattern(listOf(0), 8))
        assertEquals(listOf(0, 5), extendPattern(listOf(0), 5))
        assertEquals(listOf(1, 0, 2), extendPattern(listOf(1, 0), 2))
        assertEquals(listOf(3, 4), extendPattern(listOf(3, 4), 3))
    }
}
