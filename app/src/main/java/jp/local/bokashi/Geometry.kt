package jp.local.bokashi

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Coordinates on the displayed, orientation-corrected image. */
data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    init {
        require(
            left >= 0f && top >= 0f && right <= 1f && bottom <= 1f && left < right && top < bottom
        )
    }

    val width
        get() = right - left

    val height
        get() = bottom - top

    fun contains(x: Float, y: Float) = x in left..right && y in top..bottom

    fun move(dx: Float, dy: Float): Box {
        val x = dx.coerceIn(-left, 1f - right)
        val y = dy.coerceIn(-top, 1f - bottom)
        return Box(
            (left + x).coerceAtLeast(0f),
            (top + y).coerceAtLeast(0f),
            (right + x).coerceAtMost(1f),
            (bottom + y).coerceAtMost(1f),
        )
    }

    companion object {
        fun between(x: Float, y: Float, endX: Float, endY: Float): Box? {
            val a = x.coerceIn(0f, 1f)
            val b = y.coerceIn(0f, 1f)
            val c = endX.coerceIn(0f, 1f)
            val d = endY.coerceIn(0f, 1f)
            if (abs(a - c) < 0.003f || abs(b - d) < 0.003f) return null
            return Box(min(a, c), min(b, d), max(a, c), max(b, d))
        }
    }
}

fun Box.overlap(other: Box): Float {
    val w = (min(right, other.right) - max(left, other.left)).coerceAtLeast(0f)
    val h = (min(bottom, other.bottom) - max(top, other.top)).coerceAtLeast(0f)
    val intersection = w * h
    return intersection / (width * height + other.width * other.height - intersection)
}
