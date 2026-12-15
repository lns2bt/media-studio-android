package dev.bit.media

internal data class Transfer(val percent: Int?, val detail: String) {
    companion object {
        const val TEMPLATE = "download:TRANSFER:%(progress._percent_str)s|%(progress._downloaded_bytes_str)s|" +
            "%(progress._speed_str)s|%(progress.eta)s"

        fun parse(line: String): Transfer {
            val parts = line.removePrefix("TRANSFER:").split('|')
            fun field(i: Int) = parts.getOrNull(i)?.trim()?.takeIf {
                it.length in 1..30 && it.any(Char::isDigit)
            }
            val pct = field(0)?.removeSuffix("%")?.toDoubleOrNull()?.toInt()?.coerceIn(0, 100)
            val eta = field(3)?.toIntOrNull()?.takeIf { it > 0 }?.let { "≈ ${FormTime.format(it)} left" }
            return Transfer(pct, listOfNotNull(field(1), field(2), eta).joinToString(" · "))
        }
    }
}
