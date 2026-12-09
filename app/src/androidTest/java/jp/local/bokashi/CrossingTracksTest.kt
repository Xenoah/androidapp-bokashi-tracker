package jp.local.bokashi

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class CrossingTracksTest {
    @Test
    fun lookalikeCrossingAndManualReanchorKeepTheSelectedCameraCovered() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val input = File(ctx.cacheDir, "generated-crossing-cameras.mp4")
        fun target(i: Int) =
            Box((32 + 9 * i) / 320f, (66 + i) / 192f, (96 + 9 * i) / 320f, (112 + i) / 192f)
        val uri = Uri.fromFile(input)
        try {
            inst.context.assets.open("crossing-cameras.mp4").use { src ->
                input.outputStream().use(src::copyTo)
            }
            val clip = Clips.inspect(ctx, uri)
            assertEquals(21, clip.times.size)
            val report = JSONObject()
            fun measure(name: String, anchors: Map<Int, Anchor>, smart: Boolean): List<Int> {
                val plan = MovieCodec.analyze(ctx, uri, clip, anchors, false, false, {}, { _, _ -> }, smart)
                val unsafe = mutableListOf<Int>()
                val frames = JSONArray()
                for ((i, mark) in plan.frames.withIndex()) {
                    val correct = target(i)
                    val box = mark.boxes.singleOrNull()
                    val overlap = box?.overlap(correct) ?: 0f
                    val coversCenter = box?.contains((correct.left + correct.right) / 2,
                        (correct.top + correct.bottom) / 2) ?: false
                    val needsReview = mark.issue.isNotEmpty()
                    if (!needsReview && (!coversCenter || overlap < .45f)) unsafe.add(i)
                    frames.put(JSONObject().put("frame", i).put("iou", overlap.toDouble())
                        .put("contains_target_center", coversCenter).put("review", needsReview)
                        .put("boxes", JSONArray(mark.boxes.map { listOf(it.left, it.top, it.right, it.bottom) })))
                }
                report.put(name, JSONObject().put("frames", frames).put("unsafe", JSONArray(unsafe)))
                val saved = MovieCodec.export(ctx, uri, clip, plan, 10, true, {}, {}, { _, _ -> })
                try {
                    TestEvidence.write(ctx, "crossing-$name.mp4", "video/mp4") { stream ->
                        requireNotNull(ctx.contentResolver.openInputStream(saved)).use { it.copyTo(stream) }
                    }
                    assertArrayEquals(clip.times, Clips.inspect(ctx, saved).times)
                } finally {
                    ctx.contentResolver.delete(saved, null, null)
                }
                return unsafe
            }
            val first = mapOf(0 to Anchor(listOf(target(0)), false))
            val corrected = first + (14 to Anchor(listOf(target(14)), false))
            val unsafe = measure("smart", first, true) + measure("light", first, false) +
                measure("corrected", corrected, true)
            TestEvidence.write(ctx, "crossing.json", "application/json") { stream ->
                stream.write(report.toString(2).toByteArray())
            }
            assertTrue("Unreviewed target mismatches: $unsafe", unsafe.isEmpty())
            val after = report.getJSONObject("corrected").getJSONArray("frames")
            for (i in 14 until after.length()) {
                val frame = after.getJSONObject(i)
                assertFalse(frame.toString(), frame.getBoolean("review"))
                assertTrue(frame.toString(), frame.getDouble("iou") > .65)
            }
        } finally {
            input.delete()
        }
    }
}
