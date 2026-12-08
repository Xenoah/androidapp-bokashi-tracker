package jp.local.bokashi

import org.junit.Assert.assertEquals
import org.junit.Test

class SdrMatrixTest {
    @Test
    fun anUntintedGrayUsesTheDeclaredRange() {
        assertEquals(0xff000000.toInt(), SdrMatrix.BT601_LIMITED.argb(16, 128, 128))
        assertEquals(0xffffffff.toInt(), SdrMatrix.BT709_LIMITED.argb(235, 128, 128))
        assertEquals(0xff101010.toInt(), SdrMatrix.BT601_FULL.argb(16, 128, 128))
        assertEquals(0xffebebeb.toInt(), SdrMatrix.BT709_FULL.argb(235, 128, 128))
    }

    @Test
    fun redChromaUsesTheSourceLumaCoefficients() {
        // Published 8-bit studio-range values for a saturated red in SMPTE-170M and BT.709.
        val a = SdrMatrix.BT601_LIMITED.argb(81, 90, 240)
        val b = SdrMatrix.BT709_LIMITED.argb(63, 102, 240)
        for (color in listOf(a, b)) {
            assertEquals(255.0, ((color shr 16) and 255).toDouble(), 1.0)
            assertEquals(0.0, ((color shr 8) and 255).toDouble(), 1.0)
            assertEquals(0.0, (color and 255).toDouble(), 1.0)
        }
    }
}
