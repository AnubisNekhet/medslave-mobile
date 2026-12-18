package pizza.kulhad.medslave

import java.io.File
import java.util.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GifTest {
    @Test
    fun everySevenToTen() {
        val text = List(40) { "c$it" }
        val gifs = List(46) { "g$it" }
        repeat(500) { s ->
            val out = intersperse(text, gifs, Random(s.toLong()))
            assertEquals(text, out.filter { it[0] == 'c' })
            val at = out.indices.filter { out[it][0] == 'g' }
            assertTrue(at.first() in 2..7)
            at.zipWithNext { a, b -> assertTrue(b - a in 7..10) }
            assertEquals(at.size, at.map { out[it] }.toSet().size)
            assertTrue(at.size in 4..7)
        }
    }

    @Test
    fun shortOrEmpty() {
        assertEquals(listOf("a"), intersperse(listOf("a"), listOf("g"), Random(1)))
        assertEquals(List(30) { it }, intersperse(List(30) { it }, emptyList(), Random(1)))
    }

    @Test
    fun everyGifIsThere() {
        val ids = Regex("\"gifs\":\\[(\\[.*?])]").find(File("src/main/assets/reels.json").readText())!!.groupValues[1]
            .let { Regex("\\[(\\d+),").findAll(it).map { m -> m.groupValues[1] + ".webp" }.toSet() }
        assertEquals(ids, File("src/main/assets/gifs").list()!!.toSet())
        assertEquals(46, ids.size)
    }
}
