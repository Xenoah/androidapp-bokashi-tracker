package jp.local.bokashi

import org.junit.Assert.*
import org.junit.Test

class GeometryTest {
    @Test
    fun reverseDragAndBoundary() {
        assertEquals(Box(0f, .2f, .9f, 1f), Box.between(.9f, 1.1f, -.1f, .2f))
    }

    @Test
    fun lineHasNoArea() {
        assertNull(Box.between(.4f, 0f, .4f, 1f))
    }

    @Test
    fun moveStaysOnImage() {
        val b = Box(.2f, .3f, .5f, .9f).move(-1f, 1f)
        assertEquals(0f, b.left, 0f)
        assertEquals(1f, b.bottom, .0001f)
        assertEquals(.3f, b.width, .0001f)
        assertEquals(.6f, b.height, .0001f)
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidCoordinatesRejected() {
        Box(Float.NaN, 0f, 1f, 1f)
    }
}
