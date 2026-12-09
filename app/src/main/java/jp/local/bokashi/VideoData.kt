package jp.local.bokashi

import android.content.Context
import android.graphics.Bitmap
import android.media.*
import android.net.Uri
import kotlin.math.*

data class ClipInfo(
    val width: Int,
    val height: Int,
    val rotation: Int,
    val times: LongArray,
    val durationUs: Long,
    val timeShiftUs: Long = 0,
    val editEndUs: Long? = null,
    val needsExactPreview: Boolean = false,
    val mirrorInput: Boolean = false,
) {
    fun visibleTime(rawUs: Long): Long? {
        val time = Math.addExact(rawUs, timeShiftUs)
        // Integer conversion from two MP4 time scales can put an exact boundary at -1 µs.
        if (time < (if (editEndUs == null) 0L else -1L) || (editEndUs != null && time >= editEndUs))
            return null
        return time.coerceAtLeast(0)
    }

    val displayWidth
        get() = if (rotation % 180 == 0) width else height

    val displayHeight
        get() = if (rotation % 180 == 0) height else width
}

data class Anchor(val boxes: List<Box>, val auto: Boolean, val editedAtRevision: Int = 0)

data class FrameMark(val pts: Long, val boxes: List<Box>, val issue: String = "")

data class Plan(val frames: List<FrameMark>, val sourceSignature: String? = null, val editedSpans: List<IntRange> = emptyList()) {
    val gaps
        get() = frames.indices.filter { frames[it].issue.isNotEmpty() }

    val ranges: List<IntRange> by lazy {
        buildList {
            var start = -1
            for (i in frames.indices) {
                if (frames[i].issue.isNotEmpty()) {
                    if (start < 0) start = i
                } else if (start >= 0) {
                    add(start until i)
                    start = -1
                }
            }
            if (start >= 0) add(start until frames.size)
        }
    }
}

object Clips {
    fun track(format: MediaFormat, prefix: String) =
        format.getString(MediaFormat.KEY_MIME)?.startsWith(prefix) == true

    fun number(f: MediaFormat, key: String, fallback: Int) =
        if (f.containsKey(key)) f.getInteger(key) else fallback

    fun inspect(context: Context, uri: Uri): ClipInfo {
        val x = MediaExtractor()
        try {
            x.setDataSource(context, uri, null)
            val v = (0 until x.trackCount).filter { track(x.getTrackFormat(it), "video/") }
            require(v.size == 1) { "映像トラックが1本の動画を選んでください。" }
            val f = x.getTrackFormat(v.single())
            require(
                number(f, MediaFormat.KEY_COLOR_TRANSFER, 3) !in
                    listOf(MediaFormat.COLOR_TRANSFER_HLG, MediaFormat.COLOR_TRANSFER_ST2084)
            ) {
                "HDR動画はSDRに変換してから読み込んでください。"
            }
            x.selectTrack(v.single())
            // Decode pre-roll samples but index only frames on the visible timeline.
            val movie = Mp4Timeline.read(context, uri)
            val trackId = number(f, MediaFormat.KEY_TRACK_ID, -1)
            val edit = movie.video[trackId] ?: movie.video.values.singleOrNull()
            val orientation =
                movie.orientations[trackId] ?: movie.orientations.values.singleOrNull()
            val rotation = orientation?.clockwise ?: number(f, MediaFormat.KEY_ROTATION, 0)
            require(rotation in setOf(0, 90, 180, 270)) { "この動画の回転角度には対応していません。" }
            val shift = edit?.let { Math.subtractExact(it.firstUs, x.sampleTime) } ?: 0L
            val timeline =
                ClipInfo(
                    f.getInteger(MediaFormat.KEY_WIDTH),
                    f.getInteger(MediaFormat.KEY_HEIGHT),
                    rotation,
                    longArrayOf(),
                    0,
                    shift,
                    edit?.endUs,
                    mirrorInput = orientation?.mirrorInput == true,
                )
            var physicalCount = 0L
            var hiddenBefore = false
            var buffer = LongArray(512)
            var count = 0
            while (x.sampleTrackIndex >= 0) {
                physicalCount++
                val raw = x.sampleTime
                val time = timeline.visibleTime(raw)
                if (time == null && Math.addExact(raw, shift) < -1L) hiddenBefore = true
                if (time != null) {
                    if (count == buffer.size) buffer = buffer.copyOf(Math.multiplyExact(count, 2))
                    buffer[count++] = time
                }
                if (!x.advance()) break
            }
            val pts = buffer.copyOf(count).also { it.sort() }
            require(pts.isNotEmpty() && (1 until pts.size).all { pts[it] > pts[it - 1] }) {
                "この動画のフレーム時刻に対応していません。"
            }
            if (edit != null) {
                require(physicalCount == edit.sampleCount) {
                    "この端末では編集区間を確認できません。先に一本の動画に書き出してください。"
                }
                require(!hiddenBefore || pts.first() <= 1L) { "コマの途中で始まる動画です。先に一本の動画に書き出してください。" }
            }
            val duration =
                edit?.endUs
                    ?: if (f.containsKey(MediaFormat.KEY_DURATION))
                        f.getLong(MediaFormat.KEY_DURATION)
                    else
                        pts.last() +
                            (if (pts.size > 1) pts.last() - pts[pts.lastIndex - 1] else 33333)
            return timeline.copy(
                times = pts,
                durationUs = duration,
                needsExactPreview =
                    timeline.mirrorInput ||
                        (edit != null && (shift != 0L || count.toLong() != physicalCount)),
            )
        } finally {
            x.release()
        }
    }

