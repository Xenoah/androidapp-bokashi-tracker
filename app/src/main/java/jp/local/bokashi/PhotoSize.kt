package jp.local.bokashi

import kotlin.math.sqrt

data class PhotoSize(val width: Int, val height: Int) {
    init {
        require(width > 0 && height > 0)
    }

    val pixels
        get() = width.toLong() * height

    fun fit(budget: Long): PhotoSize {
        require(budget > 0)
        if (pixels <= budget) return this
        val scale = sqrt(budget.toDouble() / pixels)
        // An extreme panorama still needs at least one row or column.
        val w =
            (width * scale)
                .toInt()
                .coerceAtLeast(1)
                .coerceAtMost(minOf(budget, Int.MAX_VALUE.toLong()).toInt())
        val h =
            (height * scale)
                .toInt()
                .coerceAtLeast(1)
                .coerceAtMost(minOf(budget / w, Int.MAX_VALUE.toLong()).toInt())
        return PhotoSize(w, h)
    }
}
