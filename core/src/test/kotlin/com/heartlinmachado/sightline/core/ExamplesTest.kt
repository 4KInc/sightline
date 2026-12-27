package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Test
import java.io.File

/** The bundled examples must each land a different verdict, worked out from their saved forms. */
class ExamplesTest {
    private val examples: List<Map<*, *>> =
        (MiniJson.parse(File("../app/src/main/assets/examples.json").readText()) as Map<*, *>)["examples"] as List<Map<*, *>>

    private fun verdictOf(i: Int): Verdict {
        val r = StoryForm.fromMap(examples[i]["form"] as Map<*, *>).toResult() as StoryResult.Ready
        return buildReplay(r.scenario)!!.verdict()
    }

    @Test fun threeExamples() = assertEquals(3, examples.size)

    @Test fun firstIsHiddenByThePillar() {
        val v = verdictOf(0)
        assertEquals(VerdictKind.HIDDEN_BY_CAR, v.kind)
        assertEquals(BlockerKind.LEFT_PILLAR, v.part)
    }

    @Test fun firstStatesBothSpeedsSoThereIsNoSweep() {
        val r = StoryForm.fromMap(examples[0]["form"] as Map<*, *>).toResult() as StoryResult.Ready
        assert(FormField.CAR_SPEED !in r.assumed && FormField.OTHER_SPEED !in r.assumed) { r.assumed }
        assertEquals(40.2, r.scenario.yourSpeedKmh, 0.5)
        assertEquals(17.7, r.scenario.otherSpeedKmh, 0.5)
        assertEquals(null, sweepVerdicts(r.scenario, guessCar = false, guessOther = false))
    }

    @Test fun secondIsHiddenByTheVan() {
        val v = verdictOf(1)
        assertEquals(VerdictKind.HIDDEN_BY_STREET, v.kind)
        assertEquals(StreetObjectType.PARKED_VAN, v.objectType)
    }

    @Test fun thirdWasInView() = assertEquals(VerdictKind.IN_VIEW, verdictOf(2).kind)
}
