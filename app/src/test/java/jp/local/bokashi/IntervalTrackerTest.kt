package jp.local.bokashi

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class IntervalTrackerTest {
    private val tile = ByteArray(20 * 18).also { Random(42).nextBytes(it) }

    private fun frame(vararg left: Int, background: Int = 60, chroma: Int = 128): IntervalImage {
        val pixels = ByteArray(120 * 80) { background.toByte() }
        for (x in left) for (y in 0 until 18) tile.copyInto(
            pixels,
            (30 + y) * 120 + x,
            y * 20,
            (y + 1) * 20,
        )
        val color = GrayFrame(120, 80, ByteArray(pixels.size) { chroma.toByte() })
        return IntervalImage(GrayFrame(120, 80, pixels), color, color)
    }

    private fun box(x: Int) = Box(x / 120f, 30 / 80f, (x + 20) / 120f, 48 / 80f)

    @Test
    fun followsASeedInEachDirection() {
        for (step in listOf(-2, 2)) {
            val track = IntervalTracker(frame(40), box(40))
            for (i in 1..5) {
                val x = 40 + i * step
                assertTrue(requireNotNull(track.next(frame(x), emptyList())).overlap(box(x)) > .8f)
            }
        }
    }

    @Test
    fun occlusionIsABarrierEvenWhenTheSamePatchReturns() {
        val track = IntervalTracker(frame(40), box(40))
        assertNull(track.next(frame(), emptyList()))
        assertNull(track.next(frame(40), emptyList()))
    }

    @Test
    fun stopsAtCutOrOverlappingSubject() {
        assertNull(
            IntervalTracker(frame(40), box(40)).next(frame(40, background = 225), emptyList())
        )
        assertNull(IntervalTracker(frame(40), box(40)).next(frame(42), listOf(box(43))))
        assertNull(IntervalTracker(frame(40), box(40)).next(frame(40, chroma = 175), emptyList()))
    }

    @Test
    fun confirmedCorrectionsKeepOtherMasksAndIndependentWarnings() {
        val old = List(3) { FrameMark(it.toLong(), listOf(box(76)), "要確認") }
        val edit =
            IntervalRepair(0..1, listOf(box(38), box(40)), 0, IntervalRepair.fingerprint(old, 0..1))
        val accepted = old.toMutableList()
        edit.apply(accepted, 0, emptyMap())
        assertEquals(listOf("", "", "要確認"), accepted.map { it.issue })
        assertEquals(listOf(box(76), box(38)), accepted[0].boxes)

        val pending = old.toMutableList()
        edit.copy(confirmed = false).apply(pending, 0, emptyMap())
        assertEquals("要確認", pending[1].issue)
        val changed = old.toMutableList()
        changed[0] = old[0].copy(boxes = emptyList())
        edit.apply(changed, 0, emptyMap())
        assertTrue(changed[0].issue.isNotEmpty())

        val newer = old.toMutableList()
        edit.apply(newer, 2, mapOf(0 to Anchor(listOf(box(76)), false, 2)))
        assertEquals(old[0], newer[0])
        assertEquals(listOf(box(76), box(40)), newer[1].boxes)
        assertTrue(newer[1].issue.isNotEmpty())
    }
}
