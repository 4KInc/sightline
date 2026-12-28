package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LeanTest {
    private val sc = Scenario()
    private val replay = buildReplay(sc)!!

    @Test fun theHiddenMomentIsInsideTheLongestHiddenStretch() {
        val i = replay.hiddenMomentIndex()
        assertNotNull(i)
        assertTrue(replay.frames[i!!].driverSees < Replay.HIDDEN_BELOW)
    }

    @Test fun noHiddenMomentWhenTheyWereAlwaysInView() {
        val seen = replay.copy(frames = replay.frames.map { it.copy(driverSees = 1.0) })
        assertNull(seen.hiddenMomentIndex())
    }

    @Test fun aSmallLeanWouldHaveShownTheCyclist() {
        val f = replay.frames[replay.hiddenMomentIndex()!!]
        val hint = leanToSee(sc, f)
        assertNotNull("no lean within 40 cm helps", hint)
        println("lean hint at t=${f.t}: $hint")
        assertTrue(hint!!.cm in 1..40)
        val seat = f.car.toLocal(f.driverEye)
        fun seesAt(cm: Int) = driverSeesFrom(sc, f.car, f.other,
            f.car.toWorld(seat + hint.direction.local * (cm / 100.0)))
        assertTrue(seesAt(hint.cm) >= Replay.HIDDEN_BELOW)
        // No smaller lean in any direction does it.
        for (cm in 1 until hint.cm) for (d in LeanDirection.entries) {
            val eye = f.car.toWorld(seat + d.local * (cm / 100.0))
            assertTrue(driverSeesFrom(sc, f.car, f.other, eye) < Replay.HIDDEN_BELOW)
        }
    }

    @Test fun noLeanNeededWhenAlreadyVisible() {
        val f = replay.frames.first { it.driverSees >= Replay.HIDDEN_BELOW }
        assertEquals(0, leanToSee(sc, f)!!.cm)
    }

    @Test fun recognisableNeedsAQuarterAndSomeHeadShouldersOrBody() {
        assertTrue(DriverView(0.25, null, upperSeen = true).recognisable)
        assertTrue("legs and wheels alone don't count", !DriverView(0.5, null, upperSeen = false).recognisable)
        assertTrue("a head alone, under a quarter, doesn't count", !DriverView(0.2, null, upperSeen = true).recognisable)
    }

    @Test fun theSuggestedLeanShowsAQuarterIncludingTheUpperBody() {
        val f = replay.frames[replay.hiddenMomentIndex()!!]
        val hint = leanToSee(sc, f)!!
        val seat = f.car.toLocal(f.driverEye)
        val at = driverViewFrom(sc, f.car, f.other, f.car.toWorld(seat + hint.direction.local * (hint.cm / 100.0)))
        assertTrue("at the suggested lean: $at", at.recognisable)
        // One centimetre less in that direction isn't enough.
        val less = driverViewFrom(sc, f.car, f.other, f.car.toWorld(seat + hint.direction.local * ((hint.cm - 1) / 100.0)))
        assertTrue("one cm less: $less", !less.recognisable)
    }

    @Test fun framesRecordWhetherTheUpperBodyWasSeen() {
        for (f in replay.frames) {
            val v = driverViewFrom(sc, f.car, f.other, f.driverEye)
            assertEquals(v.upperSeen, f.driverSeesUpper)
            assertEquals(v.recognisable, f.driverRecognises)
        }
    }
}
