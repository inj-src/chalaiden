package com.chalaiden.app.ocr

/**
 * Decides when the number in view is taken: the last [count] reads of it agree. Live OCR rarely reads
 * the same 11 digits twice in a row (one frame takes a 6 for an 8, the next a 1 for a 7), so the reads
 * are not required to match. Instead each position is decided by vote ([consensus]), and the vote is
 * only trusted when every read is within a digit or two of it, so two different numbers alternating in
 * view (panning across a card) are never spliced into one, and after a pan all [count] reads are of
 * the new number.
 *
 * It counts reads, not time, so a fast phone takes the number quickly and a slow one still gets there.
 * A frame with no number at all is forgiven for [graceMillis], as OCR drops a number now and then even
 * when it is in view; longer than that and the count starts over.
 */
class Steady(private val count: Int = READS, private val graceMillis: Long = NumberAnalyzer.FRESH_MILLIS) {
    private class Read(val number: String, val at: Long)

    private val reads = ArrayDeque<Read>()

    /** One frame's read at [now], [seen] null when it had no number. The number to take once one has held, else null. */
    fun feed(seen: String?, now: Long): String? {
        if (reads.isNotEmpty() && now - reads.last().at > graceMillis) reads.clear()
        if (seen == null) return null
        reads.addLast(Read(seen, now))
        if (reads.size > count) reads.removeFirst()
        if (reads.size < count) return null
        val window = reads.map { it.number }
        val agreed = consensus(window)
        return agreed.takeIf { window.all { differences(it, agreed) <= CLOSE_DIGITS } }
    }

    companion object {
        /** How many reads in a row must agree before the number is taken. */
        const val READS = 3

        /** A read this many digits off the vote still counts as the same number, misread. */
        const val CLOSE_DIGITS = 2

        /** Each position's most common digit; a tie goes to the latest read. [reads] are all 11 digits. */
        fun consensus(reads: List<String>): String = (0 until reads.last().length).map { i ->
            val counts = reads.groupingBy { it[i] }.eachCount()
            val top = counts.values.max()
            reads.last { counts[it[i]] == top }[i]
        }.joinToString("")

        private fun differences(a: String, b: String) = a.indices.count { a[it] != b.getOrNull(it) } + maxOf(0, b.length - a.length)
    }
}
