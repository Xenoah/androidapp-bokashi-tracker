package jp.local.bokashi

import android.content.ContentValues
import android.content.Context
import android.media.*
import android.net.Uri
import android.os.SystemClock
import android.provider.MediaStore
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.*

typealias Progress = (Int, Int) -> Unit

object MovieCodec {
    private const val WAIT_US = 10_000L
    private const val STALL_MS = 90_000L
    private val full = Box(0f, 0f, 1f, 1f)

    private fun decode(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        check: () -> Unit,
        visit: (Int, Long, Planar) -> Unit,
    ): String {
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val track =
                (0 until ex.trackCount).first { Clips.track(ex.getTrackFormat(it), "video/") }
            val format = ex.getTrackFormat(track)
            // Bind reviewed boxes to the encoded pictures and their display orientation.
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val header = ByteBuffer.allocate(16)
            header.putInt(info.width).putInt(info.height).putInt(info.rotation)
            digest.update(header.array(), 0, header.position())
            digest.update(
                requireNotNull(format.getString(MediaFormat.KEY_MIME))
                    .toByteArray(Charsets.US_ASCII)
            )
            for (key in format.keys.filter { it.startsWith("csd-") }.sorted()) {
                format.getByteBuffer(key)?.duplicate()?.let { digest.update(it) }
            }
            ex.selectTrack(track)
            val codec =
                MediaCodec.createDecoderByType(
                    requireNotNull(format.getString(MediaFormat.KEY_MIME))
                )
            decoder = codec
            format.setInteger(MediaFormat.KEY_ROTATION, 0)
            format.setInteger(
                MediaFormat.KEY_COLOR_FORMAT,
                MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
            )
            codec.configure(format, null, null, 0)
            codec.start()
            val out = MediaCodec.BufferInfo()
            val frame = Planar(info.width, info.height)
            var count = 0
            var fed = false
            var last = SystemClock.elapsedRealtime()
            while (true) {
                check()
                if (!fed) {
                    val i = codec.dequeueInputBuffer(0)
                    if (i >= 0) {
                        val buf = requireNotNull(codec.getInputBuffer(i))
                        buf.clear()
                        val n = ex.readSampleData(buf, 0)
                        if (n < 0) {
                            codec.queueInputBuffer(i, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            fed = true
                        } else {
                            require(ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
                                "暗号化された動画は読み込めません。"
                            }
                            header.clear()
                            header.putInt(n).putLong(ex.sampleTime)
                            digest.update(header.array(), 0, header.position())
                            digest.update(
                                buf.duplicate().apply {
                                    position(0)
                                    limit(n)
                                }
                            )
                            codec.queueInputBuffer(i, 0, n, ex.sampleTime, 0)
                            ex.advance()
                        }
                        last = SystemClock.elapsedRealtime()
                    }
                }
                val idx = codec.dequeueOutputBuffer(out, WAIT_US)
                if (idx >= 0) {
                    try {
                        if (out.size > 0 && out.presentationTimeUs >= 0) {
                            require(
                                count < info.times.size &&
                                    info.times[count] == out.presentationTimeUs
                            ) {
                                "フレームの時刻がプレビューと一致しません。"
                            }
                            requireNotNull(codec.getOutputImage(idx)) { "この動画形式の画素を読み出せません。" }
                                .use { frame.read(it) }
                            visit(count, out.presentationTimeUs, frame)
                            count++
                        }
                    } finally {
                        codec.releaseOutputBuffer(idx, false)
                    }
                    last = SystemClock.elapsedRealtime()
                    if (out.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) break
                }
                require(SystemClock.elapsedRealtime() - last < STALL_MS) { "映像デコーダーが応答しませんでした。" }
            }
            require(count == info.times.size) { "一部のフレームを読み込めませんでした。" }
            return digest.digest().joinToString("") { "%02x".format(it) }
        } finally {
            try {
                decoder?.release()
            } finally {
                ex.release()
            }
        }
    }

