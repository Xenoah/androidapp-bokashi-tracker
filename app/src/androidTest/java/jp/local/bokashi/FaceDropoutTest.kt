package jp.local.bokashi

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class FaceDropoutTest {
    @Test
    fun aSecondVisibleFaceDoesNotClearTheReviewForAnOccludedFace() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val input = File(ctx.cacheDir, "six-frame-face-dropout.mp4")
        var saved: Uri? = null
        try {
            inst.context.assets.open("face-dropout.mp4").use { src ->
                input.outputStream().use(src::copyTo)
            }
            val uri = Uri.fromFile(input)
            val info = Clips.inspect(ctx, uri)
            val plan = MovieCodec.analyze(ctx, uri, info, emptyMap(), true, false, {}, { _, _ -> })
            val rows = JSONArray()
            val report = JSONObject().put("frames", rows)
            for ((i, frame) in plan.frames.withIndex()) {
                val left = frame.boxes.any { it.contains(.253f, .175f) }
                val right = frame.boxes.any { it.contains(.74f, .15f) }
                rows.put(
                    JSONObject()
                        .put("frame", i)
                        .put("left_face", left)
                        .put("right_face", right)
                        .put("issue", frame.issue)
                        .put(
                            "boxes",
                            JSONArray(
                                frame.boxes.map { listOf(it.left, it.top, it.right, it.bottom) }
                            ),
                        )
                )
            }
            TestEvidence.write(ctx, "face-dropout.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
            assertEquals(6, plan.frames.size)
            assertEquals(listOf(2, 3), plan.gaps)
            for (i in plan.frames.indices) {
                val row = rows.getJSONObject(i)
                assertTrue(row.toString(), row.getBoolean("right_face"))
                assertEquals(i !in 2..3, row.getBoolean("left_face"))
                if (i in 2..3) assertTrue(plan.frames[i].issue.contains("途切れ"))
            }
            val denial =
                runCatching {
                        MovieCodec.export(ctx, uri, info, plan, 9, false, {}, {}, { _, _ -> })
                    }
                    .exceptionOrNull()
            assertTrue(denial?.message?.contains("要確認") == true)
            val output = MovieCodec.export(ctx, uri, info, plan, 9, true, {}, {}, { _, _ -> })
            saved = output
            assertArrayEquals(info.times, Clips.inspect(ctx, output).times)
            TestEvidence.write(ctx, "face-dropout-export.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                    it.copyTo(stream)
                }
            }
        } finally {
            saved?.let { ctx.contentResolver.delete(it, null, null) }
            input.delete()
        }
    }
}
