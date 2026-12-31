package com.heartlinmachado.sightline.content

import com.pico.spatial.core.math.Vector3
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Test
import kotlin.math.PI

class TableSpotTest {
    private val start = TableSpot(Vector3(0.1f, 0.8f, -1.2f), 0.2, 0.02f, TableSpot.Source.TABLE, onSurface = true)

    @Test fun turnAddsYaw() {
        assertEquals(0.5, start.turnedBy(0.3).yaw, 1e-9)
    }

    @Test fun turnWraps() {
        assertEquals(3.5 - 2 * PI, start.copy(yaw = 3.0).turnedBy(0.5).yaw, 1e-9)
    }

    @Test fun turnWrapsTheOtherWay() {
        assertEquals(-3.5 + 2 * PI, start.copy(yaw = -3.0).turnedBy(-0.5).yaw, 1e-9)
    }

    @Test fun turnToExactlyMinusPiGivesPi() {
        assertEquals(PI, start.copy(yaw = 0.0).turnedBy(-PI).yaw, 0.0)
        assertEquals(PI, start.copy(yaw = PI).turnedBy(0.0).yaw, 0.0)
    }

    @Test fun turnKeepsPlace() {
        val t = start.turnedBy(1.0)
        assertSame(start.position, t.position)
        assertEquals(start.scale, t.scale, 0f)
        assertEquals(start.onSurface, t.onSurface)
        assertEquals(start.source, t.source)
    }

    @Test fun settledMarksMoved() {
        val s = start.turnedBy(0.4).turnSettled()
        assertEquals(TableSpot.Source.MOVED, s.source)
        assertEquals(0.6, s.yaw, 1e-9)
    }
}
