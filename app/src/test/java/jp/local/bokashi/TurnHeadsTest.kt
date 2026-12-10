package jp.local.bokashi

import org.junit.Assert.*
import org.junit.Test

class TurnHeadsTest {
    private val shirt = floatArrayOf(1f, 0f)
    private val otherShirt = floatArrayOf(0f, 1f)
    private val person = Box(.28f, .10f, .57f, .94f)
    private val face = Candidate(Box(.36f, .13f, .48f, .26f), "face", .95f)
    private val results = mutableMapOf<Int, Box>()
    private val tracks = TurnHeads { frame, _, box -> results[frame] = box }

    private fun frame(
        i: Int,
        people: List<Box>,
        faces: List<Candidate> = emptyList(),
        colour: FloatArray = shirt,
    ) = tracks.observe(i, people.map { TurnBody(it, colour, true) }, faces) { colour }

    @Test
    fun laterFaceAnchorsThePrefixAndIndependentRearViewsFollowMotion() {
        for (i in 0..8) {
            val dx = .02f * i
            frame(
                i,
                listOf(person.move(dx, 0f)),
                if (i == 3) listOf(face.copy(box = face.box.move(dx, 0f))) else emptyList(),
            )
        }
        assertEquals((0..8).toSet(), results.keys)
        for (i in 0..8) {
            assertTrue(results.getValue(i).contains(.42f + .02f * i, .20f))
            assertFalse(results.getValue(i).contains(.42f + .02f * i, .80f))
        }
    }

    @Test
    fun observedProfileCanBridgeANarrowSilhouetteOnlyWithMatchingShirt() {
        frame(0, listOf(person))
        frame(1, emptyList(), listOf(face))
        frame(2, listOf(person))
        assertEquals(setOf(0, 1, 2), results.keys)
        tracks.reset()
        frame(3, listOf(person))
        frame(4, emptyList(), listOf(face), otherShirt)
        assertFalse(results.containsKey(3))
        assertFalse(results.containsKey(4))
    }

    @Test
    fun stableRearViewsContinueAndNeverSatisfyAMinimumOfOneVisibleFace() {
        frame(0, listOf(person), listOf(face))
        for (i in 1..900) frame(i, listOf(person))
        assertEquals(901, results.size)
        val review = DetectionReview(1)
        review.observe(0, listOf(Candidate(results.getValue(900), "face", 0f)), false)
        assertTrue(review.belowMinimum(0, 1, 0, detectedFaces = 0).contains("顔 0 / 1件"))
    }

    @Test
    fun lowConfidenceBodyRequiresAnObservedFaceOnThatFrame() {
        val low = TurnBody(person, shirt, true, needsFace = true)
        frame(0, listOf(person), listOf(face))
        tracks.observe(1, listOf(low), listOf(face)) { shirt }
        assertTrue(tracks.observe(2, listOf(low), emptyList()) { shirt })
        frame(3, listOf(person))
        assertEquals(setOf(0, 1), results.keys)
    }

    @Test
    fun crossingReplacementAndCutDoNotCarryAHeadIntoAnotherShot() {
        frame(0, listOf(person), listOf(face))
        assertTrue(frame(1, listOf(person, person.move(.08f, 0f))))
        frame(2, listOf(person))
        tracks.reset()
        frame(3, listOf(person), listOf(face))
        assertTrue(frame(4, listOf(person), colour = otherShirt))
        frame(5, listOf(person), colour = otherShirt)
        assertEquals(setOf(0, 3), results.keys)
        tracks.reset()
        frame(6, listOf(person))
        assertFalse(results.containsKey(6))
    }
}
