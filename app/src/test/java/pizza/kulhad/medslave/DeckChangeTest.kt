package pizza.kulhad.medslave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DeckChangeTest {
    private val a = Have("1", "https://e.com/a.apkg", setOf(1L, 2L, 3L))
    private val b = Have("2", null, setOf(10L, 11L, 12L))

    @Test fun theSameLinkUpdatesItsDeckEvenWhenMostNotesAreNew() {
        assertEquals("1", updateTarget("https://e.com/a.apkg", setOf(1L, 20L, 21L, 22L), listOf(a, b))?.id)
    }

    @Test fun anotherLinkUpdatesTheDeckHoldingMostOfItsNotes() {
        assertEquals("2", updateTarget("https://e.com/b.apkg", setOf(10L, 11L, 30L), listOf(a, b))?.id)
        assertNull(updateTarget("https://e.com/b.apkg", setOf(10L, 30L, 31L), listOf(a, b)))
    }

    @Test fun anotherAccentIsNoChange() {
        assertTrue(sameFields("<span style=\"color: rgb(var(--ctp-red))\">x</span>", "<span style=\"color: rgb(var(--ctp-teal))\">x</span>"))
        assertFalse(sameFields("<span>x</span>", "<span>y</span>"))
    }

    @Test fun previewsLeaveOutMcqOptionsAndUseAnOcclusionsHeader() {
        assertEquals("Why?", preview("b", listOf("Why?<ol class=\"mcq\" type=\"A\"><li class=\"mcq-o\">no</li></ol>")))
        assertEquals("Heart", preview("o", listOf("[[rect::1,2]]", "Heart")))
    }
}
