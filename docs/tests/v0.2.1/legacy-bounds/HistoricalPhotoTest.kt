package jp.local.bokashi

import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Test

class HistoricalPhotoTest {
    @Test fun exportTheSameAnnotatedPlatformPhotoThroughLegacyPictureOperations() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val input = File(ctx.cacheDir, "platform-holdout.jpg")
        inst.context.assets.open(input.name).use { src -> input.outputStream().use(src::copyTo) }
        val reference = JSONObject(inst.context.assets.open("platform-reference.json")
            .bufferedReader().use { it.readText() })
        val subjects = reference.getJSONArray("subjects")
        val preview = Pictures.decode(ctx, Uri.fromFile(input), true)
        val original = Pictures.decode(ctx, Uri.fromFile(input), false)
        val report = JSONObject()
        try {
            for (kind in listOf("face", "person")) {
                val boxes = Detectors.get(ctx).detect(preview, kind == "face", kind == "person").map { it.box }
                val rendered = Pictures.render(original, boxes, 9)
                val output = try { Pictures.saveImage(ctx,rendered) } finally { rendered.recycle() }
                try {
                    TestEvidence.write(ctx,"profile-$kind.png","image/png") { dst ->
                        requireNotNull(ctx.contentResolver.openInputStream(output)).use { it.copyTo(dst) }
                    }
                } finally { ctx.contentResolver.delete(output,null,null) }
                val rows=JSONArray()
                for(i in 0 until subjects.length()) {
                    val subject=subjects.getJSONObject(i)
                    val rect=subject.optJSONArray(kind) ?: continue
                    val target=Box(rect.getInt(0)/1536f,rect.getInt(1)/1024f,rect.getInt(2)/1536f,rect.getInt(3)/1024f)
                    val best=boxes.maxBy { it.overlap(target) }
                    rows.put(JSONObject().put("subject",subject.getString("label"))
                        .put("reference",rect).put("mask",JSONArray(listOf(best.left,best.top,best.right,best.bottom))))
                }
                report.put(kind,rows)
            }
            TestEvidence.write(ctx,"profile-photo.json","application/json") {
                it.write(report.toString(2).toByteArray())
            }
        } finally { preview.recycle();original.recycle();input.delete() }
    }
}
