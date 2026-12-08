package jp.local.bokashi

import android.content.Context
import android.media.MediaFormat
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Absolute PTS of the first compressed audio packet and the end of the audible edit. */
internal data class TrackEdit(val firstUs: Long, val startUs: Long, val endUs: Long)

internal data class VideoEdit(val firstUs: Long, val endUs: Long, val sampleCount: Long)

internal data class TrackOrientation(val clockwise: Int, val mirrorInput: Boolean)

internal data class Mp4Edits(
    val audio: Map<Int, TrackEdit> = emptyMap(),
    val video: Map<Int, VideoEdit> = emptyMap(),
    val orientations: Map<Int, TrackOrientation> = emptyMap(),
    val colors: Map<Int, VideoColor> = emptyMap(),
)

internal object Mp4Timeline {
    // On Android 10 MediaExtractor reports audio decode times without the MP4 edit list.
    // Read only numeric timing fields. Neither source metadata nor source boxes enter the output.
    fun read(context: Context, uri: Uri): Mp4Edits {
        val asset = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return Mp4Edits()
        asset.use {
            val copy = ParcelFileDescriptor.dup(asset.fileDescriptor)
            ParcelFileDescriptor.AutoCloseInputStream(copy).use { input ->
                val channel = input.channel
                val size =
                    try {
                        channel.size()
                    } catch (_: java.io.IOException) {
                        return Mp4Edits()
                    }
                val start = asset.startOffset
                val length = asset.declaredLength.takeIf { it >= 0 } ?: (size - start)
                if (length < 8 || start < 0 || start > size || length > size - start)
                    return Mp4Edits()
                return Reader(channel).timelines(start, start + length)
            }
        }
    }

    private data class Atom(val kind: String, val payload: Long, val end: Long)

    private class Reader(private val file: FileChannel) {
        private fun bytes(position: Long, count: Int): ByteBuffer {
            val buffer = ByteBuffer.allocate(count)
            while (buffer.hasRemaining()) {
                require(file.read(buffer, position + buffer.position()) > 0) { "MP4の時刻情報を読めません。" }
            }
            return buffer.apply { flip() }
        }

        private fun children(start: Long, end: Long): Sequence<Atom> = sequence {
            var position = start
            while (end - position >= 8) {
                val header = bytes(position, 8)
                val size = Integer.toUnsignedLong(header.int)
                val kind = String(ByteArray(4).also(header::get), Charsets.US_ASCII)
                val headerSize = if (size == 1L) 16L else 8L
                require(end - position >= headerSize) { "MP4のヘッダーが途中で終わっています。" }
                val length =
                    when (size) {
                        0L -> end - position
                        1L -> bytes(position + 8, 8).long
                        else -> size
                    }
                require(length in headerSize..(end - position)) { "MP4の時刻情報が破損しています。" }
                yield(Atom(kind, position + headerSize, position + length))
                position += length
            }
        }

        private fun Atom.child(kind: String) =
            children(payload, end).firstOrNull { it.kind == kind }

        private fun Atom.field(offset: Int, length: Int): ByteBuffer {
            require(end - payload >= offset.toLong() + length) { "MP4の時刻情報が不足しています。" }
            return bytes(payload + offset, length)
        }

        private fun Atom.wide(): Boolean {
            val version = field(0, 1).get().toInt()
            require(version in 0..1) { "このMP4の時刻形式には対応していません。" }
            return version == 1
        }

        private fun Atom.timeScale(): Long =
            Integer.toUnsignedLong(field(if (wide()) 20 else 12, 4).int).also { require(it > 0) }

        private fun micros(ticks: Long, scale: Long): Long {
            require(ticks >= 0)
            // Split the quotient to keep large 64-bit durations from overflowing.
            return Math.addExact(
                Math.multiplyExact(ticks / scale, 1_000_000),
                ticks % scale * 1_000_000 / scale,
            )
        }

        private fun Atom.orientation(): TrackOrientation {
            // ISO BMFF track matrices use row vectors with 16.16 affine coefficients.
            // Decompose the eight orthogonal orientations as a horizontal flip, then rotation.
            val m = field(if (wide()) 52 else 40, 44)
            val a = m.int
            val b = m.int
            val u = m.int
            val c = m.int
            val d = m.int
            val v = m.int
            val x = m.int.toLong()
            val y = m.int.toLong()
            val w = m.int
            val width = Integer.toUnsignedLong(m.int)
            val height = Integer.toUnsignedLong(m.int)
            val one = 1 shl 16
            val unsupported = "この動画の表示変形には対応していません。元のアプリで一本の動画に書き出してください。"
            require(u == 0 && v == 0 && w == (1 shl 30)) { unsupported }
            val degrees =
                when {
                    c == 0 && d == one && b == 0 && (a == one || a == -one) -> 0
                    c == -one && d == 0 && a == 0 && (b == one || b == -one) -> 90
                    c == 0 && d == -one && b == 0 && (a == one || a == -one) -> 180
                    c == one && d == 0 && a == 0 && (b == one || b == -one) -> 270
                    else -> error(unsupported)
                }
            fun edge(first: Int, second: Int) =
                when {
                    first < 0 -> width
                    second < 0 -> height
                    else -> 0L
                }
            // A single upright video can carry either a zero translation or an origin correction.
            require((x == 0L || x == edge(a, c)) && (y == 0L || y == edge(b, d))) { unsupported }
            return TrackOrientation(degrees, a.toLong() * d - b.toLong() * c < 0)
        }

