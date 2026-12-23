package com.testiauto.lyrics

/**
 * Legge il formato LRC, quello dei testi sincronizzati:
 *
 *     [00:12.34] Prima riga
 *     [00:15.80][01:02.10] Ritornello ripetuto
 */
object LrcParser {

    private val TIME_TAG = Regex("""\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?\]""")
    private val OFFSET_TAG = Regex("""\[offset:\s*([+-]?\d+)\s*\]""", RegexOption.IGNORE_CASE)
    private val WORD_TAG = Regex("""<\d{1,3}:\d{1,2}(?:[.:]\d{1,3})?>""")

    fun parse(lrc: String): List<LyricLine> {
        // Nel formato LRC un offset positivo fa comparire il testo prima.
        val offset = OFFSET_TAG.find(lrc)?.groupValues?.get(1)?.toLongOrNull() ?: 0L
        val result = ArrayList<LyricLine>()
        for (raw in lrc.lineSequence()) {
            val line = raw.trim()
            if (!line.startsWith("[")) continue
            val times = ArrayList<Long>()
            var position = 0
            while (true) {
                val match = TIME_TAG.find(line, position) ?: break
                if (match.range.first != position) break
                val minutes = match.groupValues[1].toLong()
                val seconds = match.groupValues[2].toLong()
                val fraction = match.groupValues[3]
                val millis = when (fraction.length) {
                    0 -> 0L
                    1 -> fraction.toLong() * 100
                    2 -> fraction.toLong() * 10
                    else -> fraction.toLong()
                }
                times += minutes * 60_000 + seconds * 1_000 + millis
                position = match.range.last + 1
            }
            if (times.isEmpty()) continue
            val text = WORD_TAG.replace(line.substring(position), "").trim()
            for (t in times) result += LyricLine((t - offset).coerceAtLeast(0L), text)
        }
        result.sortBy { it.timeMs }
        return result
    }

    /** Indice dell'ultima riga già iniziata alla posizione data, oppure -1 se non ne è iniziata nessuna. */
    fun indexAt(lines: List<LyricLine>, positionMs: Long): Int {
        var low = 0
        var high = lines.size - 1
        var answer = -1
        while (low <= high) {
            val mid = (low + high) ushr 1
            if (lines[mid].timeMs <= positionMs) {
                answer = mid
                low = mid + 1
            } else {
                high = mid - 1
            }
        }
        return answer
    }
}
