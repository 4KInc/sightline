package com.heartlinmachado.sightline.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** The lean shown in "They appeared after you leaned N cm" is the lean at the moment they first become recognisable. */
class LeanRevealTest {
    private val hidden = false
    private val seen = true

    @Test fun savesTheLeanAtTheFrameTheyFirstAppear() {
        val r = LeanReveal()
        r.update(playing = false, leanCm = 2, before = hidden, now = hidden)
        r.update(playing = false, leanCm = 4, before = hidden, now = hidden)
        r.update(playing = false, leanCm = 5, before = hidden, now = seen)
        assertEquals(5, r.revealedCm)
        // Leaning further doesn't change it, and neither does losing them again.
        r.update(playing = false, leanCm = 8, before = seen, now = seen)
        r.update(playing = false, leanCm = 12, before = seen, now = hidden)
        r.update(playing = false, leanCm = 15, before = hidden, now = seen)
        assertEquals(5, r.revealedCm)
    }

    @Test fun ignoresTimeMovingOnAndTinyHeadWobbles() {
        val r = LeanReveal()
        r.update(playing = true, leanCm = 6, before = hidden, now = seen)
        assertNull(r.revealedCm)
        r.update(playing = false, leanCm = 1, before = hidden, now = seen)
        assertNull(r.revealedCm)
    }

    @Test fun resetClearsIt() {
        val r = LeanReveal()
        r.update(playing = false, leanCm = 5, before = hidden, now = seen)
        r.reset()
        assertNull(r.revealedCm)
    }

    @Test fun message() {
        assertEquals("They appeared after you leaned 5 cm.", leanRevealText(5))
    }
}
