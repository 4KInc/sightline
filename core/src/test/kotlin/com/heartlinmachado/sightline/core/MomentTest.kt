package com.heartlinmachado.sightline.core

import kotlin.math.abs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class MomentTest {
    private val dt = 0.05

    @Test fun hiddenByCarPausesLateWithHalfASecondOfHidingLeft() {
        // Hidden from frame 10 to 69 (3 s): pause at the last frame with 0.5 s (10 frames) still to come.
        assertEquals(59, lateHiddenMoment(10, 60, dt))
        // A stretch shorter than the margin pauses at its first frame.
        assertEquals(10, lateHiddenMoment(10, 8, dt))
    }

    @Test fun inViewPausesAboutTwoSecondsBeforeMeeting() {
        val visible = List(100) { true }
        // Meeting at 5.0 s: pause at 3.0 s, frame 60.
        assertEquals(60, inViewMoment(visible, dt, meetT = 5.0))
    }

    @Test fun inViewWaitsUntilTheyAreVisibleIfHiddenTwoSecondsBefore() {
        // Hidden until frame 70 (3.5 s), meeting at 5.0 s: frame 60 is hidden, so pause at frame 70.
        val visible = List(100) { it >= 70 }
        assertEquals(70, inViewMoment(visible, dt, meetT = 5.0))
    }

    @Test fun storiesPauseAtTheNewMomentsWithoutChangingAnyVerdict() {
        val car = buildReplay(Scenario())!!
        val vc = car.verdict()
        assertEquals(VerdictKind.HIDDEN_BY_CAR, vc.kind)
        val hidden = { i: Int -> car.frames[i].driverSees < Replay.HIDDEN_BELOW }
        assertTrue(hidden(vc.momentIndex))
        val left = generateSequence(vc.momentIndex + 1) { it + 1 }.takeWhile { it < car.frames.size && hidden(it) }.count()
        assertTrue("$left frames of hiding after the pause", left * car.dt >= MIN_HIDDEN_SECONDS - 1e-9)
        assertTrue("the pause is the latest such frame", (left - 1) * car.dt < MIN_HIDDEN_SECONDS - 1e-9)

        val seen = buildReplay(Scenario(otherApproach = OtherApproach.FROM_RIGHT))!!
        val vi = seen.verdict()
        assertEquals(VerdictKind.IN_VIEW, vi.kind)
        val meetT = seen.frames.last().t + seen.stopShortBy
        assertTrue(seen.frames[vi.momentIndex].driverSees >= Replay.HIDDEN_BELOW)
        assertTrue(abs(meetT - seen.frames[vi.momentIndex].t - IN_VIEW_PAUSE_BEFORE) <= seen.dt + 1e-9)
    }

    @Test fun aFramesOwnTimeGivesBackThatFrame() {
        // 83 * 0.05 is 4.1499999..., which a plain toInt() turns into frame 82.
        val r = buildReplay(Scenario())!!
        for ((i, f) in r.frames.withIndex()) assertEquals(i, r.indexAt(f.t))
        assertEquals(0, r.indexAt(-1.0))
        assertEquals(r.frames.lastIndex, r.indexAt(1e9))
    }
}
