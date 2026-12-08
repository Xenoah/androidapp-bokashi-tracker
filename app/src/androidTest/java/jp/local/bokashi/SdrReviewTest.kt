package jp.local.bokashi

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class SdrReviewTest {
    @Test
    fun mirroredFullRangePatchesMatchTheDisplayedReviewFromTheEditor() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val name = "chart-709-full.mp4"
        val bytes = inst.context.assets.open(name).use { it.readBytes() }
        // This generated one-track MP4 has a version-zero tkhd. Apply a horizontal reflection.
        val tkhd = bytes.toString(Charsets.ISO_8859_1).indexOf("tkhd")
        check(tkhd > 0 && bytes[tkhd + 4] == 0.toByte())
        ByteBuffer.wrap(bytes).apply {
            position(tkhd + 44)
            for (entry in listOf(-1, 0, 0, 0, 1, 0, 192, 0)) putInt(entry shl 16)
            putInt(1 shl 30)
        }
        val file = File(ctx.cacheDir, "mirrored-sdr-test.mp4")
        file.writeBytes(bytes)
        val uri = Uri.fromFile(file)
        val clip = Clips.inspect(ctx, uri)
        assertTrue(clip.mirrorInput && clip.needsExactPreview)
        val store = VideoStore(ctx)
        val anchor = Anchor(listOf(Box(.38f, .32f, .62f, .68f)), false)
        val project =
            store.create(uri, true).copy(anchors = clip.times.indices.associateWith { anchor })
        store.save(project)
        val plan =
            MovieCodec.analyze(
                ctx,
                uri,
                clip,
                project.anchors,
                false,
                false,
                {},
                { _, _ -> },
                false,
            )
        store.writePlan(project, plan)
        store.state(JobState("ready", "解析完了", 100))
        val editor =
            inst.startActivitySync(
                Intent(ctx, VideoActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        var review: ReviewActivity? = null
        try {
            device.pressEditorLabel(inst, "連続プレビューで確認")
            assertTrue(device.wait(Until.hasObject(By.textContains("3 / 3 コマ")), 90_000))
            inst.runOnMainSync {
                review =
                    ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<ReviewActivity>()
                        .single()
            }
            val image = displayedReviewBitmap(requireNotNull(review))
            val samples =
                inst.context.assets.open("color-charts.json").bufferedReader().use {
                    JSONObject(it.readText()).getJSONObject(name).getJSONArray("samples")
                }
            var worst = 0
            try {
                assertEquals(192, image.width)
                assertEquals(96, image.height)
                for (i in 0 until samples.length()) {
                    val sample = samples.getJSONObject(i)
                    val rgb = sample.getJSONArray("rgb")
                    val pixel =
                        image.getPixel(image.width - 1 - sample.getInt("x"), sample.getInt("y"))
                    worst =
                        maxOf(
                            worst,
                            abs(Color.red(pixel) - rgb.getInt(0)),
                            abs(Color.green(pixel) - rgb.getInt(1)),
                            abs(Color.blue(pixel) - rgb.getInt(2)),
                        )
                }
            } finally {
                image.recycle()
            }
            val result =
                JSONObject()
                    .put("matrix", "BT.709")
                    .put("range", "full")
                    .put("mirrored", true)
                    .put("patches", samples.length())
                    .put("max_channel_error", worst)
            TestEvidence.write(ctx, "sdr-review.json", "application/json") {
                it.write(result.toString(2).toByteArray())
            }
            TestEvidence.write(ctx, "review-sdr.png", "image/png") { out ->
                val screen = requireNotNull(inst.uiAutomation.takeScreenshot())
                try {
                    check(screen.compress(Bitmap.CompressFormat.PNG, 100, out))
                } finally {
                    screen.recycle()
                }
            }
            assertTrue(result.toString(), worst <= 9)
        } finally {
            inst.runOnMainSync {
                review?.finish()
                editor.finish()
            }
            file.delete()
        }
    }
}
