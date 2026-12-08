package jp.local.bokashi

import android.media.MediaFormat
import androidx.media3.common.util.ParsableBitArray
import androidx.media3.container.NalUnitUtil
import java.io.ByteArrayOutputStream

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
            val span = parameterSet(bytes) ?: return null
            return fromSps(bytes, span.first, span.last + 1)
        }

        internal fun hasParameterSetBeforePicture(
            buffer: java.nio.ByteBuffer,
            offset: Int,
            size: Int,
        ): Boolean {
            var zeros = 0
            for (i in offset until offset + size - 1) {
                val value = buffer.get(i).toInt() and 255
                if (value == 1 && zeros >= 2) {
                    when (buffer.get(i + 1).toInt() and 31) {
                        7 -> return true
                        in 1..5 -> return false
                    }
                }
                zeros = if (value == 0) zeros + 1 else 0
            }
            return false
        }

        private fun parameterSet(bytes: ByteArray): IntRange? {
            val header =
                (3 until bytes.size).firstOrNull {
                    bytes[it - 3] == 0.toByte() &&
                        bytes[it - 2] == 0.toByte() &&
                        bytes[it - 1] == 1.toByte() &&
                        bytes[it].toInt() and 31 == 7
                } ?: return null
            var end =
                ((header + 3) until bytes.size)
                    .firstOrNull {
                        bytes[it - 2] == 0.toByte() &&
                            bytes[it - 1] == 0.toByte() &&
                            bytes[it] == 1.toByte()
                    }
                    ?.minus(2) ?: bytes.size
            while (end > header + 1 && bytes[end - 1] == 0.toByte()) end--
            return (header + 1 until end).takeUnless { it.isEmpty() }
        }

        private data class Signal(val color: VideoColor, val matrix: Int, val fieldsOffset: Int)

        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        private fun unescape(bytes: ByteArray, offset: Int, limit: Int): ByteArray {
            val rbsp = bytes.copyOfRange(offset, limit)
            return rbsp.copyOf(NalUnitUtil.unescapeStream(rbsp, rbsp.size))
        }

        internal fun fromSps(bytes: ByteArray, offset: Int, limit: Int = bytes.size): VideoColor? =
            readSignal(unescape(bytes, offset, limit))?.color

        /**
         * Only the explicit identity (GBR) matrix contradicts this encoder's submitted YUV planes.
         */
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        internal fun correctIdentityMatrix(
            bytes: ByteArray,
            primaries: Int,
            transfer: Int,
            matrix: Int,
        ): ByteArray? {
            if (matrix !in listOf(1, 5, 6, 9)) return null
            val span = parameterSet(bytes) ?: return null
            val rbsp = unescape(bytes, span.first, span.last + 1)
            val signal = readSignal(rbsp) ?: return null
            if (signal.matrix != 0 || signal.fieldsOffset < 0) return null
            val bits = ParsableBitArray(rbsp)
            bits.position = signal.fieldsOffset
            bits.putInt(primaries, 8)
            bits.putInt(transfer, 8)
            bits.putInt(matrix, 8)
            val out = ByteArrayOutputStream(bytes.size + 4)
            out.write(bytes, 0, span.first)
            var zeros = 0
            for (b in rbsp) {
                val value = b.toInt() and 255
                if (zeros == 2 && value <= 3) {
                    out.write(3)
                    zeros = 0
                }
                out.write(value)
                zeros = if (value == 0) zeros + 1 else 0
            }
            out.write(bytes, span.last + 1, bytes.size - span.last - 1)
            return out.toByteArray()
        }

        // ITU-T H.264, 7.3.2.1.1 and Annex E. Only walk to video_signal_type in the first SPS.
        @androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
        private fun readSignal(rbsp: ByteArray): Signal? {
            return try {
                val bits = ParsableBitArray(rbsp)
                fun ue(): Int {
                    var leading = 0
                    while (!bits.readBit()) require(++leading < 31)
                    return (1 shl leading) - 1 + if (leading == 0) 0 else bits.readBits(leading)
                }
                fun se(): Int {
                    val code = ue()
                    return if (code and 1 == 0) -(code / 2) else code / 2 + 1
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
                                    if (next != 0) next = (last + se() + 256) and 255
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
                val colorFields = if (bits.readBit()) bits.position else -1
                val matrix =
                    if (colorFields >= 0) {
                        bits.skipBits(16)
                        bits.readBits(8)
                    } else 2
                Signal(fromIso(matrix, range), matrix, colorFields)
            } catch (_: RuntimeException) {
                null // Incomplete or unsupported SPS. Let the platform supply its colour format.
            }
        }
    }
}
