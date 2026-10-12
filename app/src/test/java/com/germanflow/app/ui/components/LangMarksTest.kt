package com.germanflow.app.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The mark splitter is the app half of the language contract — the other
 * half is `TAG_RE` in `tools/content/build.py`. These cases pin the shape
 * both sides agree on, plus the failure mode that matters: content is
 * never swallowed because a tag was malformed.
 */
class LangMarksTest {

    @Test
    fun `plain text passes through untouched`() {
        val runs = splitMarks("Ich heiße Jatin und wohne in Berlin.")
        assertEquals(1, runs.size)
        assertEquals("Ich heiße Jatin und wohne in Berlin.", runs[0].text)
        assertNull(runs[0].mark)
    }

    @Test
    fun `a german mark is split out with its inner text`() {
        val runs = splitMarks("heißen means be called — try {{de:Ich heiße Jatin}} today.")
        assertEquals(
            listOf("heißen means be called — try ", "Ich heiße Jatin", " today."),
            runs.map { it.text }
        )
        assertEquals(listOf(null, "de", null), runs.map { it.mark })
    }

    @Test
    fun `a paragraph that is one mark starts with no leading run`() {
        val runs = splitMarks("{{de:zurück}}")
        assertEquals(listOf("zurück"), runs.map { it.text })
        assertEquals(listOf("de"), runs.map { it.mark })
    }

    @Test
    fun `surrounding english keeps its own unmarked runs`() {
        val runs = splitMarks(
            "The ending marks the person: {{de:ich heiße}}, {{de:du heißt}}."
        )
        assertEquals(5, runs.size)
        assertEquals("The ending marks the person: ", runs[0].text)
        assertNull(runs[0].mark)
        assertEquals("ich heiße", runs[1].text)
        assertEquals("de", runs[1].mark)
        assertEquals(", ", runs[2].text)
        assertEquals("du heißt", runs[3].text)
        assertEquals("de", runs[3].mark)
        assertEquals(".", runs[4].text)
    }

    @Test
    fun `whitespace inside the braces is tolerated the same way the validator tolerates it`() {
        val runs = splitMarks("{{ de : zurück }}")
        assertEquals(listOf("zurück"), runs.map { it.text })
        assertEquals(listOf("de"), runs.map { it.mark })
    }

    @Test
    fun `an unterminated tag is shown literally rather than dropped`() {
        val raw = "costs {{de:acht Euro"
        val runs = splitMarks(raw)
        assertEquals(1, runs.size)
        assertEquals(raw, runs[0].text)
        assertNull(runs[0].mark)
    }

    @Test
    fun `an unknown mark keeps its text so nothing goes missing`() {
        val runs = splitMarks("note {{xx:placeholder}} end")
        assertEquals(listOf("note ", "placeholder", " end"), runs.map { it.text })
        assertEquals(listOf(null, "xx", null), runs.map { it.mark })
    }

    @Test
    fun `mark text carries no braces left over`() {
        val rendered = splitMarks("a {{de:b}} c").joinToString("") { it.text }
        assertEquals("a b c", rendered)
        assertTrue("{{" !in rendered)
    }

    @Test
    fun `multiple marks in one paragraph all split`() {
        val runs = splitMarks("{{de:gut}} and {{de:schlecht}} are {{en:opposites}}")
        assertEquals(5, runs.size)
        assertEquals(listOf("de", null, "de", null, "en"), runs.map { it.mark })
    }
}
