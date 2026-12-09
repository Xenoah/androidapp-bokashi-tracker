package jp.local.bokashi

import kotlin.random.Random
import org.junit.Assert.*
import org.junit.Test

class TrackerTest {
    @Test
    fun onlyTheAffectedAndroid11ArmTranslatorUsesTheLightweightTracker() {
        val image = "sdk_gphone_x86_64"
        val arm = "/sample/lib/arm64"
        assertFalse(ObjectTracks.supportsVit(30, image, "ranchu", arm))
        assertTrue(ObjectTracks.supportsVit(30, image, "ranchu", "/sample/lib/x86_64"))
        assertTrue(ObjectTracks.supportsVit(30, "phone", "phone", arm))
        assertTrue(ObjectTracks.supportsVit(35, image, "ranchu", arm))
    }

    private val tile = ByteArray(32 * 28).also { Random(160).nextBytes(it) }

    private fun frame(x: Int, flat: Boolean = false): GrayFrame {
        val a = ByteArray(120 * 80) { 40 }
        if (!flat)
            for (y in 0 until 28) for (dx in 0 until 32) a[(18 + y) * 120 + x + dx] =
                tile[y * 32 + dx]
        return GrayFrame(120, 80, a)
    }

    private fun box(x: Int) = Box(x / 120f, 18 / 80f, (x + 32) / 120f, 46 / 80f)

    @Test
    fun followsAcrossTwentyFrames() {
        val track = PatchTracker(frame(10), box(10))
        for (i in 1..20) {
            val next = track.advance(frame(10 + 2 * i))
            assertNotNull("frame $i", next)
            assertTrue("frame $i: $next", next!!.overlap(box(10 + 2 * i)) > .82f)
        }
    }

    @Test
    fun missingTargetStops() {
        assertNull(PatchTracker(frame(10), box(10)).advance(frame(10, true)))
    }

    @Test
    fun texturelessSelectionRequiresReview() {
        assertNull(PatchTracker(frame(10, true), box(10)).advance(frame(10, true)))
    }

    @Test
    fun hardCutIsDetected() {
        assertTrue(GrayFrame(120, 80, ByteArray(9600) { 230.toByte() }).differsFrom(frame(10)))
    }

    @Test
    fun partlyOverlappingBoxesHaveCorrectIou() {
        assertEquals(1f / 3f, Box(0f, 0f, .5f, 1f).overlap(Box(.25f, 0f, .75f, 1f)), .00001f)
    }
}
