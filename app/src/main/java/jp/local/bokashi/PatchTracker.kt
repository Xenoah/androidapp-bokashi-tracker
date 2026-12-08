package jp.local.bokashi

import kotlin.math.*

class GrayFrame(val width: Int, val height: Int, val pixels: ByteArray) {
    init {
        require(width > 0 && height > 0 && pixels.size == width * height)
    }

    fun sample(x: Float, y: Float): Int {
        val px = (x * width - .5f).coerceIn(0f, (width - 1).toFloat())
        val py = (y * height - .5f).coerceIn(0f, (height - 1).toFloat())
        val ix = px.toInt()
        val iy = py.toInt()
        val nx = min(ix + 1, width - 1)
        val ny = min(iy + 1, height - 1)
        val fx = px - ix
        val fy = py - iy
        fun at(xx: Int, yy: Int) = pixels[yy * width + xx].toInt() and 255
        val top = at(ix, iy) * (1f - fx) + at(nx, iy) * fx
        val bottom = at(ix, ny) * (1f - fx) + at(nx, ny) * fx
        return (top * (1f - fy) + bottom * fy).roundToInt()
    }

    fun differsFrom(prior: GrayFrame): Boolean {
        var sum = 0
        for (y in 0 until 10) for (x in 0 until 16) {
            val u = (x + .5f) / 16
            val v = (y + .5f) / 10
            sum += abs(sample(u, v) - prior.sample(u, v))
        }
        return sum > 160 * 55
    }
}

/** Conservative local template matching. Ambiguous matches stop the track. */
class PatchTracker(frame: GrayFrame, initial: Box) {
    var box = initial
        private set

    private val side = 10
    private val count = side * side
    private val anchor = FloatArray(count)
    private val reference = FloatArray(count)
    private val probe = FloatArray(count)
    private val textured: Boolean
    private var vx = 0f
    private var vy = 0f

    init {
        textured = extract(frame, box, anchor) > 8f
        anchor.copyInto(reference)
    }

    private fun extract(frame: GrayFrame, b: Box, out: FloatArray): Float {
        var mean = 0f
        for (y in 0 until side) for (x in 0 until side) {
            val value =
                frame
                    .sample(
                        b.left + (x + .5f) * b.width / side,
                        b.top + (y + .5f) * b.height / side,
                    )
                    .toFloat()
            out[y * side + x] = value
            mean += value
        }
        mean /= count
        var sum = 0f
        for (i in out.indices) {
            out[i] -= mean
            sum += out[i] * out[i]
        }
        val deviation = sqrt(sum / count)
        if (deviation > 0f) for (i in out.indices) out[i] /= deviation
        return deviation
    }

    private fun similarity(frame: GrayFrame, b: Box): Float {
        if (extract(frame, b, probe) < 6f) return -1f
        var fromAnchor = 0f
        var recent = 0f
        for (i in probe.indices) {
            fromAnchor += anchor[i] * probe[i]
            recent += reference[i] * probe[i]
        }
        return (.55f * fromAnchor + .45f * recent) / count
    }

    fun advance(frame: GrayFrame): Box? {
        if (!textured) return null
        val old = box
        val predicted = old.move(vx, vy)
        val radiusX = (old.width * frame.width * .55f).roundToInt().coerceIn(5, 24)
        val radiusY = (old.height * frame.height * .55f).roundToInt().coerceIn(5, 24)
        val step = max(1, min(radiusX, radiusY) / 4)
        var best = predicted
        var score = similarity(frame, predicted)
        val coarse = mutableListOf<Pair<Box, Float>>()
        fun consider(b: Box, record: Boolean) {
            val s = similarity(frame, b)
            if (record) coarse += b to s
            if (s > score) {
                best = b
                score = s
            }
        }
        // Near the velocity prediction, sample every pixel. A coarse grid
        // alone can skip the unique alignment of a high-frequency texture.
        for (y in -step..step) for (x in -step..step) {
            consider(predicted.move(x.toFloat() / frame.width, y.toFloat() / frame.height), true)
        }
        consider(old, true)
        for (y in -radiusY..radiusY step step) for (x in -radiusX..radiusX step step) consider(
            predicted.move(x.toFloat() / frame.width, y.toFloat() / frame.height),
            true,
        )
        val neighborhood = best
        for (y in -step..step) for (x in -step..step) consider(
            neighborhood.move(x.toFloat() / frame.width, y.toFloat() / frame.height),
            false,
        )
        val center = best
        for (scale in listOf(.96f, 1.04f)) {
            val dx = center.width * (scale - 1) * .5f
            val dy = center.height * (scale - 1) * .5f
            Box.between(center.left - dx, center.top - dy, center.right + dx, center.bottom + dy)
                ?.let { consider(it, false) }
        }
        if (score < .66f) return null
        if (coarse.any { (b, s) -> b.overlap(best) < .45f && score - s < .055f }) return null
        vx = (best.left + best.right - old.left - old.right) / 2
        vy = (best.top + best.bottom - old.top - old.bottom) / 2
        box = best
        // Keep the initial reference fixed so a succession of small errors cannot
        // replace the object with a different one.
        if (score > .78f) extract(frame, best, reference)
        return best
    }
}
