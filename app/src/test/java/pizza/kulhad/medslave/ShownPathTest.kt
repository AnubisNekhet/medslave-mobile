package pizza.kulhad.medslave

import org.junit.Assert.assertEquals
import org.junit.Test

class ShownPathTest {
    @Test
    fun deckNameLeadsOnce() {
        assertEquals("Main › Anatomy", underName("Main", "Anatomy"))
        assertEquals("Main", underName("Main", "Main"))
        assertEquals("Main › Anatomy", underName("Main", "Main › Anatomy"))
        assertEquals("Main › Mainz", underName("Main", "Mainz"))
    }
}
