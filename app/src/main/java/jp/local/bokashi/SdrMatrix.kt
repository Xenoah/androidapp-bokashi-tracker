package jp.local.bokashi

import android.media.MediaFormat
import kotlin.math.roundToInt

/** Converts the 8-bit Y'CbCr planes used by the local decoder into nonlinear RGB samples. */
internal enum class SdrMatrix(redWeight: Double, blueWeight: Double, full: Boolean) {
    BT601_LIMITED(.299, .114, false),
    BT601_FULL(.299, .114, true),
    BT709_LIMITED(.2126, .0722, false),
    BT709_FULL(.2126, .0722, true),
    BT2020_LIMITED(.2627, .0593, false),
    BT2020_FULL(.2627, .0593, true);

    private val greenWeight = 1.0 - redWeight - blueWeight
    private val chromaScale = 2.0 * 256 * if (full) 1.0 else 255.0 / 224
    private val offset = if (full) 0 else 16
    private val yScale = if (full) 256 else (256 * 255.0 / 219).roundToInt()
    private val redV = (chromaScale * (1 - redWeight)).roundToInt()
    private val blueU = (chromaScale * (1 - blueWeight)).roundToInt()
    private val greenU = (chromaScale * blueWeight * (1 - blueWeight) / greenWeight).roundToInt()
    private val greenV = (chromaScale * redWeight * (1 - redWeight) / greenWeight).roundToInt()

    fun argb(y: Int, u: Int, v: Int): Int {
        val luma = (y - offset) * yScale + 128
        val cb = u - 128
        val cr = v - 128
        val r = ((luma + redV * cr) shr 8).coerceIn(0, 255)
        val g = ((luma - greenU * cb - greenV * cr) shr 8).coerceIn(0, 255)
        val b = ((luma + blueU * cb) shr 8).coerceIn(0, 255)
        return -0x1000000 or (r shl 16) or (g shl 8) or b
    }

    companion object {
        fun forDecoder(
            output: MediaFormat,
            source: MediaFormat,
            signaled: VideoColor? = null,
        ): SdrMatrix {
            fun value(key: String): Int {
                val actual = output.getInteger(key, 0)
                return if (actual > 0) actual else source.getInteger(key, 0)
            }
            val full =
                (signaled?.range ?: value(MediaFormat.KEY_COLOR_RANGE)) ==
                    MediaFormat.COLOR_RANGE_FULL
            return when (signaled?.standard ?: value(MediaFormat.KEY_COLOR_STANDARD)) {
                MediaFormat.COLOR_STANDARD_BT709 -> if (full) BT709_FULL else BT709_LIMITED
                MediaFormat.COLOR_STANDARD_BT2020 -> if (full) BT2020_FULL else BT2020_LIMITED
                else -> if (full) BT601_FULL else BT601_LIMITED
            }
        }
    }
}
