package com.chalaiden.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class SteadyTest {
    private val n = "01745606306"
    private val other = "01911223344"

    /** Feeds [read] every 100 ms from [from] to [to] inclusive; when a frame first said "take it", and what. */
    private fun Steady.hold(read: (Long) -> String?, from: Long, to: Long): Pair<Long, String>? =
        (from..to step 100).firstNotNullOfOrNull { t -> feed(read(t), t)?.let { t to it.number } }

    private fun Steady.hold(read: String?, from: Long, to: Long) = hold({ read }, from, to)

    @Test fun takenOnTheTenthReadOfTheSameNumber() = assertEquals(900L to n, Steady().hold(n, 0, 3_000))

    /** What the scanner really sees: most frames right, some with one digit off, never the same one twice. */
    @Test fun aFlickeringReadIsStillTakenAndVotedRight() {
        val flicker = listOf(n, "01745608306", n, "01746606306", n, "01745606366", n, "01715606306")
        val taken = Steady().hold({ t -> flicker[(t / 100 % flicker.size).toInt()] }, 0, 3_000)
        assertEquals(900L to n, taken)
    }

    @Test fun theVoteFixesDigitsNoSingleFrameGotRight() {
        // Every frame has one digit wrong, each in a different place.
        val reads = listOf("01745606300", "01745606356", "01745600306", "01745636306", "01748606306")
        assertEquals(n, Steady.consensus(reads))
    }

    @Test fun twoNumbersInTurnAreNeverSplicedTogether() {
        val taken = Steady().hold({ t -> if (t / 100 % 2 == 0L) n else other }, 0, 4_000)
        assertEquals(null, taken)
    }

    @Test fun panningToAnotherNumberTakesTheNewOne() {
        val s = Steady()
        assertEquals(null, s.hold(other, 0, 400))
        // Still a number in view, but the old number's reads must leave the window first.
        assertEquals(1_400L to n, s.hold(n, 500, 3_000))
    }

    @Test fun aDroppedFrameIsForgiven() {
        val s = Steady()
        assertEquals(null, s.hold(n, 0, 400))
        assertEquals(null, s.hold(null, 500, 1_000)) // 600 ms without it: within the grace
        // A second of reads with a gap in it: taken on time, not made to wait for ten.
        assertEquals(1_100L to n, s.hold(n, 1_100, 3_000))
    }

    @Test fun losingTheNumberStartsOver() {
        val s = Steady()
        assertEquals(null, s.hold(n, 0, 400))
        assertEquals(null, s.hold(null, 500, 1_200)) // 800 ms without it: gone
        assertEquals(2_200L to n, s.hold(n, 1_300, 4_000))
    }

    /** A phone that reads a frame only every 300 ms takes it after a second, not three. */
    @Test fun aSlowPhoneTakesItAfterASecond() {
        val s = Steady()
        listOf(0L, 300L, 600L, 900L).forEach { assertEquals(null, s.feed(n, it)) }
        assertEquals(n, s.feed(n, 1_200)?.number)
    }

    /** A frame or two that see a space where there is none don't decide how the number is shown. */
    @Test fun theSpacingIsVotedOn() {
        val s = Steady()
        val spaced = listOf(3, 4, 4)
        val wrong = listOf(3, 8)
        val groups = List(10) { i -> if (i >= 7) wrong else if (i == 3) null else spaced }
        val taken = groups.withIndex().firstNotNullOf { (i, g) -> s.feed(n, i * 100L, g) }
        assertEquals(spaced, taken.groups)
    }
}
