package jp.local.bokashi

import org.junit.Assert.*
import org.junit.Test

class PhotoSizeTest {
    @Test
    fun normalSizeNeverUpscalesAndBoundaryIsInclusive() {
        val size = PhotoSize(4000, 3000)
        assertSame(size, size.fit(12_000_000))
        assertSame(size, size.fit(32_000_000))
    }

    @Test
    fun resizeUsesBothDisplayedDimensionsAndFitsTheApprovedBudget() {
        assertEquals(PhotoSize(3000, 4000), PhotoSize(6000, 8000).fit(12_000_000))
        val target = PhotoSize(8000, 6000).fit(3_579_139)
        assertTrue(target.pixels <= 3_579_139)
        assertEquals(4.0 / 3, target.width.toDouble() / target.height, .002)
    }

    @Test
    fun extremeDimensionsDoNotOverflowOrProduceZeroPixels() {
        assertEquals(PhotoSize(19, 1), PhotoSize(Int.MAX_VALUE, 1).fit(19))
        assertEquals(PhotoSize(1, 19), PhotoSize(1, Int.MAX_VALUE).fit(19))
        assertEquals(PhotoSize(1, 1), PhotoSize(Int.MAX_VALUE, Int.MAX_VALUE).fit(1))
    }
}