    fun preview(ctx: Context, uri: Uri, info: ClipInfo, index: Int): Bitmap =
        ClipFrameReader(ctx, uri, info, 960).use { it.read(index) }
}

/** The platform's scaled thumbnail reader can refuse an otherwise decodable movie. */
internal class ClipFrameReader(
    private val context: Context,
    private val uri: Uri,
    private val info: ClipInfo,
    private val maxEdge: Int,
) : java.io.Closeable {
    private var retriever: MediaMetadataRetriever? =
        if (info.needsExactPreview) null
        else
            MediaMetadataRetriever().let { reader ->
                try {
                    reader.setDataSource(context, uri)
                    reader
                } catch (_: RuntimeException) {
                    reader.release()
                    null
                }
            }

    fun read(index: Int): Bitmap {
        val reader = retriever
        if (reader != null) {
            val scale = min(1.0, maxEdge.toDouble() / max(info.displayWidth, info.displayHeight))
            val image =
                try {
                    reader.getScaledFrameAtTime(
                        info.times[index],
                        MediaMetadataRetriever.OPTION_CLOSEST,
                        max(1, (info.displayWidth * scale).roundToInt()),
                        max(1, (info.displayHeight * scale).roundToInt()),
                    )
                } catch (_: RuntimeException) {
                    null
                }
            if (image != null) return image
            close()
        }
        return MovieCodec.preview(context, uri, info, index, maxEdge)
    }

    override fun close() {
        val reader = retriever
        retriever = null
        reader?.release()
    }
}

class Planar(val w: Int, val h: Int) {
    internal var matrix = SdrMatrix.BT601_LIMITED
    val y = ByteArray(w * h)
    val u = ByteArray((w / 2) * (h / 2))
    val v = ByteArray(u.size)

    init {
        require(w % 2 == 0 && h % 2 == 0) { "幅と高さが偶数の動画を選んでください。" }
    }

    private val scratch = ByteArray(w * 2)

    private fun plane(image: Image, i: Int, bytes: ByteArray, write: Boolean) {
        val factor = if (i == 0) 1 else 2
        val width = w / factor
        val height = h / factor
        val rect = image.cropRect
        require(rect.width() >= w && rect.height() >= h)
        val p = image.planes[i]
        val stride = p.pixelStride
        val data = p.buffer.duplicate()
        val base = data.position() + rect.top / factor * p.rowStride + rect.left / factor * stride
        for (row in 0 until height) {
            val offset = base + row * p.rowStride
            data.position(offset)
            if (stride == 1) {
                if (write) data.put(bytes, row * width, width)
                else data.get(bytes, row * width, width)
            } else if (write) {
                for (col in 0 until width) data.put(offset + col * stride, bytes[row * width + col])
            } else {
                data.get(scratch, 0, (width - 1) * stride + 1)
                for (col in 0 until width) bytes[row * width + col] = scratch[col * stride]
            }
        }
    }

    fun read(image: Image) {
        plane(image, 0, y, false)
        plane(image, 1, u, false)
        plane(image, 2, v, false)
    }

    fun mirrorHorizontally() {
        fun flip(rows: ByteArray, width: Int) {
            for (row in rows.indices step width) {
                var left = row
                var right = row + width - 1
                while (left < right) {
                    val before = rows[left]
                    rows[left++] = rows[right]
                    rows[right--] = before
                }
            }
        }
        flip(y, w)
        flip(u, w / 2)
        flip(v, w / 2)
    }

    internal fun convertFullToLimitedRange() {
        fun convert(plane: ByteArray, table: ByteArray) {
            for (i in plane.indices) plane[i] = table[plane[i].toInt() and 255]
        }
        convert(y, limitedLuma)
        convert(u, limitedChroma)
        convert(v, limitedChroma)
    }

