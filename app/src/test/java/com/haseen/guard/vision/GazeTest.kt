package com.haseen.guard.vision

import com.haseen.guard.policy.GazeLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GazeTest {
    private fun d(p: BodyPart, s: Float, l: Float = 100f, t: Float = 100f, r: Float = 140f, b: Float = 140f) = Detection(p, s, Box(l, t, r, b))

    @Test fun swimwearIsCoveredFromTheFirstLevel() {
        val bikini = Scores(listOf(d(BodyPart.FEMALE_BREAST_COVERED, 0.7f), d(BodyPart.FACE_FEMALE, 0.8f, 105f, 60f, 125f, 85f)))
        assertEquals(1, Gaze.regions(bikini, GazeLevel.MODEST, 320).size)
        assertTrue(Gaze.regions(bikini, GazeLevel.OFF, 320).isEmpty())
    }

    @Test fun bareStomachOnlyCountsOnAWoman() {
        val man = Scores(listOf(d(BodyPart.BELLY_EXPOSED, 0.8f), d(BodyPart.FACE_MALE, 0.9f)))
        assertTrue(Gaze.regions(man, GazeLevel.STRICT, 320).isEmpty())
        val woman = Scores(listOf(d(BodyPart.BELLY_EXPOSED, 0.8f), d(BodyPart.FACE_FEMALE, 0.9f, 105f, 40f, 125f, 60f)))
        assertTrue(Gaze.regions(woman, GazeLevel.MODEST, 320).isEmpty())
        val region = Gaze.regions(woman, GazeLevel.STRICT, 320).single()
        assertTrue("the cover grows to include her face", region.top <= 40f)
    }

    @Test fun anyWomanAtTheTopLevel() {
        val portrait = Scores(listOf(d(BodyPart.FACE_FEMALE, 0.8f)))
        assertTrue(Gaze.regions(portrait, GazeLevel.STRICT, 320).isEmpty())
        assertEquals(1, Gaze.regions(portrait, GazeLevel.ALL_WOMEN, 320).size)
    }

    @Test fun separatePeopleGetSeparateCovers() {
        val two = Scores(listOf(d(BodyPart.FEMALE_BREAST_COVERED, 0.7f, 10f, 10f, 40f, 40f), d(BodyPart.BUTTOCKS_COVERED, 0.7f, 250f, 250f, 290f, 290f)))
        assertEquals(2, Gaze.regions(two, GazeLevel.MODEST, 320).size)
        Gaze.regions(two, GazeLevel.MODEST, 320).forEach { assertTrue(it.left >= 0f && it.right <= 320f) }
    }
}
