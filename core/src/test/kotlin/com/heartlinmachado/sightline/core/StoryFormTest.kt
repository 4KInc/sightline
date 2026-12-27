package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StoryFormTest {
    private fun form(
        teller: String = "DRIVER", movement: String = "STRAIGHT", user: String = "CYCLIST",
        from: String = "FROM_LEFT", car: Double? = null, other: Double? = null,
        stated: List<String> = listOf("CAR_MOVEMENT", "ROAD_USER", "CAME_FROM", "CAR_STOP"),
        usable: Boolean = true, notSupported: String? = null, question: String? = null,
        stop: String? = "NO_STOP",
    ) = StoryForm.fromJson(
        MiniJson.write(
            mapOf(
                "usable" to usable, "not_supported" to notSupported, "teller" to teller,
                "car_movement" to movement, "road_user" to user, "came_from" to from,
                "car_speed_kmh" to car, "other_speed_kmh" to other, "stated" to stated,
                "question" to question, "summary" to "A near miss.",
            ) + (if (stop != null) mapOf("car_stop" to stop) else emptyMap())
        )
    )

    @Test fun driverStoryMapsStraightThrough() {
        val r = form().toResult() as StoryResult.Ready
        assertEquals(Movement.STRAIGHT, r.scenario.yourMovement)
        assertEquals(OtherApproach.FROM_LEFT, r.scenario.otherApproach)
        assertEquals(RoadUserKind.CYCLIST, r.scenario.other)
        assertEquals(DEFAULT_CAR_STRAIGHT_KMH, r.scenario.yourSpeedKmh, 0.0)
        assertEquals(setOf(FormField.CAR_SPEED, FormField.OTHER_SPEED), r.assumed)
    }

    @Test fun cyclistTellerIsTurnedIntoTheCarsFrame() {
        // "A car from my left" told by the cyclist: the cyclist came from the car's right.
        val r = form(teller = "CYCLIST", from = "FROM_LEFT").toResult() as StoryResult.Ready
        assertEquals(OtherApproach.FROM_RIGHT, r.scenario.otherApproach)
        assertEquals(OtherApproach.FROM_LEFT, toCarFrame(Teller.PEDESTRIAN, FormDirection.FROM_RIGHT))
        assertEquals(OtherApproach.ONCOMING, toCarFrame(Teller.CYCLIST, FormDirection.ONCOMING))
        assertEquals(OtherApproach.SAME_DIRECTION, toCarFrame(Teller.CYCLIST, FormDirection.SAME_DIRECTION))
    }

    @Test fun pedestrianTellerOverridesRoadUser() {
        val r = form(teller = "PEDESTRIAN", user = "CYCLIST", from = "FROM_RIGHT").toResult() as StoryResult.Ready
        assertEquals(RoadUserKind.PEDESTRIAN, r.scenario.other)
        assertEquals(DEFAULT_PEDESTRIAN_KMH, r.scenario.otherSpeedKmh, 0.0)
        assertTrue(FormField.ROAD_USER !in r.assumed)
    }

    @Test fun unknownDirectionAsksTheModelsQuestion() {
        val r = form(from = "UNKNOWN", question = "Which side did the bike come from?").toResult()
        assertEquals(StoryResult.Ask("Which side did the bike come from?"), r)
        val fallback = form(from = "UNKNOWN").toResult() as StoryResult.Ask
        assertTrue(fallback.question.contains("left"))
    }

    @Test fun pathsThatNeverCrossAskInsteadOfGuessing() {
        val r = form(movement = "STRAIGHT", from = "ONCOMING").toResult()
        assertTrue(r is StoryResult.Ask)
        assertTrue((r as StoryResult.Ask).question.contains("wouldn't cross"))
    }

    @Test fun unsupportedStoriesSayWhy() {
        val r = form(usable = false, notSupported = "It happened at a roundabout.").toResult()
        assertEquals(StoryResult.NotSupported("It happened at a roundabout."), r)
    }

    @Test fun statedSpeedsAreUsedAndClamped() {
        val r = form(car = 40.0, other = 120.0, stated = listOf("CAR_MOVEMENT", "ROAD_USER", "CAME_FROM", "CAR_SPEED", "OTHER_SPEED", "CAR_STOP"))
            .toResult() as StoryResult.Ready
        assertEquals(40.0, r.scenario.yourSpeedKmh, 0.0)
        assertEquals(45.0, r.scenario.otherSpeedKmh, 0.0)
        assertTrue(r.assumed.isEmpty())
    }

    @Test fun missingMovementAndRoadUserAreAssumed() {
        val r = form(movement = "UNKNOWN", user = "UNKNOWN", stated = listOf("CAME_FROM")).toResult() as StoryResult.Ready
        assertEquals(Movement.STRAIGHT, r.scenario.yourMovement)
        assertTrue(FormField.CAR_MOVEMENT in r.assumed && FormField.ROAD_USER in r.assumed)
    }

    @Test fun stoppedCarIsCarriedIntoTheScene() {
        val r = form(stop = "STOPPED").toResult() as StoryResult.Ready
        assertEquals(CarStop.STOPPED, r.scenario.carStop)
        assertTrue(FormField.CAR_STOP !in r.assumed)
    }

    @Test fun rolledCarUsesARollingSpeedUnlessOneIsGiven() {
        val r = form(stop = "ROLLED").toResult() as StoryResult.Ready
        assertEquals(CarStop.ROLLED, r.scenario.carStop)
        assertEquals(DEFAULT_CAR_ROLLING_KMH, r.scenario.yourSpeedKmh, 0.0)
        val given = form(stop = "ROLLED", car = 18.0, stated = listOf("CAR_MOVEMENT", "ROAD_USER", "CAME_FROM", "CAR_STOP", "CAR_SPEED"))
            .toResult() as StoryResult.Ready
        assertEquals(18.0, given.scenario.yourSpeedKmh, 0.0)
    }

    @Test fun unknownStopKeepsTheCarMovingAndMarksItAGuess() {
        for (stop in listOf("UNKNOWN", null)) {
            val r = form(stop = stop, stated = listOf("CAR_MOVEMENT", "ROAD_USER", "CAME_FROM")).toResult() as StoryResult.Ready
            assertEquals(CarStop.NO_STOP, r.scenario.carStop)
            assertTrue(FormField.CAR_STOP in r.assumed)
        }
    }

    @Test fun schemaHasCarStop() {
        val s = MiniJson.parse(StoryForm.SCHEMA_JSON) as Map<*, *>
        val p = (s["properties"] as Map<*, *>)["car_stop"] as Map<*, *>
        assertEquals(listOf("STOPPED", "ROLLED", "NO_STOP", "UNKNOWN"), p["enum"])
    }

    @Test fun schemaRequiresEveryProperty() {
        val s = MiniJson.parse(StoryForm.SCHEMA_JSON) as Map<*, *>
        val props = (s["properties"] as Map<*, *>).keys
        assertEquals(props, (s["required"] as List<*>).toSet())
        assertEquals(false, s["additionalProperties"])
    }

    @Test fun jsonRoundTrip() {
        val v = mapOf("a" to listOf(1.5, true, null, "x\"y\n"), "b" to mapOf("c" to -2.0))
        assertEquals(v, MiniJson.parse(MiniJson.write(v)))
    }

    /** Every expected scene in the test stories must be one the replay can actually build. */
    @Test fun everyExpectedSceneInTheTestSetReplays() {
        val text = javaClass.getResource("/stories.json")!!.readText()
        val stories = (MiniJson.parse(text) as Map<*, *>)["stories"] as List<*>
        assertEquals(20, stories.size)
        for (s in stories) {
            val e = (s as Map<*, *>)["expect"] as Map<*, *>
            if (e["not_supported"] == true) continue
            val sc = Scenario(
                yourMovement = Movement.valueOf(e["movement"] as String),
                other = RoadUserKind.valueOf(e["road_user"] as String),
                otherApproach = OtherApproach.valueOf(e["approach"] as String),
            )
            assertNotNull("${s["id"]} never crosses", buildReplay(sc))
        }
    }
}
