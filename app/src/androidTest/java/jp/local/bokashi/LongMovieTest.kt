package jp.local.bokashi

import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LongMovieTest {
    @Test
    fun followAReversingSubjectThroughOneMinuteOfVariableRateVideo() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val source = File(ctx.cacheDir, "long-test-camera.mp4")
        var saved: Uri? = null
        try {
            inst.context.assets.open("long-camera.mp4").use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            val uri = Uri.fromFile(source)
            val info = Clips.inspect(ctx, uri)
            assertEquals(720, info.times.size)
            val start = SystemClock.elapsedRealtime()
            val initial = Anchor(listOf(Box(.089f, .334f, .35f, .606f)), false)
            val plan =
                MovieCodec.analyze(
                    ctx,
                    uri,
                    info,
                    mapOf(0 to initial),
                    false,
                    false,
                    {},
                    { _, _ -> },
                    smart = false,
                )
            val analysisMs = SystemClock.elapsedRealtime() - start
            val boxes = JSONArray()
            var minIou = 1f
            for ((i, mark) in plan.frames.withIndex()) {
                val f = min(i % 70, 70 - i % 70)
                val x = 45 + 6 * f
                val y = 115 + (7 * sin(f * Math.PI / 18)).roundToInt()
                val target = Box(x / 480f, (y - 8) / 320f, (x + 120) / 480f, (y + 76) / 320f)
                val found = mark.boxes.singleOrNull()
                if (found == null || mark.issue.isNotEmpty()) boxes.put(JSONObject.NULL)
                else {
                    minIou = min(minIou, found.overlap(target))
                    boxes.put(JSONArray(listOf(found.left, found.top, found.right, found.bottom)))
                }
            }
            val report =
                JSONObject()
                    .put("frames", plan.frames.size)
                    .put("initial_anchors", 1)
                    .put("smart_tracking", false)
                    .put("analysis_ms", analysisMs)
                    .put("review_frame_count", plan.gaps.size)
                    .put("minimum_iou", minIou)
                    .put("mask_by_frame", boxes)
            TestEvidence.write(ctx, "long-track.json", "application/json") {
                it.write(report.toString().toByteArray())
            }
            assertTrue("Unresolved frames: ${plan.gaps.take(20)}", plan.gaps.isEmpty())
            assertTrue("minimum IoU $minIou", minIou > .65f)
            val exportStart = SystemClock.elapsedRealtime()
            val uriOut = MovieCodec.export(ctx, uri, info, plan, 7, false, {}, {}, { _, _ -> })
            saved = uriOut
            val out = Clips.inspect(ctx, uriOut)
            assertTrue(
                info.times.size == out.times.size &&
                    info.times.indices.all { abs(info.times[it] - out.times[it]) < 1000 }
            )
            val stats =
                JSONObject()
                    .put("source_duration_us", info.durationUs)
                    .put("export_duration_us", out.durationUs)
                    .put("export_ms", SystemClock.elapsedRealtime() - exportStart)
            TestEvidence.write(ctx, "long-export.json", "application/json") {
                it.write(stats.toString(2).toByteArray())
            }
            TestEvidence.write(ctx, "long-export.mp4", "video/mp4") { output ->
                requireNotNull(ctx.contentResolver.openInputStream(uriOut)).use {
                    it.copyTo(output)
                }
            }
        } finally {
            saved?.let { ctx.contentResolver.delete(it, null, null) }
            source.delete()
        }
    }
}
