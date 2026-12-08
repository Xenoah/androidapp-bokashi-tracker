package jp.local.bokashi

import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SceneEvaluationTest {
    private data class Reference(val label: String, val box: Box)

    private data class Match(val truth: Int, val proposal: Int, val iou: Float)

    private fun coverage(a: Box, b: Box): Float {
        val area =
            max(0f, min(a.right, b.right) - max(a.left, b.left)) *
                max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
        return area / (a.width * a.height)
    }

    private fun measure(
        references: List<Reference>,
        proposals: List<Candidate>,
        face: Boolean,
    ): JSONObject {
        val pairs =
            references
                .flatMapIndexed { ti, ref ->
                    proposals.mapIndexed { pi, p -> Match(ti, pi, ref.box.overlap(p.box)) }
                }
                .sortedByDescending { it.iou }
        val chosen = mutableMapOf<Int, Int>()
        val used = mutableSetOf<Int>()
        for ((truth, proposal, iou) in pairs) {
            if (iou <= 0f) break
            if (truth !in chosen && used.add(proposal)) chosen[truth] = proposal
        }
        val subjects = JSONObject()
        var accepted = 0
        for ((i, ref) in references.withIndex()) {
            val candidate = chosen[i]?.let(proposals::get)
            val iou = candidate?.let { ref.box.overlap(it.box) } ?: 0f
            val cover = candidate?.let { coverage(ref.box, it.box) } ?: 0f
            val hit = if (face) cover >= .85f && iou >= .2f else iou >= .5f
            if (hit) accepted++
            subjects.put(
                ref.label,
                JSONObject().put("coverage", cover).put("iou", iou).put("hit", hit),
            )
        }
        return JSONObject()
            .put("references", references.size)
            .put("proposals", proposals.size)
            .put("hits", accepted)
            .put("unmatched_proposals", proposals.size - accepted)
            .put("subjects", subjects)
    }

    @Test
    fun recordProfileSeatedOccludedAndRearSubjectsWithTheBundledModels() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val truth =
            inst.context.assets.open("platform-reference.json").bufferedReader().use {
                JSONObject(it.readText())
            }
        val size = truth.getJSONArray("size")
        val subjects = truth.getJSONArray("subjects")
        fun refs(kind: String) = buildList {
            for (i in 0 until subjects.length()) {
                val subject = subjects.getJSONObject(i)
                val coords = subject.optJSONArray(kind) ?: continue
                add(
                    Reference(
                        subject.getString("label"),
                        Box(
                            coords.getInt(0) / size.getDouble(0).toFloat(),
                            coords.getInt(1) / size.getDouble(1).toFloat(),
                            coords.getInt(2) / size.getDouble(0).toFloat(),
                            coords.getInt(3) / size.getDouble(1).toFloat(),
                        ),
                    )
                )
            }
        }
        val faces = refs("face")
        val people = refs("person")
        val input = File(ctx.cacheDir, "platform-holdout.jpg")
        val report = JSONObject()
        try {
            inst.context.assets.open(input.name).use { src ->
                input.outputStream().use { src.copyTo(it) }
            }
            val image = Pictures.checkedDecode(ctx, Uri.fromFile(input), true, null).first
            try {
                val detector = Detectors.get(ctx)
                for (detail in listOf(false, true)) {
                    val start = SystemClock.elapsedRealtime()
                    val found = detector.detect(image, true, true, detail)
                    val elapsed = SystemClock.elapsedRealtime() - start
                    val a = measure(faces, found.filter { it.kind == "face" }, true)
                    val b = measure(people, found.filter { it.kind == "person" }, false)
                    report.put(
                        if (detail) "detail" else "standard",
                        JSONObject()
                            .put("elapsed_ms", elapsed)
                            .put("input_width", image.width)
                            .put("input_height", image.height)
                            .put("face", a)
                            .put("person", b),
                    )
                }
            } finally {
                image.recycle()
            }
            val detail = report.getJSONObject("detail")
            assertTrue(
                report.toString(),
                detail
                    .getJSONObject("face")
                    .getJSONObject("subjects")
                    .getJSONObject("front")
                    .getBoolean("hit"),
            )
            assertTrue(report.toString(), detail.getJSONObject("person").getInt("hits") >= 3)
        } finally {
            input.delete()
            TestEvidence.write(ctx, "platform-evaluation.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
        }
    }

    @Test
    fun trackedHandbagIsReviewedDuringOcclusionAndResumesAtTheNextCorrection() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val truth =
            inst.context.assets.open("platform-bag-reference.json").bufferedReader().use {
                JSONArray(it.readText())
            }
        val input = File(ctx.cacheDir, "platform-bag.mp4")
        val report = JSONObject()
        try {
            inst.context.assets.open(input.name).use { src ->
                input.outputStream().use { src.copyTo(it) }
            }
            val uri = Uri.fromFile(input)
            val clip = Clips.inspect(ctx, uri)
            fun actualBox(i: Int): Box {
                val r = truth.getJSONObject(i).getJSONArray("box")
                return Box(
                    r.getInt(0).toFloat() / clip.width,
                    r.getInt(1).toFloat() / clip.height,
                    r.getInt(2).toFloat() / clip.width,
                    r.getInt(3).toFloat() / clip.height,
                )
            }
            val anchors = listOf(0, 8).associateWith { Anchor(listOf(actualBox(it)), false) }
            val start = SystemClock.elapsedRealtime()
            val plan =
                MovieCodec.analyze(ctx, uri, clip, anchors, false, false, {}, { _, _ -> }, true)
            assertEquals(12, plan.frames.size)
            val iou = JSONArray()
            val masks = JSONArray()
            val lost = JSONArray()
            for ((i, mark) in plan.frames.withIndex()) {
                iou.put(mark.boxes.maxOfOrNull { it.overlap(actualBox(i)) } ?: 0f)
                val mask = mark.boxes.firstOrNull()
                masks.put(
                    if (mark.issue.isNotEmpty() || mask == null) JSONObject.NULL
                    else JSONArray(listOf(mask.left, mask.top, mask.right, mask.bottom))
                )
                if (mark.issue.isNotEmpty()) lost.put(i)
            }
            report
                .put("tracking_ms", SystemClock.elapsedRealtime() - start)
                .put("manual_keyframes", JSONArray(listOf(0, 8)))
                .put("physical_occlusion", JSONArray(listOf(5, 6)))
                .put("iou_by_frame", iou)
                .put("mask_by_frame", masks)
                .put("frames_for_review", lost)
            assertEquals(report.toString(), listOf(5, 6, 7), plan.gaps)
            for (i in listOf(0, 1, 2, 3, 4, 8, 9, 10, 11)) assertTrue(
                report.toString(),
                iou.getDouble(i) >= .50,
            )
            val output = MovieCodec.export(ctx, uri, clip, plan, 8, true, {}, {}, { _, _ -> })
            try {
                assertArrayEquals(clip.times, Clips.inspect(ctx, output).times)
                TestEvidence.write(ctx, "platform-bag-export.mp4", "video/mp4") { stream ->
                    ctx.contentResolver.openInputStream(output)!!.use { it.copyTo(stream) }
                }
            } finally {
                ctx.contentResolver.delete(output, null, null)
            }
        } finally {
            input.delete()
            TestEvidence.write(ctx, "platform-tracking.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
        }
    }
}
