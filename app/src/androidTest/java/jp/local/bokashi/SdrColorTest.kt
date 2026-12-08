package jp.local.bokashi

import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import kotlin.math.abs
import kotlin.math.max
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SdrColorTest {
    @Test
    fun exactDecoderAndSavedVideoMatchAnIndependentSdrChart() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val refs =
            inst.context.assets.open("color-charts.json").bufferedReader().use {
                JSONObject(it.readText())
            }
        val results = JSONObject()
        var worst = 0
        for (name in refs.keys().asSequence().sorted()) {
            val file = File(ctx.cacheDir, name)
            var saved: Uri? = null
            try {
                inst.context.assets.open(name).use { input ->
                    file.outputStream().use(input::copyTo)
                }
                val uri = Uri.fromFile(file)
                val info = Clips.inspect(ctx, uri)
                val anchor = Anchor(listOf(Box(.38f, .32f, .62f, .68f)), false)
                val plan =
                    MovieCodec.analyze(
                        ctx,
                        uri,
                        info,
                        mapOf(0 to anchor, 1 to anchor, 2 to anchor),
                        false,
                        false,
                        {},
                        { _, _ -> },
                        false,
                    )
                saved = MovieCodec.export(ctx, uri, info, plan, 8, false, {}, {}, { _, _ -> })
                val output = requireNotNull(saved)
                val samples = refs.getJSONObject(name).getJSONArray("samples")
                val record = JSONObject()
                for ((label, item) in
                    listOf("original_preview" to uri, "saved_preview" to output)) {
                    val frame =
                        Clips.preview(
                            ctx,
                            item,
                            Clips.inspect(ctx, item).copy(needsExactPreview = true),
                            1,
                        )
                    val colors = JSONArray()
                    var error = 0
                    try {
                        for (i in 0 until samples.length()) {
                            val sample = samples.getJSONObject(i)
                            val expected = sample.getJSONArray("rgb")
                            val p = frame.getPixel(sample.getInt("x"), sample.getInt("y"))
                            val actual = listOf(Color.red(p), Color.green(p), Color.blue(p))
                            colors.put(JSONArray(actual))
                            for (c in actual.indices) error =
                                max(error, abs(actual[c] - expected.getInt(c)))
                        }
                    } finally {
                        frame.recycle()
                    }
                    record.put(
                        label,
                        JSONObject().put("rgb", colors).put("max_channel_error", error),
                    )
                    worst = max(worst, error)
                }
                results.put(name, record)
                TestEvidence.write(ctx, name.removeSuffix(".mp4") + "-export.mp4", "video/mp4") {
                    stream ->
                    requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                        it.copyTo(stream)
                    }
                }
            } finally {
                saved?.let { ctx.contentResolver.delete(it, null, null) }
                file.delete()
            }
        }
        TestEvidence.write(ctx, "sdr-charts.json", "application/json") {
            it.write(results.toString(2).toByteArray())
        }
        assertTrue("Maximum channel error $worst: $results", worst <= 9)
    }
}
