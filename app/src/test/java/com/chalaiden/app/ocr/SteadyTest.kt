package com.chalaiden.app.ocr

import org.junit.Assert.assertEquals
import org.junit.Test

class SteadyTest {
    private val n = "01745606306"
    private val other = "01911223344"

    /** Feeds [read] every 100 ms from [from] to [to] inclusive; when a frame first said "take it", and what. */
    private fun Steady.hold(read: (Long) -> String?, from: Long, to: Long): Pair<Long, String>? =
        (from..to step 100).firstNotNullOfOrNull { t -> feed(read(t), t)?.let { t to it } }

    private fun Steady.hold(read: String?, from: Long, to: Long) = hold({ read }, from, to)

    @Test fun takenOnTheThirdReadOfTheSameNumber() = assertEquals(200L to n, Steady().hold(n, 0, 1_500))

    /** What the scanner really sees: most frames right, some with one digit off, never the same one twice. */
    @Test fun aFlickeringReadIsStillTakenAndVotedRight() {
        val flicker = listOf(n, "01745608306", n, "01746606306", n, "01745606366", n, "01715606306")
        val taken = Steady().hold({ t -> flicker[(t / 100 % flicker.size).toInt()] }, 0, 1_500)
        assertEquals(200L to n, taken)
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
        assertEquals(null, s.hold(other, 0, 100))
        // Still a number in view, but the new one needs three reads of its own before it is taken.
        assertEquals(400L to n, s.hold(n, 200, 2_000))
    }

    @Test fun aDroppedFrameIsForgiven() {
        val s = Steady()
        assertEquals(null, s.hold(n, 0, 100))
        assertEquals(null, s.hold(null, 200, 700)) // 600 ms without it: within the grace
        assertEquals(800L to n, s.hold(n, 800, 2_000))
    }

    @Test fun losingTheNumberStartsOver() {
        val s = Steady()
        assertEquals(null, s.hold(n, 0, 100))
        assertEquals(null, s.hold(null, 200, 900)) // 800 ms without it: gone
        assertEquals(1_200L to n, s.hold(n, 1_000, 3_000))
    }

    /** A phone that reads a frame only every 600 ms still takes it, on the third read. */
    @Test fun aSlowPhoneTakesItOnTheThirdRead() {
        val s = Steady()
        assertEquals(null, s.feed(n, 0))
        assertEquals(null, s.feed(n, 600))
        assertEquals(n, s.feed(n, 1_200))
    }
}
