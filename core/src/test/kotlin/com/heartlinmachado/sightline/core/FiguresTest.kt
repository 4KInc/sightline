package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The maths must only aim at points that are part of the drawn figure. */
class FiguresTest {
    @Test fun everySamplePointLiesOnTheDrawnFigure() {
        for (kind in RoadUserKind.entries) {
            for (p in kind.figure.points) {
                assertTrue("${kind.label} ${p.name} at ${p.at} is on no drawn piece", kind.figure.shapes.any { it.contains(p.at) })
            }
        }
    }

    @Test fun pointsAreTheOnesTheMathsUses() {
        for (kind in RoadUserKind.entries) assertEquals(kind.figure.points.map { it.at }, kind.bodyPoints())
    }

    @Test fun cyclistHasTwelvePointsAndAtMostFourOnTheWheels() {
        val pts = CYCLIST_FIGURE.points
        assertEquals(12, pts.size)
        assertTrue(pts.count { it.region == BodyRegion.WHEEL } <= 4)
    }

    @Test fun bothFiguresHaveUpperBodyPoints() {
        for (kind in RoadUserKind.entries) {
            val regions = kind.figure.points.map { it.region }.toSet()
            assertTrue(kind.label, regions.containsAll(listOf(BodyRegion.HEAD, BodyRegion.SHOULDERS, BodyRegion.TORSO)))
        }
    }

    @Test fun aPointJustOffAPieceIsNotOnIt() {
        val helmet = CYCLIST_FIGURE.shapes.filterIsInstance<FigureShape.Ball>().first { it.paint == FigurePaint.HELMET }
        assertTrue(helmet.contains(helmet.centre))
        assertTrue(!helmet.contains(helmet.centre + Vec3(0.0, helmet.radius + 0.01, 0.0)))
        // The old cyclist grid's front-top point: open air in front of the rider.
        assertTrue(CYCLIST_FIGURE.shapes.none { it.contains(Vec3(0.0, 1.70, 0.875)) })
    }
}
