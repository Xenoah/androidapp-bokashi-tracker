package jp.local.bokashi

import android.content.ContentValues
import android.content.Context
import android.media.*
import android.net.Uri
import android.os.Build
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.provider.MediaStore
import androidx.media3.common.ColorInfo
import androidx.media3.common.util.MediaFormatUtil
import androidx.media3.container.Mp4OrientationData
import androidx.media3.muxer.BufferInfo as Mp4BufferInfo
import androidx.media3.muxer.Mp4Muxer
import androidx.media3.muxer.SeekableMuxerOutput
import java.nio.ByteBuffer
import java.util.UUID
import kotlin.math.*

typealias Progress = (Int, Int) -> Unit

@androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
object MovieCodec {
    private const val WAIT_US = 10_000L
    private const val STALL_MS = 90_000L
    private val full = Box(0f, 0f, 1f, 1f)

    private fun decode(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        check: () -> Unit,
        previewFrames: IntRange? = null,
        visit: (Int, Long, Planar) -> Unit,
    ): String {
        val ex = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            ex.setDataSource(ctx, uri, null)
            val track =
                (0 until ex.trackCount).first { Clips.track(ex.getTrackFormat(it), "video/") }
            val format = ex.getTrackFormat(track)
            val container =
                Mp4Timeline.read(ctx, uri)
                    .colors[Clips.number(format, MediaFormat.KEY_TRACK_ID, -1)]
            val signaled = VideoColor.resolve(format, container)
            // Bind reviewed boxes to the encoded pictures and their display orientation.
            val digest = java.security.MessageDigest.getInstance("SHA-256")
            val header = ByteBuffer.allocate(32)
            header.putInt(info.width).putInt(info.height).putInt(info.rotation)
            header.putLong(info.timeShiftUs).putLong(info.editEndUs ?: -1L)
            if (info.mirrorInput) header.putInt(1)
            digest.update(header.array(), 0, header.position())
            digest.update(
                requireNotNull(format.getString(MediaFormat.KEY_MIME))
                    .toByteArray(Charsets.US_ASCII)
            )
            for (key in format.keys.filter { it.startsWith("csd-") }.sorted()) {
                format.getByteBuffer(key)?.duplicate()?.let { digest.update(it) }
            }
            ex.selectTrack(track)
            val previewTime = previewFrames?.let { info.times[it.first] }
            val previewEnd = previewFrames?.let { info.times[it.last] }
            if (previewTime != null) {
                ex.seekTo(
                    (previewTime - info.timeShiftUs).coerceAtLeast(0),
                    MediaExtractor.SEEK_TO_PREVIOUS_SYNC,
                )
            }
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
            val frame =
                Planar(info.width, info.height).apply {
                    matrix = SdrMatrix.forDecoder(format, format, signaled)
                }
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
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    frame.matrix = SdrMatrix.forDecoder(codec.outputFormat, format, signaled)
                }
                if (idx >= 0) {
                    try {
                        val presented =
                            if (out.size > 0) info.visibleTime(out.presentationTimeUs) else null
                        if (
                            presented != null &&
                                (previewTime == null ||
                                    presented in previewTime..requireNotNull(previewEnd))
                        ) {
                            val index = (previewFrames?.first ?: 0) + count
                            require(index < info.times.size && info.times[index] == presented) {
                                "フレームの時刻がプレビューと一致しません。"
                            }
                            requireNotNull(codec.getOutputImage(idx)) { "この動画形式の画素を読み出せません。" }
                                .use { frame.read(it) }
                            if (info.mirrorInput) frame.mirrorHorizontally()
                            visit(index, presented, frame)
                            if (index == previewFrames?.last) return ""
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

    internal fun preview(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        index: Int,
        maxEdge: Int = 640,
    ): android.graphics.Bitmap {
        var result: android.graphics.Bitmap? = null
        decode(ctx, uri, info, {}, index..index) { _, _, picture ->
            result = picture.bitmap(info, maxEdge)
        }
        return requireNotNull(result) { "編集区間のコマを読み込めませんでした。" }
    }

    /** Decode in bounded batches so a long interval never retains full video frames in RAM. */
    internal fun proposeInterval(
        ctx: Context, project: Project, info: ClipInfo, plan: Plan, seed: Int, box: Box,
        check: () -> Unit,
    ): IntervalRepair {
        val range = plan.ranges.single { seed in it }
        var seedImage: IntervalImage? = null
        decode(ctx, project.uri, info, check, seed..seed) { _, _, picture ->
            seedImage = picture.intervalImage(info)
        }
        fun follow(step: Int): List<Box> {
            val tracker = IntervalTracker(requireNotNull(seedImage), box)
            val result = ArrayList<Box>()
            var cursor = seed + step
            // A seed placed on an existing mask needs a human check before any extension.
            if (plan.frames[seed].boxes.any { overlapsSubject(it, box) }) return result
            while (cursor in range) {
                check()
                val batch = if (step > 0) cursor..minOf(cursor + 23, range.last)
                    else maxOf(cursor - 23, range.first)..cursor
                val decoded = ArrayList<IntervalImage>(batch.count())
                decode(ctx, project.uri, info, check, batch) { _, _, picture -> decoded.add(picture.intervalImage(info)) }
                for (i in if (step > 0) batch else batch.reversed()) {
                    check()
                    // An editor-defined entry or a different warning has its own review boundary.
                    val boundary = maxOf(i, i - step)
                    if (plan.frames[i].issue != plan.frames[seed].issue ||
                        plan.frames[boundary].issue == "場面が変わりました" || boundary in project.anchors ||
                        (project.entrySource == plan.sourceSignature && boundary in project.confirmedEntries)
                    ) return result
                    val next = tracker.next(decoded[i - batch.first], plan.frames[i].boxes) ?: return result
                    result.add(next)
                }
                cursor += step * batch.count()
            }
            return result
        }
        val before = follow(-1)
        val after = follow(1)
        val span = seed - before.size..seed + after.size
        return IntervalRepair(span, before.asReversed() + box + after, project.revision,
            IntervalRepair.fingerprint(plan.frames, span))
    }

    private fun applyMark(
        picture: Planar,
        mark: FrameMark,
        projectStrength: Int,
        coverGaps: Boolean,
        rotation: Int,
    ) {
        val boxes = if (mark.issue.isNotEmpty() && coverGaps) listOf(full) else mark.boxes
        for (box in boxes) picture.mosaic(box, projectStrength, rotation)
    }

    /** Render a short sequence from the source YUV planes using the same operation as export. */
    internal fun reviewFrames(
        ctx: Context,
        project: Project,
        info: ClipInfo,
        plan: Plan,
        indices: IntRange,
        maxEdge: Int,
    ): List<android.graphics.Bitmap> {
        require(
            indices.first in info.times.indices &&
                indices.last in indices.first until info.times.size
        )
        val frames = ArrayList<android.graphics.Bitmap>(indices.count())
        try {
            decode(ctx, project.uri, info, {}, indices) { index, time, picture ->
                val mark = plan.frames[index]
                require(mark.pts == time) { "フレームの時刻が確認結果と一致しません。再解析してください。" }
                applyMark(picture, mark, project.strength, project.coverGaps, info.rotation)
                frames.add(picture.bitmap(info, maxEdge))
            }
            require(frames.size == indices.count()) { "確認用のコマを読み込めませんでした。" }
            return frames
        } catch (failure: Throwable) {
            frames.forEach { it.recycle() }
            throw failure
        }
    }

    private data class TurnFrame(
        val candidates: MutableList<Candidate>?, val rawFaces: Int, val anchor: Boolean,
        val cut: Boolean, var uncertain: Boolean = false,
    )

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
        detail: Boolean = false,
        confirmedEntries: Set<Int> = emptySet(),
        minimumFaces: Int = 0,
        minimumPeople: Int = 0,
        entrySource: String = "",
        turnHeads: Boolean = false,
    ): Plan {
        require(minimumFaces >= 0 && minimumPeople >= 0)
        val marks = ArrayList<FrameMark>(info.times.size)
        val tracks = ObjectTracks(ctx, smart)
        var prev: GrayFrame? = null
        val continuity = DetectionHistory()
        val review = if (faces || people) DetectionReview(info.times.size) else null
        var failed = false
        var includeAi = true
        var hasAnchor = false
        val turnFrames = if (faces && turnHeads) ArrayList<TurnFrame>(info.times.size) else null
        val headTracker = turnFrames?.let { timeline ->
            TurnHeads { frame, observed, mask ->
                val row = requireNotNull(timeline[frame].candidates)
                if (observed == null) row += Candidate(mask, "face", 0f)
                else {
                    val i = row.indexOf(observed)
                    row[i] = observed.copy(box = mask)
                }
            }
        }

        fun automatic(index: Int, base: FrameMark, candidates: List<Candidate>, rawFaces: Int,
                      anchor: Boolean, cut: Boolean, uncertain: Boolean = false): FrameMark {
            val boxes = base.boxes.toMutableList()
            for (c in candidates) if (boxes.none { it.overlap(c.box) > .8f }) boxes += c.box
            val reviewed = requireNotNull(review)
            reviewed.observe(index, candidates, anchor || cut)
            val missing = continuity.update(candidates, anchor || cut)
            var issue = base.issue
            if (candidates.isEmpty() && boxes.isEmpty()) issue = "検出候補がありません"
            else if (missing > 0) issue = "検出した対象が途切れました（${missing}件）"
            if (issue.isEmpty() && (minimumFaces > 0 || minimumPeople > 0)) {
                issue = reviewed.belowMinimum(index, if (faces) minimumFaces else 0,
                    if (people) minimumPeople else 0, rawFaces)
            }
            if (uncertain && issue.isEmpty()) issue = "人物を区別できません。頭の位置を確認してください"
            if (cut && !anchor) issue = "場面が変わりました"
            return base.copy(boxes = boxes, issue = issue)
        }
        val signature =
            decode(ctx, uri, info, check) { index, pts, picture ->
                AnalysisFrame(picture, info, detail && (faces || people)).use { frame ->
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
                    val base = FrameMark(pts, boxes, issue)
                    if (includeAi && (faces || people)) {
                        val found = Detectors.get(ctx).detect(frame.bitmap, faces, people || headTracker != null, detail) { _, _ -> check() }
                        val rawFaces = found.count { it.kind == "face" }
                        if (headTracker != null && turnFrames != null) {
                            val row = TurnFrame(found.filter { people || it.kind == "face" }.toMutableList(),
                                rawFaces, anchor != null, cut)
                            turnFrames += row
                            if (cut || anchor != null || index in confirmedEntries) headTracker.reset()
                            row.uncertain = headTracker.observe(index, found.filter { it.kind == "person" }.map(frame::turnBody),
                                found.filter { it.kind == "face" }, frame::shirtColour)
                            marks += base
                        } else marks += automatic(index, base, found, rawFaces, anchor != null, cut)
                    } else {
                        if (turnFrames != null) {
                            turnFrames += TurnFrame(null, 0, anchor != null, cut)
                            headTracker?.reset()
                        } else {
                            review?.manual(index)
                            continuity.clear()
                        }
                        marks += if (hasAnchor) base else base.copy(issue = "開始範囲が未指定です")
                    }
                    prev = gray
                    progress(index + 1, info.times.size)
                }
            }
        check()
        // A later real face can confirm an uninterrupted prefix of rear views.
        // Run the ordinary review guards on the completed head masks, in presentation order.
        turnFrames?.forEachIndexed { index, row ->
            check()
            if (row.candidates == null) {
                review?.manual(index)
                continuity.clear()
            } else {
                marks[index] = automatic(index, marks[index], row.candidates, row.rawFaces,
                    row.anchor, row.cut, row.uncertain)
            }
        }
        review?.markEarlierMisses(
            marks,
            if (entrySource == signature) confirmedEntries else emptySet(),
        )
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
        require(MediaStore.VOLUME_EXTERNAL_PRIMARY in MediaStore.getExternalVolumeNames(ctx)) {
            "端末の共有ストレージを開けません。ロックを解除してから再実行してください。"
        }
        val values =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, "Bokashi-${UUID.randomUUID()}.mp4")
                put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Movies/Bokashi")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val dest =
            requireNotNull(
                resolver.insert(
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY),
                    values,
                )
            )
        try {
            pending(dest)
            fun writeOutput(normalizeFullRange: Boolean) {
                val fd = requireNotNull(resolver.openFileDescriptor(dest, "rwt"))
                ParcelFileDescriptor.AutoCloseOutputStream(fd).use { output ->
                    Mp4Muxer.Builder(SeekableMuxerOutput.of(output))
                        .setSampleBatchingEnabled(false)
                        .setAttemptStreamableOutputEnabled(false)
                        .build()
                        .use { mux ->
                            mux.addMetadataEntry(Mp4OrientationData(info.rotation))
                            encode(ctx, uri, info, mux, check, normalizeFullRange) { feed ->
                                val current =
                                    decode(ctx, uri, info, check) { index, time, picture ->
                                        val mark = plan.frames[index]
                                        applyMark(picture, mark, strength, coverGaps, info.rotation)
                                        feed(picture, time)
                                        progress(index + 1, info.times.size)
                                    }
                                require(
                                    plan.sourceSignature == null || plan.sourceSignature == current
                                ) {
                                    "解析後に元の動画が変わりました。枠を確認し、もう一度解析してください。"
                                }
                            }
                        }
                }
            }
            try {
                writeOutput(false)
            } catch (_: EncoderUsesLimitedRange) {
                // Discard the unfinished muxer and start the same hidden file again. Some
                // encoders ignore full-range requests and explicitly signal limited range.
                check()
                writeOutput(true)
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

    private fun Mp4Muxer.writeSample(track: Int, data: ByteBuffer, info: MediaCodec.BufferInfo) {
        val slice = data.duplicate()
        slice.limit(info.offset + info.size)
        slice.position(info.offset)
        // Some encoders attach EOS to the final access unit. Write its data first, then the
        // explicit empty EOS carrying the reviewed track's end timestamp.
        val flags =
            if (info.size > 0) info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM.inv()
            else info.flags
        writeSampleData(
            track,
            slice.slice(),
            Mp4BufferInfo(info.presentationTimeUs, info.size, flags),
        )
    }

    private fun copyColor(from: MediaFormat, into: MediaFormat) {
        for (key in
            listOf(
                MediaFormat.KEY_COLOR_STANDARD,
                MediaFormat.KEY_COLOR_RANGE,
                MediaFormat.KEY_COLOR_TRANSFER,
            )) {
            if (from.containsKey(key) && from.getInteger(key) > 0)
                into.setInteger(key, from.getInteger(key))
        }
    }

    private class EncoderUsesLimitedRange : Exception()

    private fun encode(
        ctx: Context,
        uri: Uri,
        info: ClipInfo,
        mux: Mp4Muxer,
        check: () -> Unit,
        normalizeFullRange: Boolean,
        frames: (((Planar, Long) -> Unit)) -> Unit,
    ) {
        var encoder: MediaCodec? = null
        val ex = MediaExtractor()
        try {
            ex.setDataSource(ctx, uri, null)
            val metadata = Mp4Timeline.read(ctx, uri)
            val audioEdits = metadata.audio
            val audio =
                (0 until ex.trackCount)
                    .filter { Clips.track(ex.getTrackFormat(it), "audio/") }
                    .associateWith {
                        mux.addTrack(
                            MediaFormatUtil.createFormatFromMediaFormat(ex.getTrackFormat(it))
                        )
                    }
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
                        copyColor(source, this)
                        VideoColor.resolve(
                                source,
                                metadata.colors[Clips.number(source, MediaFormat.KEY_TRACK_ID, -1)],
                            )
                            ?.let { color ->
                                color.standard?.let {
                                    setInteger(MediaFormat.KEY_COLOR_STANDARD, it)
                                }
                                color.range?.let { setInteger(MediaFormat.KEY_COLOR_RANGE, it) }
                            }
                    }
            // Some accelerated AVC encoders accept a full-range input but emit limited-range
            // SPS flags. Use a supported software encoder for these inputs when available.
            val fullRange =
                format.getInteger(MediaFormat.KEY_COLOR_RANGE, 0) == MediaFormat.COLOR_RANGE_FULL
            if (normalizeFullRange) {
                check(fullRange)
                format.setInteger(MediaFormat.KEY_COLOR_RANGE, MediaFormat.COLOR_RANGE_LIMITED)
            }
            val software =
                if (fullRange) {
                    MediaCodecList(MediaCodecList.REGULAR_CODECS).codecInfos.firstOrNull { candidate
                        ->
                        candidate.isEncoder &&
                            candidate.isSoftwareOnly &&
                            !candidate.isAlias &&
                            candidate.supportedTypes.any {
                                it.equals(MediaFormat.MIMETYPE_VIDEO_AVC, true)
                            } &&
                            candidate
                                .getCapabilitiesForType(MediaFormat.MIMETYPE_VIDEO_AVC)
                                .isFormatSupported(format)
                    }
                } else null
            val codec =
                if (software != null) MediaCodec.createByCodecName(software.name)
                else MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            encoder = codec
            codec.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            codec.start()
            val out = MediaCodec.BufferInfo()
            var videoTrack = -1
            var correctedColor: IntArray? = null
            var written = 0
            fun drain(timeout: Long): Boolean {
                val idx = codec.dequeueOutputBuffer(out, timeout)
                if (idx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    require(videoTrack < 0)
                    val outputFormat = codec.outputFormat
                    val codedRange = VideoColor.fromFormat(outputFormat)?.range
                    if (
                        fullRange &&
                            !normalizeFullRange &&
                            codedRange == MediaFormat.COLOR_RANGE_LIMITED
                    )
                        throw EncoderUsesLimitedRange()
                    require(!normalizeFullRange || codedRange != MediaFormat.COLOR_RANGE_FULL) {
                        "この端末では動画の色域を正しく書き出せません。"
                    }
                    val targetColor = MediaFormatUtil.createFormatFromMediaFormat(format).colorInfo
                    val csd = outputFormat.getByteBuffer("csd-0")?.duplicate()
                    if (targetColor != null && csd != null && csd.remaining() in 5..65536) {
                        val fields =
                            intArrayOf(
                                ColorInfo.colorSpaceToIsoColorPrimaries(targetColor.colorSpace),
                                ColorInfo.colorTransferToIsoTransferCharacteristics(
                                    targetColor.colorTransfer
                                ),
                                ColorInfo.colorSpaceToIsoMatrixCoefficients(targetColor.colorSpace),
                            )
                        val bytes = ByteArray(csd.remaining()).also(csd::get)
                        VideoColor.correctIdentityMatrix(bytes, fields[0], fields[1], fields[2])
                            ?.let {
                                outputFormat.setByteBuffer("csd-0", ByteBuffer.wrap(it))
                                correctedColor = fields
                            }
                    }
                    videoTrack =
                        mux.addTrack(
                            MediaFormatUtil.createFormatFromMediaFormat(
                                outputFormat.apply {
                                    // Software encoders on API 29 can omit the colour description
                                    // from
                                    // their output format. These are the same YUV planes we
                                    // submitted.
                                    copyColor(format, this)
                                }
                            )
                        )
                } else if (idx >= 0) {
                    try {
                        if (
                            out.size > 0 && out.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0
                        ) {
                            check(videoTrack >= 0)
                            val buffer = requireNotNull(codec.getOutputBuffer(idx))
                            val fields = correctedColor
                            // Some encoders repeat their SPS inside sync samples. Keep the
                            // in-band header consistent with the track configuration.
                            val fixed =
                                if (
                                    fields != null &&
                                        out.flags and MediaCodec.BUFFER_FLAG_KEY_FRAME != 0 &&
                                        VideoColor.hasParameterSetBeforePicture(
                                            buffer,
                                            out.offset,
                                            out.size,
                                        )
                                ) {
                                    val copy =
                                        buffer.duplicate().apply {
                                            position(out.offset)
                                            limit(out.offset + out.size)
                                        }
                                    val bytes = ByteArray(copy.remaining()).also(copy::get)
                                    VideoColor.correctIdentityMatrix(
                                        bytes,
                                        fields[0],
                                        fields[1],
                                        fields[2],
                                    )
                                } else null
                            if (fixed == null) mux.writeSample(videoTrack, buffer, out)
                            else {
                                val corrected =
                                    MediaCodec.BufferInfo().apply {
                                        set(0, fixed.size, out.presentationTimeUs, out.flags)
                                    }
                                mux.writeSample(videoTrack, ByteBuffer.wrap(fixed), corrected)
                            }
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
                if (normalizeFullRange) picture.convertFullToLimitedRange()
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
            mux.writeSample(videoTrack, ByteBuffer.allocate(0), out)
            for ((source, target) in audio) {
                // Read from the physical beginning so the edit can retain necessary AAC priming.
                // Android 10 exposes the same delay in MediaFormat, with timestamps starting at
                // zero.
                val reader = MediaExtractor()
                try {
                    reader.setDataSource(ctx, uri, null)
                    val format = reader.getTrackFormat(source)
                    reader.selectTrack(source)
                    val first = reader.sampleTime
                    val edit = audioEdits[Clips.number(format, MediaFormat.KEY_TRACK_ID, -1)]
                    val delayUs =
                        if (edit != null) first - edit.firstUs
                        else if (
                            Build.VERSION.SDK_INT == 29 &&
                                first == 0L &&
                                format.getString(MediaFormat.KEY_MIME) ==
                                    MediaFormat.MIMETYPE_AUDIO_AAC
                        ) {
                            // Android 10 reports this format key before its public constant was
                            // added in API 30.
                            val samples = Clips.number(format, "encoder-delay", 0)
                            samples.toLong() * 1_000_000L /
                                format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        } else 0L
                    var buf = ByteBuffer.allocateDirect(64 * 1024)
                    var lastTime = Long.MIN_VALUE
                    while (reader.sampleTrackIndex >= 0) {
                        check()
                        val time = reader.sampleTime - delayUs
                        if (edit != null && time >= edit.endUs) break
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
                        val hasNext = reader.advance()
                        // Preserve only the access unit crossing the audible start, plus audible
                        // packets. Copying a whole hidden prefix would expose trimmed source audio.
                        val beforeEdit =
                            edit != null &&
                                time < edit.startUs &&
                                hasNext &&
                                reader.sampleTime - delayUs < edit.startUs
                        if (!beforeEdit) {
                            lastTime = time
                            out.set(0, n, time, sync)
                            mux.writeSample(target, buf, out)
                        }
                        if (!hasNext) break
                    }
                    if (
                        lastTime != Long.MIN_VALUE &&
                            (edit != null || format.containsKey(MediaFormat.KEY_DURATION))
                    ) {
                        val endTime =
                            edit?.endUs
                                ?: (format.getLong(MediaFormat.KEY_DURATION) + first - delayUs)
                        if (endTime > lastTime) {
                            out.set(0, 0, endTime, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                            mux.writeSample(target, ByteBuffer.allocate(0), out)
                        }
                    }
                } finally {
                    reader.release()
                }
            }
        } finally {
            try {
                encoder?.release()
            } finally {
                ex.release()
            }
        }
    }
}
