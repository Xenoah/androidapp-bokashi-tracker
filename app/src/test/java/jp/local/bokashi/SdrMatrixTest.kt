package jp.local.bokashi

import org.junit.Assert.assertEquals
import org.junit.Test

class SdrMatrixTest {
    @Test
    fun fullRangeSamplesKeepTheirAppearanceWhenWrittenWithLimitedRangeSignaling() {
        val frame = Planar(4, 2)
        for (i in frame.y.indices) frame.y[i] = (i * 255 / 7).toByte()
        frame.u[0] = 0
        frame.u[1] = 128.toByte()
        frame.v[0] = 255.toByte()
        frame.v[1] = 128.toByte()
        frame.convertFullToLimitedRange()
        assertEquals(listOf(16, 47, 78, 110, 141, 172, 203, 235), frame.y.map { it.toInt() and 255 })
        assertEquals(listOf(16, 128), frame.u.map { it.toInt() and 255 })
        assertEquals(listOf(240, 128), frame.v.map { it.toInt() and 255 })
        for (i in frame.y.indices) {
            val rgb = SdrMatrix.BT709_LIMITED.argb(frame.y[i].toInt() and 255, 128, 128)
            assertEquals((i * 255 / 7).toDouble(), (rgb and 255).toDouble(), 1.0)
        }
    }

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
