package jp.local.bokashi

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

/** Absolute PTS of the first compressed audio packet and the end of the audible edit. */
internal data class AudioEdit(val firstUs: Long, val audibleStartUs: Long, val endUs: Long)

internal object AudioTimeline {
    // On Android 10 MediaExtractor reports audio decode times without the MP4 edit list.
    // Read only numeric timing fields. Neither source metadata nor source boxes enter the output.
    fun read(context: Context, uri: Uri): Map<Int, AudioEdit> {
        val asset = context.contentResolver.openAssetFileDescriptor(uri, "r") ?: return emptyMap()
        asset.use {
            val copy = ParcelFileDescriptor.dup(asset.fileDescriptor)
            ParcelFileDescriptor.AutoCloseInputStream(copy).use { input ->
                val channel = input.channel
                val size =
                    try {
                        channel.size()
                    } catch (_: java.io.IOException) {
                        return emptyMap()
                    }
                val start = asset.startOffset
                val length = asset.declaredLength.takeIf { it >= 0 } ?: (size - start)
                if (length < 8 || start < 0 || start > size || length > size - start)
                    return emptyMap()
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

        fun timelines(start: Long, end: Long): Map<Int, AudioEdit> {
            val firstKind = String(bytes(start + 4, 4).array(), Charsets.US_ASCII)
            if (firstKind !in setOf("ftyp", "moov", "mdat", "free", "wide", "skip"))
                return emptyMap()
            val movie = children(start, end).firstOrNull { it.kind == "moov" } ?: return emptyMap()
            val movieScale = movie.child("mvhd")?.timeScale() ?: return emptyMap()
            return buildMap {
                for (track in children(movie.payload, movie.end).filter { it.kind == "trak" }) {
                    val media = track.child("mdia") ?: continue
                    val handler = media.child("hdlr") ?: continue
                    if (String(handler.field(8, 4).array(), Charsets.US_ASCII) != "soun") continue
                    val edits = track.child("edts")?.child("elst") ?: continue
                    val mediaScale = media.child("mdhd")?.timeScale() ?: continue
                    val header = track.child("tkhd") ?: continue
                    val id = header.field(if (header.wide()) 20 else 12, 4).int
                    readEdits(edits, movieScale, mediaScale)?.let { put(id, it) }
                }
            }
        }

        private fun readEdits(box: Atom, movieScale: Long, mediaScale: Long): AudioEdit? {
            val wide = box.wide()
            val count = Integer.toUnsignedLong(box.field(4, 4).int)
            val stride = if (wide) 20 else 12
            require(count <= (box.end - box.payload - 8) / stride) { "音声の編集リストが不正です。" }
            // MP4 recordings normally have an optional start offset, then one continuous audio
            // edit.
            // A cut-and-splice list needs sample selection; blindly copying every packet is unsafe.
            require(count <= 2) { "複数の音声編集区間があります。先に一本の動画に書き出してください。" }
            var lead = 0L
            var edit: AudioEdit? = null
            repeat(count.toInt()) { i ->
                val entry = box.field(8 + i * stride, stride)
                val duration = if (wide) entry.long else Integer.toUnsignedLong(entry.int)
                val mediaTime = if (wide) entry.long else entry.int.toLong()
                require(entry.int == 0x10000 && edit == null) { "この音声の編集速度・区間には対応していません。" }
                if (mediaTime == -1L) lead = Math.addExact(lead, duration)
                else if (duration > 0) {
                    require(lead == 0L || mediaTime == 0L) {
                        "開始遅延とトリミングを同時に含む音声です。先に一本の動画に書き出してください。"
                    }
                    edit =
                        AudioEdit(
                            micros(lead, movieScale) - micros(mediaTime, mediaScale),
                            micros(lead, movieScale),
                            micros(Math.addExact(lead, duration), movieScale),
                        )
                }
            }
            require(edit != null || lead == 0L) { "音声の再生区間がありません。" }
            return edit
        }
    }
}