    fun analyze(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        anchors: Map<Int, Anchor>,
        faces: Boolean,
        people: Boolean,
        check: () -> Unit,
        progress: Progress,
        smart: Boolean = true,
    ): Plan {
        val marks = ArrayList<FrameMark>(info.times.size)
        val tracks = ObjectTracks(ctx, smart)
        var prev: GrayFrame? = null
        val continuity = DetectionHistory()
        var failed = false
        var includeAi = true
        var hasAnchor = false
        val signature =
            decode(ctx, uri, info, check) { index, pts, picture ->
                AnalysisFrame(picture, info).use { frame ->
                    val gray = frame.gray
                    val cut = prev?.let { gray.differsFrom(it) } ?: false
                    val anchor = anchors[index]
                    val boxes = mutableListOf<Box>()
                    var issue = ""
                    if (anchor != null) {
                        tracks.reset(frame, anchor.boxes)
                        boxes += anchor.boxes
                        failed = false
                        includeAi = anchor.auto
                        hasAnchor = true
                    } else if (tracks.hasTracks) {
                        if (cut) {
                            tracks.clear()
                            failed = true
                            issue = "場面が変わりました"
                        } else {
                            if (tracks.advance(frame, boxes)) failed = true
                        }
                    }
                    if (failed && issue.isEmpty()) issue = "対象を見失いました"
                    if (includeAi && (faces || people)) {
                        val candidates = Detectors.get(ctx).detect(frame.bitmap, faces, people)
                        for (c in candidates) if (boxes.none { it.overlap(c.box) > .8f })
                            boxes += c.box
                        val missing = continuity.update(candidates, anchor != null || cut)
                        if (candidates.isEmpty() && boxes.isEmpty()) issue = "検出候補がありません"
                        else if (missing > 0) issue = "検出した対象が途切れました（${missing}件）"
                        if (cut && anchor == null) issue = "場面が変わりました"
                    } else {
                        continuity.clear()
                        if (!hasAnchor) issue = "開始範囲が未指定です"
                    }
                    marks += FrameMark(pts, boxes.toList(), issue)
                    prev = gray
                    progress(index + 1, info.times.size)
                }
            }
        return Plan(marks, signature)
    }

