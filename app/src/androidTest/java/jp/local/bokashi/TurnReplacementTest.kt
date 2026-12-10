package jp.local.bokashi

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class TurnReplacementTest {
    @Test
    fun replacementWithDifferentClothingCannotInheritTheHeadMask() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val source = File.createTempFile("turn-control-", ".mp4", ctx.cacheDir)
        try {
            inst.context.assets.open("turn-replacement.mp4").use { input ->
                source.outputStream().use(input::copyTo)
            }
            val uri = Uri.fromFile(source)
            val clip = Clips.inspect(ctx, uri)
            val plan =
                MovieCodec.analyze(
                    ctx,
                    uri,
                    clip,
                    emptyMap(),
                    true,
                    false,
                    {},
                    { _, _ -> },
                    turnHeads = true,
                )
            TestEvidence.write(ctx, "turn-replacement.json", "application/json") { out ->
                out.write(
                    JSONObject()
                        .put("review", JSONArray(plan.gaps))
                        .put("head_masks", JSONArray(plan.frames.map { it.boxes.size }))
                        .toString(2)
                        .toByteArray()
                )
            }
            for (i in 2..8) {
                assertTrue("unresolved $i", i in plan.gaps)
                assertTrue("no transfer $i", plan.frames[i].boxes.isEmpty())
            }
            val denied = runCatching {
                MovieCodec.export(ctx, uri, clip, plan, 6, false, {}, {}, { _, _ -> })
            }
            assertTrue(denied.exceptionOrNull()?.message?.contains("要確認") == true)
        } finally {
            source.delete()
        }
    }
}
