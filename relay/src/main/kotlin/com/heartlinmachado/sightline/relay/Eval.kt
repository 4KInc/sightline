package com.heartlinmachado.sightline.relay

import com.heartlinmachado.sightline.core.MiniJson
import com.heartlinmachado.sightline.core.StoryForm
import com.heartlinmachado.sightline.core.StoryResult
import com.heartlinmachado.sightline.core.toResult
import java.io.File
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.abs

/**
 * Runs the hand-written test stories through the model and scores the scenes it produces.
 * A story passes if, after at most one follow-up question, the scene matches the expected
 * car movement, road user and approach (and speeds within 15% where the story gives them),
 * or if an out-of-scope story is turned down. Where the story has them, the form's car_stop,
 * street_object and street_object_side must also match exactly; these are counted separately
 * too, so the older scene score stays comparable.
 * Usage: eval <stories.json> <output dir> [story id ...]
 */
fun main(args: Array<String>) {
    val stories = ((MiniJson.parse(File(args[0]).readText()) as Map<*, *>)["stories"] as List<*>)
        .map { it as Map<*, *> }
        .filter { args.size <= 2 || it["id"] in args.drop(2) }
    val reader = StoryReader()
    val rows = mutableListOf<Map<String, Any?>>()
    var passed = 0
    var scenePassed = 0
    var detailsChecked = 0
    var detailsPassed = 0
    var calls = 0

    for (s in stories) {
        val id = s["id"] as String
        val expect = s["expect"] as Map<*, *>
        val forms = mutableListOf<Any?>()
        var asked: String? = null
        var note: String
        var sceneOk = false
        var detailsOk: Boolean? = null
        val ok = try {
            val first = reader.readJson(s["story"] as String).also { calls++; forms += MiniJson.parse(it) }
            var form = StoryForm.fromJson(first)
            var result = form.toResult()
            val answer = s["followup"] as String?
            if (result is StoryResult.Ask && answer != null) {
                asked = result.question
                val second = reader.readJson(s["story"] as String, result.question, answer).also { calls++; forms += MiniJson.parse(it) }
                form = StoryForm.fromJson(second)
                result = form.toResult()
            }
            val (good, why) = grade(result, expect)
            sceneOk = good
            val (dOk, dWhy) = gradeDetails(form, expect)
            detailsOk = dOk
            note = why + dWhy
            good && dOk != false
        } catch (e: Exception) {
            note = "error: ${e.message}"
            false
        }
        if (sceneOk) scenePassed++
        if (detailsOk != null) { detailsChecked++; if (detailsOk == true) detailsPassed++ }
        if (ok) passed++
        println("%-4s %-4s %s%s".format(id, if (ok) "PASS" else "FAIL", note, asked?.let { "  [asked: $it]" } ?: ""))
        rows += mapOf("id" to id, "pass" to ok, "scene" to sceneOk, "details" to detailsOk, "note" to note, "asked" to asked, "forms" to forms)
    }

    println("\n$passed of ${stories.size} passed overall, $calls model calls ($STORY_MODEL)")
    println("Scene (movement, road user, approach, stated speeds): $scenePassed of ${stories.size}")
    println("Stop and street object: $detailsPassed of $detailsChecked stories that have them")
    val dir = File(args[1]).apply { mkdirs() }
    val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss"))
    val out = File(dir, "eval-$stamp.json")
    out.writeText(
        MiniJson.write(
            mapOf(
                "model" to STORY_MODEL, "passed" to passed, "total" to stories.size, "scene_passed" to scenePassed,
                "details_passed" to detailsPassed, "details_checked" to detailsChecked, "calls" to calls, "rows" to rows,
            ),
        ),
    )
    println("Saved ${out.path}")
}

/** Checks car_stop, street_object and its side against the expectation. Null when the story has none of them. */
private fun gradeDetails(f: StoryForm, e: Map<*, *>): Pair<Boolean?, String> {
    if (e["not_supported"] == true) return null to ""
    val checks = listOfNotNull(
        (e["car_stop"] as? String)?.let { Triple("stop", it, f.carStop.name) },
        (e["street_object"] as? String)?.let { Triple("object", it, f.streetObject.name) },
        (e["street_object_side"] as? String)?.let { Triple("side", it, f.streetObjectSide.name) },
    )
    if (checks.isEmpty()) return null to ""
    val wrong = checks.filter { it.second != it.third }
    return wrong.isEmpty() to (if (wrong.isEmpty()) "" else "; " + wrong.joinToString(", ") { "${it.first} got ${it.third}, want ${it.second}" })
}

private fun grade(r: StoryResult, e: Map<*, *>): Pair<Boolean, String> {
    if (e["not_supported"] == true) {
        return if (r is StoryResult.NotSupported) true to "turned down: ${r.reason}" else false to "should be turned down, got $r"
    }
    return when (r) {
        is StoryResult.Ask -> false to "still asking: ${r.question}"
        is StoryResult.NotSupported -> false to "wrongly turned down: ${r.reason}"
        is StoryResult.Ready -> {
            val sc = r.scenario
            val got = "${sc.yourMovement} ${sc.other} ${sc.otherApproach}"
            val want = "${e["movement"]} ${e["road_user"]} ${e["approach"]}"
            val speedOk = listOf(e["car_kmh"] to sc.yourSpeedKmh, e["other_kmh"] to sc.otherSpeedKmh).all { (w, g) ->
                w == null || abs(g - (w as Number).toDouble()) <= 0.15 * w.toDouble()
            }
            (got == want && speedOk) to (if (got == want) got else "got $got, want $want") +
                (if (!speedOk) " (speeds ${sc.yourSpeedKmh}/${sc.otherSpeedKmh})" else "")
        }
    }
}
