package com.testiauto.lyrics

/** Una riga di testo con il momento (in ms dall'inizio del brano) in cui viene cantata. */
data class LyricLine(val timeMs: Long, val text: String)

sealed interface Lyrics {
    /** Testo con i tempi: scorre insieme alla canzone. */
    data class Synced(val lines: List<LyricLine>) : Lyrics

    /** Solo testo, senza tempi: scorre in proporzione alla durata. */
    data class Plain(val lines: List<String>) : Lyrics

    data object Instrumental : Lyrics
}