    fun export(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        plan: Plan,
        strength: Int,
        coverGaps: Boolean,
        pending: (Uri?) -> Unit,
        check: () -> Unit,
        progress: Progress,
    ): Uri {
        require(
            plan.frames.size == info.times.size &&
                plan.frames.indices.all { plan.frames[it].pts == info.times[it] }
        ) {
            "動画を再解析してください。"
        }
        require(coverGaps || plan.gaps.isEmpty()) { "要確認の区間を確認してください。" }
        require(plan.frames.any { it.boxes.isNotEmpty() || (coverGaps && it.issue.isNotEmpty()) }) {
            "モザイクをかける対象がありません。"
        }
        val resolver = ctx.contentResolver
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "Bokashi-${UUID.randomUUID()}.mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Bokashi")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val dest =
            requireNotNull(resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values))
        try {
            pending(dest)
            requireNotNull(resolver.openFileDescriptor(dest, "rw")).use { fd ->
                val mux = MediaMuxer(fd.fileDescriptor, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
                try {
                    mux.setOrientationHint(info.rotation)
                    encode(ctx, uri, info, mux, check) { feed ->
                        val current =
                            decode(ctx, uri, info, check) { index, time, picture ->
                                val mark = plan.frames[index]
                                val boxes =
                                    if (mark.issue.isNotEmpty() && coverGaps) listOf(full)
                                    else mark.boxes
                                for (b in boxes) picture.mosaic(b, strength, info.rotation)
                                feed(picture, time)
                                progress(index + 1, info.times.size)
                            }
                        require(plan.sourceSignature == null || plan.sourceSignature == current) {
                            "解析後に元の動画が変わりました。枠を確認し、もう一度解析してください。"
                        }
                    }
                } finally {
                    mux.release()
                }
            }
            check()
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING, 0)
            require(resolver.update(dest, values, null, null) == 1) { "動画を公開できませんでした。" }
            pending(null)
            return dest
        } catch (e: Throwable) {
            resolver.delete(dest, null, null)
            pending(null)
            throw e
        }
    }

    private fun encode(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        mux: MediaMuxer,
        check: () -> Unit,
        frames: (((Planar, Long) -> Unit)) -> Unit,
    ) {
        val codec = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            val audio =
                (0 until ex.trackCount)
                    .filter { Clips.track(ex.getTrackFormat(it), "audio/") }
                    .associateWith { mux.addTrack(ex.getTrackFormat(it)) }
            val fps =
                if (info.times.size > 1)
                    ((info.times.size - 1) * 1_000_000.0 / (info.times.last() - info.times.first()))
                        .roundToInt()
                        .coerceIn(1, 240)
                else 30
            val format =
                MediaFormat.createVideoFormat(
                        MediaFormat.MIMETYPE_VIDEO_AVC,
                        info.width,
                        info.height,
                    )
                    .apply {
                        setInteger(
                            MediaFormat.KEY_COLOR_FORMAT,
                            MediaCodecInfo.CodecCapabilities.COLOR_FormatYUV420Flexible,
                        )
                        setInteger(MediaFormat.KEY_FRAME_RATE, fps)
                        setInteger(MediaFormat.KEY_I_FRAME_INTERVAL, 1)
                        setInteger(
                            MediaFormat.KEY_BIT_RATE,
                            (info.width.toLong() * info.height * fps * .18)
                                .toInt()
                                .coerceIn(600_000, 40_000_000),
                        )
                        setInteger(MediaFormat.KEY_MAX_B_FRAMES, 0)
                        val source =
                            ex.getTrackFormat(
                                (0 until ex.trackCount).first {
                                    Clips.track(ex.getTrackFormat(it), "video/")
                                }
                            )
                        for (key in
                            listOf(
                                MediaFormat.KEY_COLOR_STANDARD,
                                MediaFormat.KEY_COLOR_RANGE,
                                MediaFormat.KEY_COLOR_TRANSFER,
                            )) {
                            if (source.containsKey(key)) setInteger(key, source.getInteger(key))
                        }
                    }
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val out = MediaCodec.BufferInfo()
            var videoTrack = -1
            var written = 0
            fun drain(timeout: Long): Boolean {
                val idx = codec.dequeueOutputBuffer(out, timeout)
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    require(videoTrack < 0)
                    videoTrack = mux.addTrack(codec.outputFormat)
                    mux.start()
                } else if (idx >= 0) {
                    try {
                        if (
                            out.size > 0 && out.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                        ) {
                            check(videoTrack >= 0)
                            mux.writeSampleData(
                                videoTrack,
                                requireNotNull(codec.getOutputBuffer(idx)),
                                out,
                            )
                            written++
                        }
                    } finally {
                        codec.releaseOutputBuffer(idx, false)
                    }
                    return out.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0
                }
                return false
            }
            fun input(): Int {
                val start = SystemClock.elapsedRealtime()
                while (true) {
                    check()
                    drain(0)
                    val idx = codec.dequeueInputBuffer(WAIT_US)
                    if (idx >= 0) return idx
                    require(SystemClock.elapsedRealtime() - start < STALL_MS) {
                        "映像エンコーダーが応答しませんでした。"
                    }
                }
            }
            frames { picture, time ->
                val i = input()
                requireNotNull(codec.getInputImage(i)) { "この端末ではこのサイズの動画を書き出せません。" }
                    .use { picture.write(it) }
                codec.queueInputBuffer(i, 0, info.width * info.height * 3 / 2, time, 0)
                drain(0)
            }
            val eos = info.durationUs.coerceAtLeast(info.times.last() + 1)
            codec.queueInputBuffer(input(), 0, 0, eos, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            val end = SystemClock.elapsedRealtime()
            while (!drain(WAIT_US)) {
                check()
                require(SystemClock.elapsedRealtime() - end < STALL_MS) { "映像の確定に失敗しました。" }
            }
            require(written == info.times.size) { "書き出しフレーム数が一致しません。" }
            out.set(0, 0, eos, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
            mux.writeSampleData(videoTrack, ByteBuffer.allocate(0), out)
            for ((source, target) in audio) {
                // A negative first PTS can carry AAC encoder priming. Starting at
                // seekTo(0) drops it. MediaMuxer writes an edit list for this offset.
                val reader = MediaExtractor()
                try {
                    reader.setDataSource(ctx, uri, null)
                    reader.selectTrack(source)
                    var buf = ByteBuffer.allocateDirect(64 * 1024)
                    var lastTime = Long.MIN_VALUE
                    while (reader.sampleTrackIndex >= 0) {
                        check()
                        if (reader.sampleSize > buf.capacity())
                            buf = ByteBuffer.allocateDirect(Math.toIntExact(reader.sampleSize))
                        buf.clear()
                        val n = reader.readSampleData(buf, 0)
                        if (n < 0) break
                        require(reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_ENCRYPTED == 0) {
                            "暗号化された音声は読み込めません。"
                        }
                        val sync =
                            if (reader.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0)
                                MediaCodec.BUFFER_FLAG_KEY_FRAME
                            else 0
                        lastTime = reader.sampleTime
                        out.set(0, n, lastTime, sync)
                        mux.writeSampleData(target, buf, out)
                        if (!reader.advance()) break
                    }
                    val f = reader.getTrackFormat(source)
                    if (lastTime != Long.MIN_VALUE && f.containsKey(MediaFormat.KEY_DURATION)) {
                        val endTime = f.getLong(MediaFormat.KEY_DURATION)
                        if (endTime > lastTime) {
                            out.set(0, 0, endTime, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            mux.writeSampleData(target, ByteBuffer.allocate(0), out)
                        }
                    }
                } finally {
                    reader.release()
                }
            }
            mux.stop()
        } finally {
            try {
                codec.release()
            } finally {
                ex.release()
            }
        }
    }
}
