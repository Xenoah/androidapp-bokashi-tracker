package jp.local.bokashi

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class InitialFacesTest {
    @Test
    fun aFaceFirstRecognizedLateRequiresReviewOfEarlierFrames() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val file = File(ctx.cacheDir, "initial-faces.mp4")
        val saved = mutableListOf<Uri>()
        try {
            inst.context.assets.open(file.name).use { input ->
                file.outputStream().use(input::copyTo)
            }
            val source = Uri.fromFile(file)
            val info = Clips.inspect(ctx, source)
            val plan =
                MovieCodec.analyze(ctx, source, info, emptyMap(), true, false, {}, { _, _ -> })
            fun export(cover: Boolean, name: String): Uri {
                val output =
                    MovieCodec.export(ctx, source, info, plan, 9, cover, {}, {}, { _, _ -> })
                saved += output
                TestEvidence.write(ctx, name, "video/mp4") { stream ->
                    requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                        it.copyTo(stream)
                    }
                }
                return output
            }
            val denial =
                runCatching { export(false, "initial-faces-unreviewed.mp4") }.exceptionOrNull()
            val covered = export(true, "initial-faces-covered.mp4")
            val rows =
                plan.frames.map { f ->
                    JSONObject()
                        .put("pts_us", f.pts)
                        .put("issue", f.issue)
                        .put(
                            "boxes",
                            JSONArray(f.boxes.map { listOf(it.left, it.top, it.right, it.bottom) }),
                        )
                }
            val report =
                JSONObject()
                    .put("frames", JSONArray(rows))
                    .put("gaps", JSONArray(plan.gaps))
                    .put("unchecked_export_blocked", denial?.message?.contains("要確認") == true)
            TestEvidence.write(ctx, "initial-faces.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
            assertArrayEquals(info.times, Clips.inspect(ctx, covered).times)
            assertEquals(listOf(1, 1, 1, 2, 2, 2), plan.frames.map { it.boxes.size })
            assertEquals(listOf(0, 1, 2), plan.gaps)
            assertTrue(report.toString(), report.getBoolean("unchecked_export_blocked"))
        } finally {
            saved.forEach { ctx.contentResolver.delete(it, null, null) }
            file.delete()
        }
    }
}
