package com.heartlinmachado.sightline.core

import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** In the driver's seat the control panel must never cover the other person, on any frame, or a pillar. */
class SeatPanelsTest {
    private val half = 12.5

    private fun check(approach: OtherApproach, kind: RoadUserKind = RoadUserKind.CYCLIST, move: Movement = Movement.STRAIGHT): SeatPanels {
        val r = buildReplay(Scenario(yourMovement = move, other = kind, otherApproach = approach, otherSpeedKmh = if (kind == RoadUserKind.PEDESTRIAN) 5.0 else 15.0))!!
        return checkReplay(r, approach.toString())
    }

    /** The control panel (the only one shown in the driver's seat) covers neither the other person on any frame nor either pillar. */
    private fun checkReplay(r: Replay, label: String): SeatPanels {
        val approach = label
        val p = seatPanels(r, panelHalfDeg = half)
        assertNotNull("no clear spot for $approach", p)
        for (f in r.frames) {
            val (b, h) = otherBearingFromEye(f)
            for (c in listOf(p!!.controlDeg)) {
                val gap = kotlin.math.abs(b - c) - half - h
                assertTrue("$approach t=${f.t}: panel at $c covers them at $b (gap $gap)", gap > 0)
            }
        }
        for (pillar in pillarSpans(r)) for (c in listOf(p!!.controlDeg)) {
            assertTrue("$approach: panel at $c overlaps a pillar at $pillar", c + half < pillar.start || c - half > pillar.endInclusive)
        }
        return p!!
    }

    @Test fun pillarsAreWhereTheCabSaysFromTheDriversEye() {
        val (left, right) = pillarSpans(buildReplay(Scenario())!!)
        assertTrue("$left", left.start > 0 && left.endInclusive < 60)
        assertTrue("$right", right.endInclusive < 0 && right.start > -90)
    }

    @Test fun vanExampleKeepsThePanelClearOfTheLeftPillarAndTheCyclist() {
        val examples = (MiniJson.parse(java.io.File("../app/src/main/assets/examples.json").readText()) as Map<*, *>)["examples"] as List<*>
        val form = (examples[1] as Map<*, *>)["form"] as Map<*, *>
        val sc = (StoryForm.fromMap(form).toResult() as StoryResult.Ready).scenario
        val p = checkReplay(buildReplay(sc)!!, "van example")
        val left = pillarSpans(buildReplay(sc)!!)[0]
        assertTrue("control panel at ${p.controlDeg} should be left of the left pillar $left", p.controlDeg - half > left.endInclusive)
    }

    @Test fun fromTheLeftThePanelsGoRight() {
        val p = check(OtherApproach.FROM_LEFT)
        assertTrue(p.controlDeg < 0 && p.storyDeg < 0)
    }

    @Test fun fromTheRightThePanelsGoLeft() {
        val p = check(OtherApproach.FROM_RIGHT)
        assertTrue(p.controlDeg > 0 && p.storyDeg > 0)
    }

    @Test fun oncomingIsClear() { check(OtherApproach.ONCOMING, move = Movement.LEFT) }

    @Test fun walkersToo() {
        check(OtherApproach.FROM_LEFT, RoadUserKind.PEDESTRIAN)
        check(OtherApproach.FROM_RIGHT, RoadUserKind.PEDESTRIAN)
    }

    @Test fun turningCarsToo() {
        for (m in Movement.entries) for (a in listOf(OtherApproach.FROM_LEFT, OtherApproach.FROM_RIGHT, OtherApproach.ONCOMING)) {
            val r = buildReplay(Scenario(yourMovement = m, otherApproach = a)) ?: continue
            check(a, move = m)
        }
    }
}
