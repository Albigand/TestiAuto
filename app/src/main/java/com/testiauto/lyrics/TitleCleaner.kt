package com.testiauto.lyrics

/**
 * Spotify spesso aggiunge al titolo cose come " - Remastered 2011" o "(feat. Qualcuno)":
 * per la ricerca di riserva conviene toglierle.
 */
object TitleCleaner {

    private const val VERSION_WORDS =
        "remaster|remastered|version|versione|live|edit|mix|remix|mono|stereo|deluxe|bonus|" +
            "acoustic|acustica|demo|radio|anniversary|explicit|single|from"

    private val FEATURING =
        Regex("""\s*[(\[](feat\.?|ft\.?|featuring|with|con)\s[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)
    private val DASH_SUFFIX =
        Regex("""\s+[-–—]\s+.*\b($VERSION_WORDS)\b.*$""", RegexOption.IGNORE_CASE)
    private val BRACKET_SUFFIX =
        Regex("""\s*[(\[][^)\]]*\b($VERSION_WORDS)\b[^)\]]*[)\]]""", RegexOption.IGNORE_CASE)

    fun clean(title: String): String {
        var result = FEATURING.replace(title, "")
        result = DASH_SUFFIX.replace(result, "")
        result = BRACKET_SUFFIX.replace(result, "")
        return result.trim().ifBlank { title.trim() }
    }

    /** "Artista A, Artista B" oppure "A & B" → "Artista A". */
    fun mainArtist(artist: String): String =
        artist.split(",", " & ", " feat. ", " ft. ", ";", " / ").first().trim()
}
