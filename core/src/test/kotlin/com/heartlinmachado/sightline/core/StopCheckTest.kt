package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test

class StopCheckTest {
    @Test fun nothingToCheckWhenTheStoryGaveTheStop() {
        assertNull(stopCheck(Scenario(), stopGuessed = false))
    }

    @Test fun nothingToCheckWhenTheCarAlreadyStopped() {
        assertNull(stopCheck(Scenario(carStop = CarStop.STOPPED), stopGuessed = true))
    }

    @Test fun saysWhatStoppingWouldHaveShownWhenItDiffers() {
        // Straight on, cyclist from the left, no stop: the left pillar hides them.
        val sc = Scenario()
        assertEquals(VerdictKind.HIDDEN_BY_CAR, buildReplay(sc)!!.verdict().kind)
        val c = stopCheck(sc, stopGuessed = true)
        assertNotNull(c)
        // Pulling away from the stop line, the same cyclist stays in view.
        assertEquals(VerdictKind.IN_VIEW, c!!.kind)
        assertEquals(
            "Whether you stopped was a guess. If you had stopped first, nothing would have blocked your view.",
            stopLine(c),
        )
    }

    @Test fun staysQuietWhenStoppingGivesTheSameAnswer() {
        // Turning left with the cyclist oncoming: in view either way.
        val sc = Scenario(yourMovement = Movement.LEFT, otherApproach = OtherApproach.ONCOMING)
        assertEquals(VerdictKind.IN_VIEW, buildReplay(sc)!!.verdict().kind)
        assertNull(stopCheck(sc, stopGuessed = true))
    }

    @Test fun namesThePartWhenStoppingWouldHaveHiddenThem() {
        val v = Verdict(VerdictKind.HIDDEN_BY_CAR, BlockerKind.RIGHT_PILLAR, null, 0.65, 5.0, 5.65, 0, false, null, emptyList())
        assertEquals(
            "Whether you stopped was a guess. If you had stopped first, the right windscreen pillar would have hidden them for 0.7 s.",
            stopLine(v),
        )
    }
}
