package jp.local.bokashi

import android.content.Context
import android.media.MediaExtractor
import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.*
import org.junit.Assert.*
import org.junit.Test

class MovieTest {
    private val ctx: Context
        get() = InstrumentationRegistry.getInstrumentation().targetContext

    private fun fixture(): Uri {
        val f = File(ctx.cacheDir, "camera-test.mp4")
        ctx.assets.open("sample/camera.mp4").use { input ->
            f.outputStream().use { input.copyTo(it) }
        }
        return Uri.fromFile(f)
    }

    private val anchor = Anchor(listOf(Box(.089f, .334f, .35f, .606f)), false)

    private fun audio(uri: Uri): Pair<List<Long>, List<Byte>> {
        val x = MediaExtractor()
        try {
            x.setDataSource(ctx, uri, null)
            x.selectTrack(
                (0 until x.trackCount).first { Clips.track(x.getTrackFormat(it), "audio/") }
            )
            val digest = MessageDigest.getInstance("SHA-256")
            val times = mutableListOf<Long>()
            val buf = ByteBuffer.allocate(16384)
            while (x.sampleTrackIndex >= 0) {
                buf.clear()
                val n = x.readSampleData(buf, 0)
                if (n < 0) break
                times += x.sampleTime
                digest.update(buf.array(), 0, n)
                if (!x.advance()) break
            }
            return times to digest.digest().toList()
        } finally {
            x.release()
        }
    }

    @Test
    fun tracksMovingCameraAndBurnsPixelsIntoMp4WithAudio() {
        val uri = fixture()
        val info = Clips.inspect(ctx, uri)
        assertEquals(36, info.times.size)
        val plan =
            MovieCodec.analyze(ctx, uri, info, mapOf(0 to anchor), false, false, {}, { _, _ -> })
        assertTrue("unresolved: ${plan.gaps}", plan.gaps.isEmpty())
        val overlaps =
            plan.frames.mapIndexed { i, f ->
                val x = 45 + 6 * i
                val y = 115 + round(7 * sin(i * Math.PI / 18)).toInt()
                val expected = Box(x / 480f, (y - 8) / 320f, (x + 120) / 480f, (y + 76) / 320f)
                f.boxes.single().overlap(expected)
            }
        assertTrue("minimum overlap=${overlaps.min()}", overlaps.min() > .65f)
        Log.i(
            "BokashiTest",
            "generated 36 frames minimum IoU ${overlaps.min()}, mean ${overlaps.average()}",
        )
        val saved = MovieCodec.export(ctx, uri, info, plan, 7, false, {}, {}, { _, _ -> })
        try {
            val output = Clips.inspect(ctx, saved)
            assertEquals(info.rotation, output.rotation)
            assertEquals(info.times.size, output.times.size)
            assertTrue(info.times.zip(output.times).all { (a, b) -> abs(a - b) < 1000 })
            assertTrue(
                "duration ${info.durationUs}/${output.durationUs}",
                abs(info.durationUs - output.durationUs) < 2500,
            )
            val (sourceTimes, sourceAudio) = audio(uri)
            val (outTimes, outAudio) = audio(saved)
            assertEquals(sourceAudio, outAudio)
            assertTrue(
                sourceTimes.size == outTimes.size &&
                    sourceTimes.zip(outTimes).all { (a, b) -> abs(a - b) < 1000 }
            )
            for (i in listOf(0, 15, 35)) {
                val a = Clips.preview(ctx, uri, info, i)
                val b = Clips.preview(ctx, saved, output, i)
                val mask = Pictures.pixels(plan.frames[i].boxes.single(), a.width, a.height)
                var inside = 0L
                var outside = 0L
                var ni = 0
                var no = 0
                for (y in 2 until a.height - 2 step 2) for (x in 2 until a.width - 2 step 2) {
                    val aa = (a.getPixel(x, y) shr 8) and 255
                    val bb = (b.getPixel(x, y) shr 8) and 255
                    val delta = abs(aa - bb)
                    if (mask.contains(x, y)) {
                        inside += delta
                        ni++
                    } else {
                        outside += delta
                        no++
                    }
                }
                assertTrue("inside frame $i ${inside.toDouble()/ni}", inside.toDouble() / ni > 12.0)
                assertTrue(
                    "outside frame $i ${outside.toDouble()/no}",
                    outside.toDouble() / no < 9.0,
                )
                a.recycle()
                b.recycle()
            }
        } finally {
            ctx.contentResolver.delete(saved, null, null)
        }
    }

