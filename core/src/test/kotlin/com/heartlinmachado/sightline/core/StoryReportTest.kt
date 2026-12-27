package com.heartlinmachado.sightline.core

import org.junit.Test
import java.io.File
import kotlin.math.abs
import kotlin.math.sqrt

/**
 * Not a pass/fail test: prints, for every supported story in stories.json, the replay the
 * app would build with its default speeds and how long the driver's view was blocked.
 * Output also goes to core/build/reports/story-report.txt.
 */
class StoryReportTest {
    private val stories: List<Map<*, *>> = run {
        val text = javaClass.classLoader.getResource("stories.json")!!.readText()
        @Suppress("UNCHECKED_CAST")
        ((MiniJson.parse(text) as Map<*, *>)["stories"] as List<Map<*, *>>)
    }

    private fun scenarioFor(e: Map<*, *>): Scenario? {
        val movement = Movement.valueOf(e["movement"] as? String ?: return null)
        val kind = RoadUserKind.valueOf(e["road_user"] as String)
        val approach = OtherApproach.valueOf(e["approach"] as String)
        val carDefault = if (movement == Movement.STRAIGHT) DEFAULT_CAR_STRAIGHT_KMH else DEFAULT_CAR_TURNING_KMH
        val otherDefault = if (kind == RoadUserKind.PEDESTRIAN) DEFAULT_PEDESTRIAN_KMH else DEFAULT_CYCLIST_KMH
        return Scenario(
            yourMovement = movement, other = kind, otherApproach = approach,
            yourSpeedKmh = (e["car_kmh"] as? Number)?.toDouble() ?: carDefault,
            otherSpeedKmh = (e["other_kmh"] as? Number)?.toDouble() ?: otherDefault,
        )
    }

    /** Why each hidden frame was hidden, as the current model can tell: out of look range or blocked by the cab. */
    private fun causes(r: Replay): String {
        val hidden = r.frames.filter { it.driverSees < Replay.HIDDEN_BELOW }
        if (hidden.isEmpty()) return "-"
        val behind = hidden.count { abs(it.bearingLeftDeg) > r.scenario.driverLookLimitDeg }
        val cab = hidden.size - behind
        return listOfNotNull(
            if (cab > 0) "cab ${"%.2f".format(cab * r.dt)} s" else null,
            if (behind > 0) "behind ${"%.2f".format(behind * r.dt)} s" else null,
        ).joinToString(", ")
    }

    @Test fun printReport() {
        val out = StringBuilder()
        out.appendLine("id   scene                                   car/other km/h  longest hidden  total hidden  hidden by")
        for (s in stories) {
            val sc = scenarioFor(s["expect"] as Map<*, *>) ?: continue
            val r = buildReplay(sc)!!
            out.appendLine(
                "%-4s %-39s %5.0f/%-5.0f     %6.2f s        %6.2f s      %s".format(
                    s["id"], "${sc.yourMovement} ${sc.other} ${sc.otherApproach}", sc.yourSpeedKmh, sc.otherSpeedKmh,
                    r.longestHiddenStretch(), r.secondsHidden(), causes(r),
                )
            )
        }
        out.appendLine()
        out.appendLine("Car pulling out from rest (d01 scene: straight, cyclist from the left), front bumper at z = -3.5:")
        out.appendLine("cyclist km/h  accel m/s2  longest hidden")
        for (v in listOf(12.0, 15.0, 18.0, 20.0)) for (a in listOf(1.0, 1.5, 2.0, 2.5)) {
            out.appendLine("%8.0f      %6.1f      %6.2f s".format(v, a, fromRestHidden(v, a)))
        }
        val text = out.toString()
        println(text)
        File("build/reports").mkdirs()
        File("build/reports/story-report.txt").writeText(text)
    }

    /**
     * Straight-through car starting at rest with its front bumper on z = -3.5, accelerating at
     * [a] so its centre reaches the crossing point at the meeting moment; cyclist from the left at [v].
     * Same 6 s window, same 0.4 s stop-short and same visibility test as buildReplay.
     */
    private fun fromRestHidden(v: Double, a: Double): Double {
        val sc = Scenario(otherSpeedKmh = v)
        val carPath = FourWayStop.carPath(Movement.STRAIGHT)
        val otherPath = FourWayStop.otherPath(OtherApproach.FROM_LEFT)
        val c = findConflict(carPath, otherPath)!!
        val startCentreZ = -FourWayStop.HALF_ROAD - sc.cab.length / 2
        val startS = carPath.length.let { c.carS - (c.point.z - startCentreZ) }
        val dist = c.carS - startS
        val tMove = sqrt(2 * dist / a) // seconds from setting off to the meeting moment
        val seconds = 6.0; val dt = 0.05
        var t = 0.0; var run = 0; var best = 0
        while (t <= seconds - 0.4 + 1e-9) {
            val toGo = seconds - t
            val moving = (tMove - toGo).coerceAtLeast(0.0)
            val car = carPath.poseAt(startS + 0.5 * a * moving * moving)
            val other = otherPath.poseAt(c.otherS - v / 3.6 * toGo)
            val eye = car.toWorld(sc.cab.driverEye)
            val sees = driverSeesFrom(sc, car, other, eye)
            run = if (sees < Replay.HIDDEN_BELOW) run + 1 else 0
            if (run > best) best = run
            t += dt
        }
        return best * dt
    }
}
