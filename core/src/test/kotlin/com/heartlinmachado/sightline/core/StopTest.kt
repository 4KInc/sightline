package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class StopTest {
    private fun stopped(m: Movement = Movement.STRAIGHT, a: OtherApproach = OtherApproach.FROM_LEFT) =
        Scenario(yourMovement = m, otherApproach = a, carStop = CarStop.STOPPED)

    private fun crossingFor(m: Movement) = when (m) {
        Movement.STRAIGHT -> OtherApproach.FROM_LEFT
        Movement.LEFT -> OtherApproach.ONCOMING
        Movement.RIGHT -> OtherApproach.FROM_LEFT
    }

    @Test fun stoppedCarWaitsWithItsFrontBumperAtTheStopLineThenSetsOff() {
        for (m in Movement.entries) {
            val sc = stopped(m, crossingFor(m))
            val r = buildReplay(sc)!!
            val first = r.frames.first().car
            val bumper = first.toWorld(Vec3(0.0, 0.0, sc.cab.length / 2))
            assertEquals("$m bumper", -FourWayStop.STOP_LINE_BACK, bumper.z, 1e-6)
            // It stays put for a while...
            val still = r.frames.takeWhile { (it.car.position - first.position).length < 1e-9 }
            assertTrue("$m should hold still for over a second, held ${still.size} frames", still.size * r.dt > 1.0)
            // ...and then really moves.
            assertTrue("$m should set off", (r.frames.last().car.position - first.position).length > 1.0)
        }
    }

    @Test fun stoppedCarStillReachesTheCrossingAtTheMeetingMoment() {
        for (m in Movement.entries) {
            val sc = stopped(m, crossingFor(m))
            val c = findConflict(FourWayStop.carPath(m), FourWayStop.otherPath(sc.otherApproach))!!
            val motion = carMotion(sc, c)
            assertEquals("$m", c.carS, motion.sAt(0.0), 1e-9)
        }
    }

    @Test fun motionHasNoJumpsAndNeverGoesBackwards() {
        for (sc in listOf(Scenario(), stopped(), stopped(Movement.LEFT, OtherApproach.ONCOMING), stopped(Movement.RIGHT))) {
            val r = buildReplay(sc)!!
            for ((a, b) in r.frames.zipWithNext()) {
                val step = (b.car.position - a.car.position).length
                // Never faster than 90 km/h between frames, so no teleporting.
                assertTrue("${sc.yourMovement} ${sc.carStop} jumps $step m", step <= 25.0 * r.dt + 1e-9)
            }
            val c = r.conflict
            val m = carMotion(sc, c)
            var prev = m.sAt(6.0)
            var toGo = 6.0
            while (toGo > 0) { toGo -= 0.01; val s = m.sAt(toGo); assertTrue(s >= prev - 1e-12); prev = s }
        }
    }

    @Test fun setOffAccelerationIsTheNamedDefault() {
        val sc = stopped()
        val c = findConflict(FourWayStop.carPath(Movement.STRAIGHT), FourWayStop.otherPath(OtherApproach.FROM_LEFT))!!
        val m = carMotion(sc, c)
        // Distance covered in the last 0.1 s before meeting matches v = a * tMove.
        val d = m.sAt(0.0) - m.sAt(0.1)
        val dist = c.carS - m.sAt(6.0)
        val tMove = kotlin.math.sqrt(2 * dist / DEFAULT_SETOFF_ACCEL)
        assertEquals(DEFAULT_SETOFF_ACCEL * (tMove - 0.05), d / 0.1, 1e-6)
    }

    @Test fun waitingASecondDelaysTheMomentAStoppedCarSetsOff() {
        val sc = stopped()
        val told = buildReplay(sc)!!
        val waited = buildReplay(sc, carDelay = 1.0)!!
        fun setOff(r: Replay) = r.frames.indexOfFirst { (it.car.position - r.frames.first().car.position).length > 1e-9 }
        assertEquals(1.0, (setOff(waited) - setOff(told)) * told.dt, told.dt + 1e-9)
    }

    @Test fun carShortByComesFromTheRealPositionsForAStoppedCar() {
        val sc = stopped()
        val w = buildReplay(sc, carDelay = 1.0)!!
        val m = carMotion(sc, w.conflict)
        val expected = w.conflict.carS - m.sAt(1.0)
        assertEquals(expected, w.outcome().carShortByM, 1e-9)
        // A car pulling away covers much less than speed times delay in that second.
        assertTrue(w.outcome().carShortByM < sc.yourSpeedKmh / 3.6 * 1.0)
        // And for a moving car it is still speed times delay.
        assertEquals(10.0, buildReplay(Scenario(), carDelay = 1.0)!!.outcome().carShortByM, 1e-6)
    }

    @Test fun rolledCarKeepsMoving() {
        val r = buildReplay(Scenario(carStop = CarStop.ROLLED, yourSpeedKmh = DEFAULT_CAR_ROLLING_KMH))!!
        for ((a, b) in r.frames.zipWithNext()) assertTrue((b.car.position - a.car.position).length > 0.0)
    }

    @Test fun stopLinesOnlyWhereTheDriverHadOne() {
        assertTrue(FourWayStop.driverHasStopLine(CarStop.STOPPED))
        assertTrue(FourWayStop.driverHasStopLine(CarStop.ROLLED))
        assertTrue(!FourWayStop.driverHasStopLine(CarStop.NO_STOP))
    }
}
