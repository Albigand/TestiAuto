package com.testiauto.lyrics

import org.junit.Assert.assertEquals
import org.junit.Test

class LrcParserTest {

    @Test
    fun parsesTimesAndText() {
        val lines = LrcParser.parse(
            """
            [ar:Artista]
            [00:01.50] Prima riga
            [00:03.250]Seconda riga
            [01:02] Terza
            """.trimIndent()
        )
        assertEquals(listOf(1_500L, 3_250L, 62_000L), lines.map { it.timeMs })
        assertEquals(listOf("Prima riga", "Seconda riga", "Terza"), lines.map { it.text })
    }

    @Test
    fun repeatedTimestampsAreSorted() {
        val lines = LrcParser.parse("[00:10.00][00:30.00] Ritornello\n[00:20.00] Strofa")
        assertEquals(listOf("Ritornello", "Strofa", "Ritornello"), lines.map { it.text })
    }

    @Test
    fun offsetAndWordTagsAreHandled() {
        val lines = LrcParser.parse("[offset:+500]\n[00:02.00] <00:02.00>Ciao <00:02.40>mondo")
        assertEquals(1_500L, lines.single().timeMs)
        assertEquals("Ciao mondo", lines.single().text)
    }

    @Test
    fun indexAtFindsCurrentLine() {
        val lines = listOf(LyricLine(1_000, "a"), LyricLine(2_000, "b"), LyricLine(3_000, "c"))
        assertEquals(-1, LrcParser.indexAt(lines, 500))
        assertEquals(0, LrcParser.indexAt(lines, 1_000))
        assertEquals(1, LrcParser.indexAt(lines, 2_999))
        assertEquals(2, LrcParser.indexAt(lines, 99_000))
    }

    @Test
    fun titleCleaning() {
        assertEquals("Here Comes the Sun", TitleCleaner.clean("Here Comes the Sun - Remastered 2009"))
        assertEquals("Stay", TitleCleaner.clean("Stay (with Justin Bieber)"))
        assertEquals("Bello", TitleCleaner.clean("Bello (feat. Qualcuno)"))
        assertEquals("Artista A", TitleCleaner.mainArtist("Artista A, Artista B"))
    }
}