    @Test
    fun exportRefusesUnreviewedGapBeforePublication() {
        val uri = fixture()
        val info = Clips.inspect(ctx, uri)
        val plan = Plan(info.times.map { FrameMark(it, emptyList(), "対象を見失いました") })
        var created = false
        try {
            MovieCodec.export(ctx, uri, info, plan, 5, false, { created = true }, {}, { _, _ -> })
            fail("expected review gate")
        } catch (e: IllegalArgumentException) {
            assertFalse(created)
        }
    }

    @Test
    fun rotatedVariableRateClipKeepsTimesAndBakesAtDisplayCoordinates() {
        val fixture = File(ctx.cacheDir, "rotated-test.mp4")
        InstrumentationRegistry.getInstrumentation()
            .context
            .assets
            .open("rotated-variable.mp4")
            .use { input -> fixture.outputStream().use { input.copyTo(it) } }
        val uri = Uri.fromFile(fixture)
        val info = Clips.inspect(ctx, uri)
        assertEquals(90, info.rotation)
        assertTrue(info.times.toList().zipWithNext { a, b -> (b - a) / 10000 }.distinct().size > 1)
        val preview = Clips.preview(ctx, uri, info, 0)
        assertEquals(160, preview.width)
        assertEquals(240, preview.height)
        // Clockwise display maps the starting camera to the upper middle.
        val box = Box(.37f, .09f, .69f, .36f)
        val plan = Plan(info.times.map { FrameMark(it, listOf(box)) })
        val out = MovieCodec.export(ctx, uri, info, plan, 10, false, {}, {}, { _, _ -> })
        try {
            val result = Clips.inspect(ctx, out)
            assertEquals(info.rotation, result.rotation)
            assertEquals(info.times.size, result.times.size)
            assertTrue(info.times.zip(result.times).all { (a, b) -> abs(a - b) < 1000 })
            val baked = Clips.preview(ctx, out, result, 0)
            val r = Pictures.pixels(box, baked.width, baked.height)
            var inside = 0L
            var outside = 0L
            var ni = 0
            var no = 0
            for (y in 0 until baked.height) for (x in 0 until baked.width) {
                val a = android.graphics.Color.green(preview.getPixel(x, y))
                val b = android.graphics.Color.green(baked.getPixel(x, y))
                if (r.contains(x, y)) {
                    inside += abs(a - b)
                    ni++
                } else {
                    outside += abs(a - b)
                    no++
                }
            }
            assertTrue("masked MAE=${inside.toDouble()/ni}", inside.toDouble() / ni > 14)
            assertTrue("outside MAE=${outside.toDouble()/no}", outside.toDouble() / no < 9)
        } finally {
            ctx.contentResolver.delete(out, null, null)
            fixture.delete()
        }
    }

    @Test
    fun cancellationRemovesPendingMovie() {
        val uri = fixture()
        val info = Clips.inspect(ctx, uri)
        val plan = Plan(info.times.map { FrameMark(it, anchor.boxes) })
        var pending: Uri? = null
        var cancelled = false
        try {
            MovieCodec.export(
                ctx,
                uri,
                info,
                plan,
                5,
                false,
                { if (it != null) pending = it },
                { if (cancelled) throw java.util.concurrent.CancellationException() },
                { _, _ -> cancelled = true },
            )
            fail("expected cancellation")
        } catch (expected: java.util.concurrent.CancellationException) {
            assertNotNull(pending)
            ctx.contentResolver
                .query(
                    pending!!,
                    arrayOf(android.provider.MediaStore.MediaColumns._ID),
                    null,
                    null,
                    null,
                )!!
                .use { assertEquals(0, it.count) }
        }
    }

