package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VerdictTest {
    private val cab = CabGeometry()

    @Test fun theCabHasARightMirrorMatchingTheLeftOne() {
        val tagged = cab.taggedBlockers()
        val left = tagged.single { it.kind == BlockerKind.LEFT_MIRROR }.quad
        val right = tagged.single { it.kind == BlockerKind.RIGHT_MIRROR }.quad
        for ((l, r) in listOf(left.p0 to right.p0, left.p1 to right.p1, left.p2 to right.p2, left.p3 to right.p3)) {
            assertEquals(-l.x, r.x, 1e-9); assertEquals(l.y, r.y, 1e-9); assertEquals(l.z, r.z, 1e-9)
        }
        // The untagged list the old code uses is the same set of shapes.
        assertEquals(tagged.map { it.quad }, cab.blockers())
    }

    @Test fun eachHiddenFrameSaysWhatHidThem() {
        val r = buildReplay(Scenario())!! // straight on, cyclist from the left: the pillar case
        val hidden = r.frames.filter { it.driverSees < Replay.HIDDEN_BELOW }
        assertTrue(hidden.isNotEmpty())
        assertTrue(hidden.all { it.hiddenBy != null })
        assertTrue(hidden.count { it.hiddenBy == HiddenBy.Part(BlockerKind.LEFT_PILLAR) } > hidden.size / 2)
        assertTrue(r.frames.filter { it.driverSees >= Replay.HIDDEN_BELOW }.all { it.hiddenBy == null })
    }

    @Test fun pillarCaseIsHiddenByTheCarAndNamesThePillar() {
        val v = buildReplay(Scenario())!!.verdict()
        assertEquals(VerdictKind.HIDDEN_BY_CAR, v.kind)
        assertEquals(BlockerKind.LEFT_PILLAR, v.part)
        assertEquals(5.15, v.longestHidden, 1e-6)
    }

    @Test fun nothingInTheWayIsInView() {
        val r = buildReplay(Scenario(otherApproach = OtherApproach.FROM_RIGHT))!!
        val v = r.verdict()
        assertEquals(VerdictKind.IN_VIEW, v.kind)
        assertNull(v.part)
        assertEquals(r.frames.count { it.driverSees >= Replay.HIDDEN_BELOW } * r.dt, v.secondsInView, 1e-9)
        assertEquals(r.frames.size * r.dt, v.windowSeconds, 1e-9)
    }

    @Test fun shortBlinksUnderTheMinimumStillCountAsInView() {
        // A left turn with an oncoming cyclist only loses them for 0.15 s.
        val r = buildReplay(Scenario(yourMovement = Movement.LEFT, yourSpeedKmh = 20.0, otherApproach = OtherApproach.ONCOMING))!!
        assertTrue(r.longestHiddenStretch() in 0.01..0.49)
        assertEquals(VerdictKind.IN_VIEW, r.verdict().kind)
        // p13's walker is lost for 0.45 s: just under the minimum, so in view.
        val p13 = buildReplay(Scenario(yourMovement = Movement.LEFT, yourSpeedKmh = 20.0, other = RoadUserKind.PEDESTRIAN,
            otherApproach = OtherApproach.ONCOMING, otherSpeedKmh = 5.0))!!
        assertEquals(0.45, p13.longestHiddenStretch(), 1e-6)
        assertEquals(VerdictKind.IN_VIEW, p13.verdict().kind)
        // Exactly the minimum counts as hidden: ten frames of 0.05 s behind the pillar.
        val base = buildReplay(Scenario(otherApproach = OtherApproach.FROM_RIGHT))!!
        val blink = base.copy(frames = base.frames.mapIndexed { i, f ->
            if (i in 40 until 50) f.copy(driverSees = 0.0, hiddenBy = HiddenBy.Part(BlockerKind.LEFT_PILLAR)) else f
        })
        assertEquals(0.5, blink.longestHiddenStretch(), 1e-6)
        assertTrue(blink.verdict().kind != VerdictKind.IN_VIEW)
    }

    @Test fun outsideTheLookRangeIsBehindYou() {
        // A tiny look range puts the cyclist out of sight without anything blocking them.
        val sc = Scenario(otherApproach = OtherApproach.FROM_RIGHT, driverLookLimitDeg = 5.0)
        val r = buildReplay(sc)!!
        assertTrue(r.frames.any { it.hiddenBy == HiddenBy.OutsideLookRange })
        assertEquals(VerdictKind.BEHIND_YOU, r.verdict().kind)
    }

    @Test fun aWallBetweenThemBlocksBothViews() {
        // A tall wall placed right on the line between them, clear of both paths.
        val base = Scenario(otherApproach = OtherApproach.FROM_RIGHT)
        val r0 = buildReplay(base)!!
        val f = r0.frames[r0.frames.size / 3]
        val mid = (f.driverEye + f.other.position) * 0.5
        val wall = StreetObject(StreetObjectType.HEDGE_OR_WALL, Side.RIGHT, centre = Vec3(mid.x, 0.0, mid.z), sizeX = 0.4, sizeZ = 0.4, height = 3.0)
        val r = buildReplay(base.copy(streetObjects = listOf(wall)))!!
        val g = r.frames[r0.frames.size / 3]
        assertTrue(g.driverSees < f.driverSees)
        assertEquals(HiddenBy.StreetObject(StreetObjectType.HEDGE_OR_WALL), g.hiddenBy ?: HiddenBy.StreetObject(StreetObjectType.HEDGE_OR_WALL))
        assertTrue("the other should lose sight of the car too", g.otherSees < f.otherSees)
    }

    @Test fun streetObjectsArePlacedClearOfBothPaths() {
        for (type in StreetObjectType.entries.filter { it != StreetObjectType.NONE })
            for (side in listOf(Side.LEFT, Side.RIGHT))
                for (m in Movement.entries) for (a in OtherApproach.entries) {
                    val sc = Scenario(yourMovement = m, otherApproach = a)
                    val r = buildReplay(sc) ?: continue
                    val o = placeStreetObject(type, side, r) ?: continue
                    for (fr in r.frames) {
                        assertFalse("$type $side $m $a hits the car", o.overlapsCar(fr.car, sc.cab))
                        assertFalse("$type $side $m $a is on their path", o.contains(fr.other.position, margin = 0.4))
                    }
                }
    }

    @Test fun theParkedVanGoesOnTheSideTheStoryGives() {
        val r = buildReplay(Scenario(otherApproach = OtherApproach.FROM_RIGHT))!!
        val van = placeStreetObject(StreetObjectType.PARKED_VAN, Side.RIGHT, r)
        assertNotNull(van)
        assertTrue(van!!.centre.x > 0)
        val left = placeStreetObject(StreetObjectType.PARKED_VAN, Side.LEFT, buildReplay(Scenario())!!)!!
        assertTrue(left.centre.x < 0)
    }

    @Test fun eachVerdictHasItsOwnMoment() {
        val car = buildReplay(Scenario())!!
        val vc = car.verdict()
        assertTrue(car.frames[vc.momentIndex].driverSees < Replay.HIDDEN_BELOW)
        assertTrue(vc.offerLean)

        val inView = buildReplay(Scenario(otherApproach = OtherApproach.FROM_RIGHT))!!
        val vi = inView.verdict()
        // In view: a frame where they can be seen (MomentTest checks which).
        assertTrue(inView.frames[vi.momentIndex].driverSees >= Replay.HIDDEN_BELOW)
        assertFalse(vi.offerLean)

        val behind = buildReplay(Scenario(otherApproach = OtherApproach.FROM_RIGHT, driverLookLimitDeg = 5.0))!!
        val vb = behind.verdict()
        assertEquals(HiddenBy.OutsideLookRange, behind.frames[vb.momentIndex].hiddenBy)
        assertFalse(vb.offerLean)
    }

    @Test fun theOtherPersonsViewIsComputedNotAssumed() {
        val r = buildReplay(Scenario())!!
        val o = r.otherView()
        assertEquals(r.frames.count { it.otherSees >= Replay.HIDDEN_BELOW } * r.dt, o.secondsClear, 1e-9)
        assertTrue(o.facingCar) // the car is ahead and to their side, within a turn of the head
    }
}
