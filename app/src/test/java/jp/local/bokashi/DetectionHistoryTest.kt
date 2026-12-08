package jp.local.bokashi

import org.junit.Assert.assertEquals
import org.junit.Test

class DetectionHistoryTest {
    private val a = Candidate(Box(.1f, .1f, .4f, .5f), "face", .9f)
    private val b = Candidate(Box(.55f, .12f, .85f, .52f), "face", .85f)

    @Test
    fun tracksConsecutiveMissesEvenWithAnotherPersonVisible() {
        val h = DetectionHistory()
        assertEquals(0, h.update(listOf(a, b), false))
        repeat(5) { assertEquals(1, h.update(listOf(a), false)) }
        assertEquals(0, h.update(listOf(b, a), false))
    }

    @Test
    fun twoPriorSubjectsCannotBothMatchOneNewBox() {
        val h = DetectionHistory()
        h.update(listOf(a, a.copy(box = a.box.move(.04f, 0f))), false)
        assertEquals(1, h.update(listOf(a), false))
        assertEquals(0, h.update(listOf(a), true))
    }
}