    private fun testAsset(name: String): Uri {
        val file = File(ctx.cacheDir, name)
        InstrumentationRegistry.getInstrumentation().context.assets.open(name).use { input ->
            file.outputStream().use { output -> input.copyTo(output) }
        }
        return Uri.fromFile(file)
    }

    @Test
    fun aiTrackingPausesAtOcclusionAndCanRestartAtAnotherAnchor() {
        val uri = testAsset("occlusion.mp4")
        val clip = Clips.inspect(ctx, uri)
        val start = Box(36 / 384f, 95 / 256f, 124 / 384f, 157 / 256f)
        val reset = Box(123 / 384f, 65 / 256f, 278 / 384f, 184 / 256f)
        val marks =
            MovieCodec.analyze(
                ctx,
                uri,
                clip,
                mapOf(0 to Anchor(listOf(start), false), 16 to Anchor(listOf(reset), false)),
                false,
                false,
                {},
                { _, _ -> },
                smart = true,
            )
        assertEquals(24, marks.frames.size)
        assertTrue(
            "unexpected failures before occlusion: ${marks.gaps}",
            (0..11).all { marks.frames[it].issue.isEmpty() },
        )
        assertTrue(
            "occlusion cleared too early",
            (12..15).all { marks.frames[it].issue.isNotBlank() },
        )
        assertTrue(
            "corrected frame did not restart tracking",
            (16..19).all { marks.frames[it].boxes.isNotEmpty() && marks.frames[it].issue.isEmpty() },
        )
        assertTrue("scene cut was accepted", (20..23).all { marks.frames[it].issue.isNotBlank() })
        Log.i("BokashiTest", "occlusion + cut reviewed ${marks.ranges.joinToString()}")
        val saved = MovieCodec.export(ctx, uri, clip, marks, 8, true, {}, {}, { _, _ -> })
        try {
            val outInfo = Clips.inspect(ctx, saved)
            val a = Clips.preview(ctx, uri, clip, 12)
            val b = Clips.preview(ctx, saved, outInfo, 12)
            // A row crossing the ground lines lies well outside the original camera area.
            var changed = 0
            for (y in 180..245 step 2) for (x in 10..370 step 2) if (
                abs(
                    android.graphics.Color.green(a.getPixel(x, y)) -
                        android.graphics.Color.green(b.getPixel(x, y))
                ) >= 5
            )
                changed++
            assertTrue(
                "full-frame fallback did not alter the distant pattern: $changed",
                changed > 40,
            )
        } finally {
            ctx.contentResolver.delete(saved, null, null)
        }
    }

    @Test
    fun minimumCountsApplyOnlyToTheEnabledKindOnRealVideoFrames() {
        val uri = testAsset("people.mp4")
        val clip = Clips.inspect(ctx, uri)
        fun analyze(faces: Boolean, people: Boolean, minFaces: Int, minPeople: Int) =
            MovieCodec.analyze(ctx, uri, clip, emptyMap(), faces, people, {}, { _, _ -> },
                minimumFaces = minFaces, minimumPeople = minPeople)

        val bodies = analyze(false, true, 3, 3)
        assertEquals(listOf(0, 1), bodies.gaps)
        assertTrue(bodies.frames.all { f ->
            f.boxes.size == 2 && f.boxes.all { it.height > .65f } &&
                f.issue.contains("全身 2 / 3件") && !f.issue.contains("顔")
        })
        val faces = analyze(true, false, 2, 3)
        assertTrue(faces.gaps.isEmpty())
        assertTrue(faces.frames.all { f -> f.boxes.size == 2 && f.boxes.all { it.height < .35f } })
    }

    @Test
    fun videoDetectsTwoFacesAndBodiesOnBothFrames() {
        val uri = testAsset("people.mp4")
        val clip = Clips.inspect(ctx, uri)
        val marks = MovieCodec.analyze(ctx, uri, clip, emptyMap(), true, true, {}, { _, _ -> })
        assertEquals(2, marks.frames.size)
        for (frame in marks.frames) {
            assertEquals("", frame.issue)
            assertEquals(4, frame.boxes.size)
            assertTrue(frame.boxes.count { it.height > .65f } == 2)
            assertTrue(frame.boxes.count { it.height < .35f } == 2)
        }
    }
}