        // VisualSampleEntry has 78 fixed bytes before its optional child boxes (ISO/IEC 14496-12).
        // A stream whose SPS has no VUI may carry its only range indication in an nclx box.
        private fun Atom.videoColor(): VideoColor? {
            val stsd = child("minf")?.child("stbl")?.child("stsd") ?: return null
            if (stsd.field(4, 4).int != 1) return null
            val entry = children(stsd.payload + 8, stsd.end).firstOrNull() ?: return null
            if (entry.kind !in setOf("avc1", "avc3", "hvc1", "hev1", "vp09", "av01", "mp4v"))
                return null
            if (entry.end - entry.payload < 78) return null
            val box =
                children(entry.payload + 78, entry.end).firstOrNull { it.kind == "colr" }
                    ?: return null
            val type = String(box.field(0, 4).array(), Charsets.US_ASCII)
            if (type !in setOf("nclx", "nclc")) return null
            val matrix = box.field(8, 2).short.toInt() and 0xffff
            val range =
                if (type == "nclx") {
                    if (box.field(10, 1).get().toInt() and 0x80 != 0) MediaFormat.COLOR_RANGE_FULL
                    else MediaFormat.COLOR_RANGE_LIMITED
                } else null
            return VideoColor.fromIso(matrix, range)
        }

        fun timelines(start: Long, end: Long): Mp4Edits {
            val firstKind = String(bytes(start + 4, 4).array(), Charsets.US_ASCII)
            if (firstKind !in setOf("ftyp", "moov", "mdat", "free", "wide", "skip"))
                return Mp4Edits()
            val movie = children(start, end).firstOrNull { it.kind == "moov" } ?: return Mp4Edits()
            val movieHeader = movie.child("mvhd") ?: return Mp4Edits()
            val movieScale = movieHeader.timeScale()
            val matrix = movieHeader.field(if (movieHeader.wide()) 48 else 36, 36)
            val identity = intArrayOf(1 shl 16, 0, 0, 0, 1 shl 16, 0, 0, 0, 1 shl 30)
            require(identity.all { matrix.int == it }) { "ムービー全体に表示変形があります。元のアプリで一本の動画に書き出してください。" }
            val audio = mutableMapOf<Int, TrackEdit>()
            val video = mutableMapOf<Int, VideoEdit>()
            val orientations = mutableMapOf<Int, TrackOrientation>()
            val colors = mutableMapOf<Int, VideoColor>()
            for (track in children(movie.payload, movie.end).filter { it.kind == "trak" }) {
                val media = track.child("mdia") ?: continue
                val handler = media.child("hdlr") ?: continue
                val kind = String(handler.field(8, 4).array(), Charsets.US_ASCII)
                if (kind != "soun" && kind != "vide") continue
                val header = track.child("tkhd") ?: continue
                val id = header.field(if (header.wide()) 20 else 12, 4).int
                if (kind == "vide") {
                    orientations[id] = header.orientation()
                    media.videoColor()?.let { colors[id] = it }
                }
                val edits = track.child("edts")?.child("elst") ?: continue
                val mediaScale = media.child("mdhd")?.timeScale() ?: continue
                val edit = readEdits(edits, movieScale, mediaScale) ?: continue
                if (kind == "soun") {
                    audio[id] = edit
                } else {
                    require(edit.startUs == 0L) { "先頭に空白のある映像です。一本の動画に書き出してから読み込んでください。" }
                    val table = requireNotNull(media.child("minf")?.child("stbl"))
                    val sizes = requireNotNull(table.child("stsz") ?: table.child("stz2"))
                    val count = Integer.toUnsignedLong(sizes.field(8, 4).int)
                    val offsets = table.child("ctts")
                    val firstOffset =
                        offsets?.let {
                            if (it.field(4, 4).int == 0) 0L
                            else {
                                val value = it.field(12, 4).int
                                if (it.wide()) value.toLong() else Integer.toUnsignedLong(value)
                            }
                        } ?: 0L
                    val firstUs =
                        if (firstOffset < 0) -micros(-firstOffset, mediaScale)
                        else micros(firstOffset, mediaScale)
                    video[id] = VideoEdit(Math.addExact(firstUs, edit.firstUs), edit.endUs, count)
                }
            }
            return Mp4Edits(audio, video, orientations, colors)
        }

        private fun readEdits(box: Atom, movieScale: Long, mediaScale: Long): TrackEdit? {
            val wide = box.wide()
            val count = Integer.toUnsignedLong(box.field(4, 4).int)
            val stride = if (wide) 20 else 12
            require(count <= (box.end - box.payload - 8) / stride) { "動画の編集リストが不正です。" }
            // MP4 recordings normally have an optional start offset, then one continuous audio
            // edit.
            // A cut-and-splice list needs sample selection; blindly copying every packet is unsafe.
            require(count <= 2) { "複数の編集区間があります。先に一本の動画に書き出してください。" }
            var lead = 0L
            var edit: TrackEdit? = null
            repeat(count.toInt()) { i ->
                val entry = box.field(8 + i * stride, stride)
                val duration = if (wide) entry.long else Integer.toUnsignedLong(entry.int)
                val mediaTime = if (wide) entry.long else entry.int.toLong()
                require(entry.int == 0x10000 && edit == null) { "この素材の編集速度・区間には対応していません。" }
                if (mediaTime == -1L) lead = Math.addExact(lead, duration)
                else if (duration > 0) {
                    require(lead == 0L || mediaTime == 0L) {
                        "開始遅延とトリミングを同時に含む素材です。先に一本の動画に書き出してください。"
                    }
                    edit =
                        TrackEdit(
                            micros(lead, movieScale) - micros(mediaTime, mediaScale),
                            micros(lead, movieScale),
                            micros(Math.addExact(lead, duration), movieScale),
                        )
                }
            }
            require(edit != null || lead == 0L) { "素材の再生区間がありません。" }
            return edit
        }
    }
}