    private companion object {
        val limitedLuma = ByteArray(256) { (16 + (219 * it + 127) / 255).toByte() }
        val limitedChroma = ByteArray(256) { (16 + (224 * it + 127) / 255).toByte() }
    }

    fun write(image: Image) {
        plane(image, 0, y, true)
        plane(image, 1, u, true)
        plane(image, 2, v, true)
    }

    private fun rawIndex(u: Float, v: Float, rotation: Int): Int {
        val x =
            when (rotation) {
                90 -> v
                180 -> 1f - u
                270 -> 1f - v
                else -> u
            }
        val yy =
            when (rotation) {
                90 -> 1f - u
                180 -> 1f - v
                270 -> u
                else -> v
            }
        return (yy * h).toInt().coerceIn(0, h - 1) * w + (x * w).toInt().coerceIn(0, w - 1)
    }

    fun gray(info: ClipInfo): GrayFrame {
        val scale = min(1f, 200f / max(info.displayWidth, info.displayHeight))
        val gw = max(1, (info.displayWidth * scale).roundToInt())
        val gh = max(1, (info.displayHeight * scale).roundToInt())
        val a = ByteArray(gw * gh)
        for (row in 0 until gh) for (col in 0 until gw) a[row * gw + col] =
            y[rawIndex((col + .5f) / gw, (row + .5f) / gh, info.rotation)]
        return GrayFrame(gw, gh, a)
    }

    internal fun intervalImage(info: ClipInfo): IntervalImage {
        val luma = gray(info)
        val cw = max(1, luma.width / 2)
        val ch = max(1, luma.height / 2)
        val blue = ByteArray(cw * ch)
        val red = ByteArray(cw * ch)
        for (row in 0 until ch) for (col in 0 until cw) {
            val at = rawIndex((col + .5f) / cw, (row + .5f) / ch, info.rotation)
            val chroma = (at / w / 2) * (w / 2) + at % w / 2
            blue[row * cw + col] = u[chroma]
            red[row * cw + col] = v[chroma]
        }
        return IntervalImage(luma, GrayFrame(cw, ch, blue), GrayFrame(cw, ch, red))
    }

    fun bitmap(info: ClipInfo, maxEdge: Int = 640): Bitmap {
        val scale = min(1f, maxEdge.toFloat() / max(info.displayWidth, info.displayHeight))
        val bw = max(1, (info.displayWidth * scale).roundToInt())
        val bh = max(1, (info.displayHeight * scale).roundToInt())
        val colors = IntArray(bw * bh)
        for (row in 0 until bh) for (col in 0 until bw) {
            val at = rawIndex((col + .5f) / bw, (row + .5f) / bh, info.rotation)
            val chroma = (at / w / 2) * (w / 2) + (at % w / 2)
            colors[row * bw + col] =
                matrix.argb(
                    y[at].toInt() and 255,
                    u[chroma].toInt() and 255,
                    v[chroma].toInt() and 255,
                )
        }
        return Bitmap.createBitmap(colors, bw, bh, Bitmap.Config.ARGB_8888)
    }

    fun mosaic(box: Box, strength: Int, rotation: Int) {
        val raw =
            when (rotation) {
                90 -> Box(box.top, 1f - box.right, box.bottom, 1f - box.left)
                180 -> Box(1f - box.right, 1f - box.bottom, 1f - box.left, 1f - box.top)
                270 -> Box(1f - box.bottom, box.left, 1f - box.top, box.right)
                else -> box
            }
        val cell =
            (min(w, h) * (.012 + strength.coerceIn(1, 10) * .008)).roundToInt().coerceAtLeast(2)
        fun apply(bytes: ByteArray, factor: Int) {
            val width = w / factor
            val height = h / factor
            val x0 = floor(raw.left * width).toInt().coerceIn(0, width - 1)
            val y0 = floor(raw.top * height).toInt().coerceIn(0, height - 1)
            val x1 = ceil(raw.right * width).toInt().coerceIn(1, width)
            val y1 = ceil(raw.bottom * height).toInt().coerceIn(1, height)
            val step = max(1, cell / factor)
            for (by in y0 until y1 step step) for (bx in x0 until x1 step step) {
                val ex = min(x1, bx + step)
                val ey = min(y1, by + step)
                var sum = 0L
                for (yy in by until ey) for (xx in bx until ex) sum +=
                    bytes[yy * width + xx].toInt() and 255
                val avg = (sum / ((ex - bx) * (ey - by))).toByte()
                for (yy in by until ey) java.util.Arrays.fill(
                    bytes,
                    yy * width + bx,
                    yy * width + ex,
                    avg,
                )
            }
        }
        apply(y, 1)
        apply(u, 2)
        apply(v, 2)
    }
}
