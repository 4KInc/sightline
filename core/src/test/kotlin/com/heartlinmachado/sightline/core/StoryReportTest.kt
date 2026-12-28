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

    /** The scene the app builds from the expected form: same defaults, guesses and placement rule as toResult(). */
    private fun formFor(e: Map<*, *>): StoryForm? {
        e["movement"] as? String ?: return null
        val stated = mutableListOf("CAR_MOVEMENT", "ROAD_USER", "CAME_FROM")
        if (e["car_kmh"] != null) stated += "CAR_SPEED"
        if (e["other_kmh"] != null) stated += "OTHER_SPEED"
        if (e["car_stop"] != null && e["car_stop"] != "UNKNOWN") stated += "CAR_STOP"
        return StoryForm.fromMap(
            mapOf(
                "usable" to true, "teller" to "DRIVER", "car_movement" to e["movement"], "road_user" to e["road_user"],
                "came_from" to e["approach"], "car_stop" to (e["car_stop"] ?: "UNKNOWN"),
                "street_object" to (e["street_object"] ?: "NONE"), "street_object_side" to (e["street_object_side"] ?: "UNKNOWN"),
                "car_speed_kmh" to e["car_kmh"], "other_speed_kmh" to e["other_kmh"], "stated" to stated, "summary" to "",
            )
        )
    }

    private fun scenarioFor(e: Map<*, *>): Scenario? = (formFor(e)?.toResult() as? StoryResult.Ready)?.scenario

    private fun verdictLabel(v: Verdict): String = when (v.kind) {
        VerdictKind.HIDDEN_BY_CAR -> "hidden by car: ${v.part}"
        VerdictKind.HIDDEN_BY_STREET -> "hidden by street: ${v.objectType}"
        VerdictKind.BEHIND_YOU -> "behind you"
        VerdictKind.IN_VIEW -> "in view"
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
        out.appendLine("NOW: the scene the app builds from each expected form, its verdict and the speed sweep")
        out.appendLine("id   scene                                          stop     longest  verdict                         sweep")
        for (s in stories) {
            val e = s["expect"] as Map<*, *>
            val ready = formFor(e)?.toResult() as? StoryResult.Ready ?: continue
            val sc = ready.scenario
            val r = buildReplay(sc)!!
            val v = r.verdict()
            val sw = sweepVerdicts(sc, FormField.CAR_SPEED in ready.assumed || sc.carStop == CarStop.STOPPED, FormField.OTHER_SPEED in ready.assumed)
            val sweep = sw?.let { "${it.counts.getOrDefault(v.kind, 0)} of ${it.total} same" + if (it.changes) " " + it.counts.entries.joinToString(", ", "(", ")") { (k, n) -> "$k $n" } else "" } ?: "speeds stated"
            out.appendLine(
                "%-4s %-46s %-8s %5.2f s  %-31s %s".format(
                    s["id"], "${sc.yourMovement} ${sc.other} ${sc.otherApproach}" + (sc.streetObjects.firstOrNull()?.let { " +${it.type}" } ?: ""),
                    sc.carStop, v.longestHidden, verdictLabel(v), sweep,
                )
            )
        }
        out.appendLine()
        out.appendLine("PAUSE: the driver's-seat moment for each story, and the lean offered there")
        out.appendLine("id   verdict          pause at  before meeting  lean offered")
        for (s in stories) {
            val e = s["expect"] as Map<*, *>
            val ready = formFor(e)?.toResult() as? StoryResult.Ready ?: continue
            val r = buildReplay(ready.scenario)!!
            val v = r.verdict()
            val at = r.frames[v.momentIndex].t
            val lean = v.lean?.takeIf { v.offerLean }?.let { "${it.cm} cm ${it.direction.label}" } ?: "-"
            out.appendLine("%-4s %-16s %6.2f s  %8.2f s      %s".format(s["id"], v.kind, at, r.frames.last().t + r.stopShortBy - at, lean))
        }
        out.appendLine()
        out.appendLine("STOP GUESSED: stories whose stop was a guess, and the answer had the car stopped")
        for (s in stories) {
            val e = s["expect"] as Map<*, *>
            val ready = formFor(e)?.toResult() as? StoryResult.Ready ?: continue
            if (FormField.CAR_STOP !in ready.assumed) continue
            val c = stopCheck(ready.scenario, true)
            out.appendLine("%-4s %s".format(s["id"], c?.let { "differs: " + verdictLabel(it) + " (%.2f s)".format(it.longestHidden) } ?: "same answer"))
        }
        out.appendLine()
        out.appendLine("BEFORE (Phase 0): constant speed, no stops, no street objects")
        out.appendLine("id   scene                                   car/other km/h  longest hidden  total hidden  hidden by")
        for (s in stories) {
            val e = s["expect"] as Map<*, *>
            e["movement"] ?: continue
            val sc = Scenario(
                yourMovement = Movement.valueOf(e["movement"] as String), other = RoadUserKind.valueOf(e["road_user"] as String),
                otherApproach = OtherApproach.valueOf(e["approach"] as String),
                yourSpeedKmh = (e["car_kmh"] as? Number)?.toDouble() ?: if (e["movement"] == "STRAIGHT") DEFAULT_CAR_STRAIGHT_KMH else DEFAULT_CAR_TURNING_KMH,
                otherSpeedKmh = (e["other_kmh"] as? Number)?.toDouble() ?: if (e["road_user"] == "PEDESTRIAN") DEFAULT_PEDESTRIAN_KMH else DEFAULT_CYCLIST_KMH,
            )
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
