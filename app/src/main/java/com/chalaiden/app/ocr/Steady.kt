package com.chalaiden.app.ocr

/**
 * Decides when the number in view is taken: [count] reads of it agree, or, on a phone too slow to read
 * that many quickly, at least [minReads] reads over [capMillis] do. Live OCR rarely reads the same 11
 * digits twice in a row (one frame takes a 6 for an 8, the next a 1 for a 7), so the reads are not
 * required to match. Instead each position is decided by vote ([consensus]), and the vote is only
 * trusted when the oldest read and nearly all the others ([AGREEMENT]) are within a digit or two of
 * it, so two different numbers alternating in view (panning across a card) are never spliced into one,
 * and after a pan the old number's reads must have left the window.
 *
 * The card's spacing is voted on too: one frame can misjudge a gap between two digits as a space.
 *
 * A frame with no number at all is forgiven for [graceMillis], as OCR drops a number now and then even
 * when it is in view; longer than that and the count starts over.
 */
class Steady(
    private val count: Int = READS,
    private val minReads: Int = MIN_READS,
    private val capMillis: Long = CAP_MILLIS,
    private val graceMillis: Long = NumberAnalyzer.FRESH_MILLIS,
) {
    /** The number to take, and how the card groups it (null when no read could tell). */
    data class Taken(val number: String, val groups: List<Int>?)

    private class Read(val number: String, val groups: List<Int>?, val at: Long)

    private val reads = ArrayDeque<Read>()

    /** One frame's read at [now]: [seen] null when it had no number, [groups] its spacing if read. What to take once it has held, else null. */
    fun feed(seen: String?, now: Long, groups: List<Int>? = null): Taken? {
        if (reads.isNotEmpty() && now - reads.last().at > graceMillis) reads.clear()
        if (seen == null) return null
        reads.addLast(Read(seen, groups, now))
        if (reads.size > count) reads.removeFirst()
        val enough = reads.size >= count || (reads.size >= minReads && now - reads.first().at >= capMillis)
        if (!enough) return null
        val agreed = consensus(reads.map { it.number })
        val close = reads.filter { differences(it.number, agreed) <= CLOSE_DIGITS }
        if (close.firstOrNull() !== reads.first() || close.size < reads.size * AGREEMENT) return null
        return Taken(agreed, mostCommon(close.mapNotNull { it.groups }))
    }

    companion object {
        /** How many agreeing reads take the number on a phone quick enough to read them within [CAP_MILLIS]. */
        const val READS = 10

        /** A slower phone's reads are counted over this long instead, as long as there are [MIN_READS]. */
        const val CAP_MILLIS = 1_000L

        /** The fewest reads a vote is taken on. */
        const val MIN_READS = 3

        /** A read this many digits off the vote still counts as the same number, misread. */
        const val CLOSE_DIGITS = 2

        /** The share of reads that must be close to the vote for it to be taken. */
        const val AGREEMENT = 0.8

        /** Each position's most common digit; a tie goes to the latest read. [reads] are all 11 digits. */
        fun consensus(reads: List<String>): String = (0 until reads.last().length).map { i ->
            val counts = reads.groupingBy { it[i] }.eachCount()
            val top = counts.values.max()
            reads.last { counts[it[i]] == top }[i]
        }.joinToString("")

        /** The most common of [all], a tie going to the latest; null when there are none. */
        private fun <T> mostCommon(all: List<T>): T? {
            if (all.isEmpty()) return null
            val counts = all.groupingBy { it }.eachCount()
            val top = counts.values.max()
            return all.last { counts[it] == top }
        }

        private fun differences(a: String, b: String) = a.indices.count { a[it] != b.getOrNull(it) } + maxOf(0, b.length - a.length)
    }
}
