package jp.local.bokashi

import android.net.Uri
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class MultipleTracksTest {
    @Test
    fun independentAiTemplatesKeepTheCameraWhenTheBookLeaves() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val file = File(ctx.cacheDir, "two-objects.mp4")
        inst.context.assets.open(file.name).use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        try {
            val uri = Uri.fromFile(file)
            val clip = Clips.inspect(ctx, uri)
            fun camera(i: Int) =
                Box((30 + 6 * i) / 384f, 42 / 256f, (115 + 6 * i) / 384f, 102 / 256f)
            fun book(i: Int) =
                Box((251 - 4 * i) / 384f, 132 / 256f, (313 - 4 * i) / 384f, 212 / 256f)
            val plan =
                MovieCodec.analyze(
                    ctx,
                    uri,
                    clip,
                    mapOf(0 to Anchor(listOf(camera(0), book(0)), false)),
                    false,
                    false,
                    {},
                    { _, _ -> },
                    true,
                )
            assertEquals(8, plan.frames.size)
            val overlaps = mutableListOf<Float>()
            for ((i, frame) in plan.frames.withIndex()) {
                assertEquals(if (i < 6) 2 else 1, frame.boxes.size)
                assertEquals(i >= 6, frame.issue.isNotEmpty())
                overlaps += frame.boxes.maxOf { it.overlap(camera(i)) }
                if (i < 6) overlaps += frame.boxes.maxOf { it.overlap(book(i)) }
            }
            assertTrue("independent templates IoUs: $overlaps", overlaps.all { it > .68f })
            Log.i(
                "BokashiTest",
                "two arbitrary objects, minimum IoU=${overlaps.min()}, review=${plan.ranges}",
            )
        } finally {
            file.delete()
        }
    }
}
