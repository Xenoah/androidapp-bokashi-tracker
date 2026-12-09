package jp.local.bokashi

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class EdgeReentryTest {
    @Test
    fun leavingTheFrameDoesNotApproveALookalikeWhenTheTargetComesBack() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val input = File(ctx.cacheDir, "test-edge-reentry.mp4")
        val positions =
            inst.context.assets.open("edge-reentry.json").bufferedReader().use {
                JSONArray(it.readText())
            }
        fun box(frame: Int): Box {
            val xy = positions.getJSONArray(frame)
            val x = xy.getInt(0)
            val y = xy.getInt(1)
            return Box(x / 320f, y / 192f, (x + 64) / 320f, (y + 46) / 192f)
        }
        try {
            inst.context.assets.open("edge-reentry.mp4").use { source ->
                input.outputStream().use(source::copyTo)
            }
            val uri = Uri.fromFile(input)
            val clip = Clips.inspect(ctx, uri)
            assertEquals(37, clip.times.size)
            val report = JSONObject()
            val modes =
                if (InstrumentationRegistry.getArguments().getString("classicAtStart") == "true")
                    listOf(false)
                else listOf(false, true)
            for (smart in modes) {
                val name = if (smart) "ai" else "classic"
                val anchors =
                    mapOf(0 to Anchor(listOf(box(0)), false), 28 to Anchor(listOf(box(28)), false))
                val plan =
                    MovieCodec.analyze(
                        ctx,
                        uri,
                        clip,
                        anchors,
                        false,
                        false,
                        {},
                        { _, _ -> },
                        smart,
                    )
                val rows = JSONArray()
                for ((i, mark) in plan.frames.withIndex()) {
                    rows.put(
                        JSONObject()
                            .put("frame", i)
                            .put("issue", mark.issue)
                            .put(
                                "boxes",
                                JSONArray(
                                    mark.boxes.map { listOf(it.left, it.top, it.right, it.bottom) }
                                ),
                            )
                    )
                }
                report.put(name, rows)
                val output = MovieCodec.export(ctx, uri, clip, plan, 10, true, {}, {}, { _, _ -> })
                try {
                    TestEvidence.write(ctx, "reentry-$name.mp4", "video/mp4") { sink ->
                        requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                            it.copyTo(sink)
                        }
                    }
                } finally {
                    ctx.contentResolver.delete(output, null, null)
                }
            }
            TestEvidence.write(ctx, "reentry.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
            for (name in report.keys()) {
                val rows = report.getJSONArray(name)
                for (i in 16..27) assertTrue(
                    "lost $name frame $i",
                    rows.getJSONObject(i).getString("issue").isNotEmpty(),
                )
                assertEquals("new anchor", "", rows.getJSONObject(28).getString("issue"))
                for (i in 28..36) {
                    val row = rows.getJSONObject(i)
                    assertTrue(
                        "reanchored $name $i",
                        row.getJSONArray("boxes").length() > 0 ||
                            row.getString("issue").isNotEmpty(),
                    )
                }
            }
        } finally {
            input.delete()
        }
    }
}
