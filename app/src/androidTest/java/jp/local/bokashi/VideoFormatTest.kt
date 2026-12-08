package jp.local.bokashi

import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class VideoFormatTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx
        get() = inst.targetContext

    private val mask = Box(.14f, .29f, .41f, .64f)

    private fun withExport(asset: String, assertOutput: (Uri, ClipInfo, Uri, ClipInfo) -> Unit) {
        val source = File(ctx.cacheDir, asset)
        inst.context.assets.open(asset).use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        try {
            val uri = Uri.fromFile(source)
            val clip = Clips.inspect(ctx, uri)
            val plan = Plan(clip.times.map { FrameMark(it, listOf(mask)) })
            val output = MovieCodec.export(ctx, uri, clip, plan, 8, false, {}, {}, { _, _ -> })
            try {
                assertOutput(uri, clip, output, Clips.inspect(ctx, output))
            } finally {
                ctx.contentResolver.delete(output, null, null)
            }
        } finally {
            source.delete()
        }
    }

    @Test
    fun editedVideoPreviewsAndExportsOnlyTheTwelveMiddleFrames() =
        withExport("trimmed-timeline.mp4") { input, before, output, after ->
            assertEquals(12, before.times.size)
            assertEquals(12, after.times.size)
            assertEquals(1_000_000L, before.durationUs)
            assertTrue(abs(after.durationUs - before.durationUs) <= 1_000L)
            for (index in before.times.indices) {
                assertTrue(abs(before.times[index] - index * 1_000_000L / 12) <= 1L)
                assertTrue(abs(before.times[index] - after.times[index]) <= 1_000L)
            }
            val original = File(ctx.cacheDir, "trim-visible-reference.mp4")
            try {
                ctx.assets.open("sample/camera.mp4").use { stream ->
                    original.outputStream().use { stream.copyTo(it) }
                }
                val uri = Uri.fromFile(original)
                val uncut = Clips.inspect(ctx, uri)
                for (index in listOf(0, 6, 11)) {
                    val expected = Clips.preview(ctx, uri, uncut, index + 12)
                    val actual = Clips.preview(ctx, input, before, index)
                    try {
                        assertEquals(expected.width, actual.width)
                        assertEquals(expected.height, actual.height)
                        // Sample where the camera has moved since the hidden opening.
                        var error = 0L
                        var samples = 0
                        for (y in 104 until 200 step 2) for (x in 35 until 320 step 2) {
                            error +=
                                abs(
                                    android.graphics.Color.green(expected.getPixel(x, y)) -
                                        android.graphics.Color.green(actual.getPixel(x, y))
                                )
                            samples++
                        }
                        assertTrue(
                            "preview frame $index MAE=" + error.toDouble() / samples,
                            error.toDouble() / samples < 5.0,
                        )
                    } finally {
                        expected.recycle()
                        actual.recycle()
                    }
                }
            } finally {
                original.delete()
            }
            TestEvidence.write(ctx, "trimmed-video-export.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                    it.copyTo(stream)
                }
            }
        }

    @Test
    fun trimmedAudioDropsHiddenPacketsOutsideTheAudibleSecond() =
        withExport("trimmed-audio.mp4") { _, _, output, _ ->
            val reader = MediaExtractor()
            try {
                reader.setDataSource(ctx, output, null)
                reader.selectTrack(
                    (0 until reader.trackCount).single {
                        Clips.track(reader.getTrackFormat(it), "audio/")
                    }
                )
                var packets = 0
                while (reader.sampleTrackIndex >= 0) {
                    packets++
                    if (!reader.advance()) break
                }
                assertEquals(48, packets)
            } finally {
                reader.release()
            }
            TestEvidence.write(ctx, "trimmed-audio-export.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                    it.copyTo(stream)
                }
            }
        }

    @Test
    fun twoAacTracksIncludeTheirFirstPacketsAndKeepThePresentationDuration() =
        withExport("dual-audio.mp4") { input, _, output, _ ->
            fun duration(uri: Uri): Long {
                val reader = MediaMetadataRetriever()
                return try {
                    reader.setDataSource(ctx, uri)
                    requireNotNull(
                            reader.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                        )
                        .toLong()
                } finally {
                    reader.release()
                }
            }
            assertTrue("presentation duration", abs(duration(input) - duration(output)) <= 1L)
            val reader = MediaExtractor()
            try {
                reader.setDataSource(ctx, output, null)
                assertEquals(
                    2,
                    (0 until reader.trackCount).count {
                        Clips.track(reader.getTrackFormat(it), "audio/")
                    },
                )
            } finally {
                reader.release()
            }
            TestEvidence.write(ctx, "dual-audio-export.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                    it.copyTo(stream)
                }
            }
        }

    @Test
    fun hdHevcImportsAndExportsFullResolutionAvc() =
        withExport("hd-hevc.mp4") { input, info, out, saved ->
            assertEquals(1280, saved.width)
            assertEquals(720, saved.height)
            assertEquals(3, saved.times.size)
            assertTrue(info.times.zip(saved.times).all { (a, b) -> abs(a - b) < 1_000 })
            val reader = MediaExtractor()
            try {
                reader.setDataSource(ctx, out, null)
                assertEquals(
                    MediaFormat.MIMETYPE_VIDEO_AVC,
                    reader.getTrackFormat(0).getString(MediaFormat.KEY_MIME),
                )
            } finally {
                reader.release()
            }
            val a = Clips.preview(ctx, input, info, 1)
            val b = Clips.preview(ctx, out, saved, 1)
            try {
                val rect = Pictures.pixels(mask, a.width, a.height)
                var total = 0L
                for (y in rect.top until rect.bottom) for (x in rect.left until rect.right) {
                    total +=
                        abs(
                            android.graphics.Color.green(a.getPixel(x, y)) -
                                android.graphics.Color.green(b.getPixel(x, y))
                        )
                }
                assertTrue(total.toDouble() / (rect.width() * rect.height()) > 10)
            } finally {
                a.recycle()
                b.recycle()
            }
        }

    @Test
    fun originalEmbeddedCoverIsAbsentFromTheSavedMovie() =
        withExport("embedded-cover.mp4") { input, original, output, saved ->
            val marker = "BOKASHI_ORIGINAL_PREVIEW"
            fun containsMarker(uri: Uri) =
                requireNotNull(ctx.contentResolver.openInputStream(uri)).use {
                    it.readBytes().toString(Charsets.ISO_8859_1).contains(marker)
                }
            assertTrue(containsMarker(input))
            assertFalse(containsMarker(output))
            assertEquals(original.times.size, saved.times.size)
            val reader = MediaMetadataRetriever()
            try {
                reader.setDataSource(ctx, output)
                assertNull(reader.embeddedPicture)
            } finally {
                reader.release()
            }
        }

    @Test
    fun originalMovieLocationTitleAndArtistAreAbsentFromExport() =
        withExport("tagged.mp4") { input, _, out, _ ->
            fun metadata(uri: Uri): List<String?> {
                val r = MediaMetadataRetriever()
                try {
                    r.setDataSource(ctx, uri)
                    return listOf(
                            MediaMetadataRetriever.METADATA_KEY_LOCATION,
                            MediaMetadataRetriever.METADATA_KEY_TITLE,
                            MediaMetadataRetriever.METADATA_KEY_ARTIST,
                        )
                        .map { r.extractMetadata(it) }
                } finally {
                    r.release()
                }
            }
            val original = metadata(input)
            assertTrue(original[0].orEmpty().contains("+00."))
            assertEquals("BOKASHI_PRIVATE_TITLE", original[1])
            assertEquals("BOKASHI_PRIVATE_ARTIST", original[2])
            assertTrue(metadata(out).all { it.isNullOrEmpty() })
        }

    @Test
    fun changedPicturesWithIdenticalTimesCannotPublishOldMasks() {
        val a = File(ctx.cacheDir, "source-binding-a.mp4")
        val b = File(ctx.cacheDir, "source-binding-b.mp4")
        try {
            ctx.assets.open("sample/camera.mp4").use { input ->
                a.outputStream().use { input.copyTo(it) }
            }
            inst.context.assets.open("mirrored.mp4").use { input ->
                b.outputStream().use { input.copyTo(it) }
            }
            val ua = Uri.fromFile(a)
            val ub = Uri.fromFile(b)
            val first = Clips.inspect(ctx, ua)
            val replacement = Clips.inspect(ctx, ub)
            assertArrayEquals(first.times, replacement.times)
            val anchors = first.times.indices.associateWith { Anchor(listOf(mask), false) }
            val reviewed =
                MovieCodec.analyze(ctx, ua, first, anchors, false, false, {}, { _, _ -> }, false)
            var pending: Uri? = null
            val error =
                org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                    MovieCodec.export(
                        ctx,
                        ub,
                        replacement,
                        reviewed,
                        8,
                        false,
                        { if (it != null) pending = it },
                        {},
                        { _, _ -> },
                    )
                }
            assertTrue(error.message.orEmpty().contains("元の動画が変わりました"))
            val id = android.content.ContentUris.parseId(requireNotNull(pending))
            ctx.contentResolver
                .query(
                    android.provider.MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
                    arrayOf("_id"),
                    "_id=?",
                    arrayOf(id.toString()),
                    null,
                )!!
                .use { assertEquals(0, it.count) }
        } finally {
            a.delete()
            b.delete()
        }
    }
}
