package jp.local.bokashi

import org.junit.Assert.*
import org.junit.Test

class DetectionReviewTest {
    private val face = Candidate(Box(.1f, .1f, .3f, .3f), "face", .9f)
    private val person = face.copy(kind = "person")

    @Test
    fun aLateIncreaseMarksEarlierFramesAndPreservesExistingReasons() {
        val review = DetectionReview(4)
        val marks = MutableList(4) { FrameMark(it.toLong(), emptyList()) }
        marks[1] = marks[1].copy(issue = "対象を見失いました")
        review.observe(0, listOf(face, person), false)
        review.observe(1, listOf(face, person), false)
        review.observe(2, listOf(face, face, person), false)
        review.observe(3, listOf(face, face, person, person), false)
        review.markEarlierMisses(marks)
        assertTrue(marks[0].issue.contains("顔と全身"))
        assertEquals("対象を見失いました", marks[1].issue)
        assertTrue(marks[2].issue.contains("全身"))
        assertEquals("", marks[3].issue)
    }

    @Test
    fun configuredCountsAreIndependentForFacesAndBodies() {
        val review = DetectionReview(1)
        review.observe(0, listOf(face, person, person), false)
        assertEquals("", review.belowMinimum(0, 0, 2))
        assertTrue(review.belowMinimum(0, 2, 0).contains("顔 1 / 2件"))
        val both = review.belowMinimum(0, 2, 3)
        assertTrue(both.contains("顔 1 / 2件") && both.contains("全身 2 / 3件"))
    }

    @Test
    fun cameraCutsAnchorsAndExplicitManualIntervalsSeparateCounts() {
        val review = DetectionReview(6)
        val marks = MutableList(6) { FrameMark(it.toLong(), emptyList()) }
        review.observe(0, listOf(face), false)
        review.observe(1, listOf(face, face), true)
        review.manual(2)
        review.manual(3)
        review.observe(4, listOf(face, face, face), true)
        review.observe(5, listOf(face, face, face), false)
        review.markEarlierMisses(marks)
        assertTrue(marks.all { it.issue.isEmpty() })
    }
}
