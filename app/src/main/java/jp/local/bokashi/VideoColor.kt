package jp.local.bokashi

import android.media.MediaFormat
import androidx.media3.container.ParsableNalUnitBitArray

/**
 * AVC may signal its YUV matrix while leaving the colour primaries unspecified. Android's combined
 * colour-standard field does not always expose that matrix to an app.
 */
internal data class VideoColor(val standard: Int?, val range: Int?) {
    companion object {
        fun fromIso(matrix: Int, range: Int?): VideoColor {
            val standard =
                when (matrix) {
                    1 -> MediaFormat.COLOR_STANDARD_BT709
                    5,
                    6 -> MediaFormat.COLOR_STANDARD_BT601_PAL
                    9 -> MediaFormat.COLOR_STANDARD_BT2020
                    else -> null
                }
            return VideoColor(standard, range)
        }

        fun resolve(format: MediaFormat, container: VideoColor?): VideoColor? {
            val stream = fromFormat(format) ?: return container
            return VideoColor(
                stream.standard ?: container?.standard,
                stream.range ?: container?.range,
            )
        }

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        fun fromFormat(format: MediaFormat): VideoColor? {
            if (format.getString(MediaFormat.KEY_MIME) != MediaFormat.MIMETYPE_VIDEO_AVC)
                return null
            val buffer = format.getByteBuffer("csd-0")?.duplicate() ?: return null
            if (buffer.remaining() !in 5..65536) return null
            val bytes = ByteArray(buffer.remaining()).also(buffer::get)
            val start =
                (2 until bytes.lastIndex).firstOrNull {
                    bytes[it - 2] == 0.toByte() &&
                        bytes[it - 1] == 0.toByte() &&
                        bytes[it] == 1.toByte() &&
                        bytes[it + 1].toInt() and 31 == 7
                } ?: return null
            val end =
                ((start + 4)..bytes.lastIndex)
                    .firstOrNull {
                        bytes[it - 2] == 0.toByte() &&
                            bytes[it - 1] == 0.toByte() &&
                            bytes[it] == 1.toByte()
                    }
                    ?.minus(2) ?: bytes.size
            return fromSps(bytes, start + 2, end)
        }

        // ITU-T H.264, 7.3.2.1.1 and Annex E. Only walk to video_signal_type in the first SPS.
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        internal fun fromSps(bytes: ByteArray, offset: Int, limit: Int = bytes.size): VideoColor? {
            return try {
                val bits = ParsableNalUnitBitArray(bytes, offset, limit)
                fun ue(): Int {
                    require(bits.canReadExpGolombCodedNum())
                    return bits.readUnsignedExpGolombCodedInt().also { require(it >= 0) }
                }
                val profile = bits.readBits(8)
                bits.skipBits(16)
                ue() // seq_parameter_set_id
                if (
                    profile in listOf(44, 83, 86, 100, 110, 118, 122, 128, 134, 135, 138, 139, 244)
                ) {
                    val chroma = ue()
                    require(chroma in 0..3)
                    if (chroma == 3) bits.skipBit()
                    ue()
                    ue()
                    bits.skipBit()
                    if (bits.readBit())
                        repeat(if (chroma == 3) 12 else 8) { list ->
                            if (bits.readBit()) {
                                var last = 8
                                var next = 8
                                repeat(if (list < 6) 16 else 64) {
                                    if (next != 0)
                                        next =
                                            (last + bits.readSignedExpGolombCodedInt() + 256) and
                                                255
                                    if (next != 0) last = next
                                }
                            }
                        }
                }
                ue() // log2_max_frame_num_minus4
                when (ue()) {
                    0 -> ue()
                    1 -> {
                        bits.skipBit()
                        ue()
                        ue() // signed offsets use the same codeword length
                        val count = ue()
                        require(count <= 255)
                        repeat(count) { ue() }
                    }
                    2 -> Unit
                    else -> return null
                }
                ue()
                bits.skipBit()
                ue()
                ue()
                if (!bits.readBit()) bits.skipBit()
                bits.skipBit()
                if (bits.readBit()) repeat(4) { ue() }
                if (!bits.readBit()) return null
                if (bits.readBit() && bits.readBits(8) == 255) bits.skipBits(32)
                if (bits.readBit()) bits.skipBit()
                if (!bits.readBit()) return null
                bits.skipBits(3)
                val range =
                    if (bits.readBit()) MediaFormat.COLOR_RANGE_FULL
                    else MediaFormat.COLOR_RANGE_LIMITED
                val matrix =
                    if (bits.readBit()) {
                        bits.skipBits(16)
                        bits.readBits(8)
                    } else 2
                fromIso(matrix, range)
            } catch (_: RuntimeException) {
                null // Incomplete or unsupported SPS. Let the platform supply its colour format.
            }
        }
    }
}
