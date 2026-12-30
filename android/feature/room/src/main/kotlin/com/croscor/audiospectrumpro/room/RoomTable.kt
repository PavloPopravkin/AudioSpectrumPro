package com.croscor.audiospectrumpro.room

import java.text.BreakIterator
import java.util.Locale

/** The numbers of a measurement as a CSV file, with a point as decimal mark and English headings for other programs. */
internal object RoomTable {
    private val forbidden = Regex("""[/\\:?%*|"<>\n\r\u000B\u000C\u0085\u2028\u2029]""")

    fun csv(measurement: RoomMeasurement): String {
        val rows = measurement.bands.map { band ->
            listOf(number(band.hz, 0), number(band.seconds, 2), band.basis?.name.orEmpty(), number(band.range, 1), number(band.bend.takeIf { band.seconds != null }, 1))
        }
        val heading = listOf("Frequency (Hz)", "RT60 (s)", "From", "Above noise (dB)", "Non-linearity (permille)")
        return (listOf(heading) + rows).joinToString("") { it.joinToString(",") + "\r\n" }
    }

    fun fileName(name: String): String {
        val safe = name.replace(forbidden, "-")
        // A file name may take 255 bytes; one emoji alone can take 25.
        val letters = BreakIterator.getCharacterInstance(Locale.ROOT).apply { setText(safe) }
        var end = safe.length
        while (end > 0 && safe.substring(0, end).toByteArray().size > 200) end = letters.preceding(end)
        return "RT60 ${safe.substring(0, end)}.csv"
    }

    private fun number(value: Double?, digits: Int) = if (value == null) "" else String.format(Locale.ROOT, "%.${digits}f", value)
}
