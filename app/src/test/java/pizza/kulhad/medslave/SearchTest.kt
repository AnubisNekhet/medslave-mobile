package pizza.kulhad.medslave

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchTest {
    private val heart = Doc("the heart has four chambers", "cards::anatomy::thorax", "anatomy::thorax", listOf("cardio::heart", "neet"))
    private val liver = Doc("the liver makes bile", "cards::anatomy::abdomen", "anatomy::abdomen", emptyList())
    private val drug = Doc("aspirin blocks cox-1 (irreversibly)", "pharma::cvs", "cvs", listOf("cardio"))
    private fun hits(q: String) = listOf(heart, liver, drug).filter { parseQuery(q)?.ok(it) ?: true }

    @Test fun emptyMatchesEverything() {
        assertNull(parseQuery("   "))
        assertEquals(3, hits("").size)
    }

    @Test fun wordsAreAllNeededAnyCase() {
        assertEquals(listOf(heart), hits("HEART chambers"))
        assertEquals(emptyList<Doc>(), hits("heart bile"))
    }

    @Test fun phrasesNegationAndOr() {
        assertEquals(listOf(heart), hits("\"four chambers\""))
        assertEquals(emptyList<Doc>(), hits("\"chambers four\""))
        assertEquals(listOf(liver, drug), hits("-heart"))
        assertEquals(listOf(heart, liver), hits("heart or bile"))
        assertEquals(listOf(liver), hits("the (bile or chambers) -heart"))
    }

    @Test fun wildcards() {
        assertEquals(listOf(heart), hits("cham*s"))
        assertEquals(listOf(liver), hits("b_le"))
        assertEquals(listOf(drug), hits("cox-1"))
        assertEquals(listOf(drug), hits("(irreversibly)"))
    }

    @Test fun decksByFullNameOrPath() {
        assertEquals(listOf(heart, liver), hits("deck:cards::anatomy"))
        assertEquals(listOf(heart, liver), hits("deck::anatomy"))
        assertEquals(listOf(heart), hits("deck:anatomy::thor*"))
        assertEquals(listOf(drug), hits("-deck:anatomy"))
        assertEquals(emptyList<Doc>(), hits("deck:anat"))
        assertEquals(listOf(drug), hits("deck:\"PHARMA\""))
    }

    @Test fun tagsAndTheirChildren() {
        assertEquals(listOf(heart, drug), hits("tag:cardio"))
        assertEquals(listOf(heart), hits("tag::cardio::heart"))
        assertEquals(listOf(liver), hits("tag:none"))
        assertEquals(listOf(liver, drug), hits("-tag:neet"))
        assertEquals(emptyList<Doc>(), hits("tag:card"))
    }

    @Test fun strayBracketsAndDashesDontBreak() {
        assertEquals(3, hits(")( ").size)
        assertEquals(listOf(heart), hits("(heart"))
    }

    @Test fun textLeavesHtmlAndClozesOut() {
        assertEquals("the heart & lungs are in the thorax hint", searchText("<b>The</b> heart&nbsp;&amp; lungs<br>are in {{c1::the thorax::hint}}"))
    }

    @Test fun pickedDecksAndTags() {
        val dp = listOf("0" to false, "0/Anatomy" to true, "0/Anatomy › Thorax" to false)
        assertTrue(deckPicked("0/Physiology", dp))
        assertFalse(deckPicked("0/Anatomy › Abdomen", dp))
        assertTrue(deckPicked("0/Anatomy › Thorax", dp))
        assertFalse(deckPicked("1/Anatomy", dp))
        assertTrue(deckPicked("1/Anatomy", listOf("0" to true)))
        val tp = listOf("cardio" to false, "cardio::ecg" to true)
        assertTrue(tagsPicked(listOf("cardio::heart"), tp))
        assertFalse(tagsPicked(listOf("cardio::heart", "cardio::ecg"), tp))
        assertFalse(tagsPicked(emptyList(), tp))
        assertTrue(tagsPicked(emptyList(), listOf("cardio" to true)))
        assertTrue(tagsPicked(listOf("cardio::ecg::lead"), listOf("cardio" to true, "cardio::ecg" to false)))
        assertTrue(underDeck("0/Anatomy › Thorax", "0"))
        assertTrue(underDeck("0/Anatomy › Thorax", "0/Anatomy"))
        assertFalse(underDeck("0/Anatomy2", "0/Anatomy"))
        assertFalse(underDeck("1/Anatomy", "0"))
        assertTrue(underTag(listOf("cardio::heart"), "cardio"))
        assertFalse(underTag(listOf("cardiology"), "cardio"))
    }

    @Test fun globsBecomeLikePatterns() {
        assertEquals("%cham%s%", likeOf("cham*s"))
        assertEquals("%b_le%", likeOf("b_le"))
        assertEquals("%50\\%%", likeOf("50%"))
        assertEquals("%a*b%", likeOf("a\\*b"))
        assertEquals("%a\\_b%", likeOf("a\\_b"))
    }

    @Test fun onlyRequiredWordsGoToSql() {
        assertEquals(listOf("%heart%", "%x y%"), needed(parseQuery("heart -bile (a or b) \"x y\" deck:a")))
        assertEquals(emptyList<String>(), needed(parseQuery("heart or bile")))
        assertFalse(usesText(parseQuery("deck:a -tag:b")))
        assertTrue(usesText(parseQuery("deck:a -bile")))
    }
}
