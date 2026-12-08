package jp.local.bokashi

import android.media.MediaFormat
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AvcColorTest {
    private fun hex(s: String) = s.chunked(2).map { it.toInt(16).toByte() }.toByteArray()

    @Test
    fun matrixIsIndependentOfUnspecifiedPrimariesInTheFourGeneratedCharts() {
        for ((signal, standard, range) in
            listOf(
                Triple(
                    "e04040c8",
                    MediaFormat.COLOR_STANDARD_BT601_PAL,
                    MediaFormat.COLOR_RANGE_FULL,
                ),
                Triple(
                    "a04040c8",
                    MediaFormat.COLOR_STANDARD_BT601_PAL,
                    MediaFormat.COLOR_RANGE_LIMITED,
                ),
                Triple("e0404028", MediaFormat.COLOR_STANDARD_BT709, MediaFormat.COLOR_RANGE_FULL),
                Triple(
                    "a0404028",
                    MediaFormat.COLOR_STANDARD_BT709,
                    MediaFormat.COLOR_RANGE_LIMITED,
                ),
            )) {
            val sps = hex("42c00ad9030da6" + signal + "0000030008000003003078913240")
            assertEquals(VideoColor(standard, range), VideoColor.fromSps(sps, 0))
        }
    }

    @Test
    fun truncatedSignalCannotBorrowBitsFromTheFollowingNalUnit() {
        val bytes = hex("42c00ad9030da6e04040280000030008000003003078913240")
        assertNull(VideoColor.fromSps(bytes, 0, 7))
        assertNull(VideoColor.fromSps(byteArrayOf(0, 0, 0, 0), 0))
    }
}
