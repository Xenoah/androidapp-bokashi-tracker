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
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class BakedReviewTest {
    @Test
    fun reviewedMosaicBlocksMatchTheFileSavedFromTheSamePlan() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val file = File(ctx.cacheDir, "review-baked-camera.mp4")
        val uri = Uri.fromFile(file)
        var editor: VideoActivity? = null
        var review: ReviewActivity? = null
        var saved: Uri? = null
        try {
            ctx.assets.open("sample/camera.mp4").use { input ->
                file.outputStream().use(input::copyTo)
            }
            val info = Clips.inspect(ctx, uri)
            assertEquals(36, info.times.size)
            val area = Box(.12f, .25f, .93f, .84f)
            val nested = Box(.30f, .31f, .64f, .73f)
            val anchor = Anchor(listOf(area, nested), false)
            val store = VideoStore(ctx)
            val project =
                store
                    .create(uri, true)
                    .copy(anchors = info.times.indices.associateWith { anchor }, strength = 7)
            store.save(project)
            val plan =
                MovieCodec.analyze(
                    ctx,
                    uri,
                    info,
                    project.anchors,
                    false,
                    false,
                    {},
                    { _, _ -> },
                    false,
                )
            store.writePlan(project, plan)
            store.state(JobState("ready", "解析完了", 100))
            saved =
                MovieCodec.export(
                    ctx,
                    uri,
                    info,
                    plan,
                    project.strength,
                    false,
                    {},
                    {},
                    { _, _ -> },
                )
            val output = requireNotNull(saved)
            editor =
                inst.startActivitySync(
                    Intent(ctx, VideoActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                ) as VideoActivity
            device.pressEditorLabel(inst, "連続プレビューで確認")
            assertTrue(device.wait(Until.hasObject(By.textContains("36 / 36 コマ")), 180_000))
            inst.runOnMainSync {
                review =
                    ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<ReviewActivity>()
                        .single()
            }
            val visible = displayedReviewBitmap(requireNotNull(review))
            val encoded =
                Clips.preview(
                    ctx,
                    output,
                    Clips.inspect(ctx, output).copy(needsExactPreview = true),
                    35,
                )
            try {
                assertEquals(encoded.width, visible.width)
                assertEquals(encoded.height, visible.height)
                val rect = Pictures.pixels(area, visible.width, visible.height)
                var sum = 0L
                var samples = 0
                for (y in rect.top + 2 until rect.bottom - 2) for (x in
                    rect.left + 2 until rect.right - 2) {
                    sum +=
                        abs(
                            Color.green(visible.getPixel(x, y)) -
                                Color.green(encoded.getPixel(x, y))
                        )
                    samples++
                }
                val mae = sum.toDouble() / samples
                val report =
                    JSONObject()
                        .put("frame", 35)
                        .put("samples", samples)
                        .put("masked_green_mae", mae)
                        .put(
                            "mask",
                            org.json.JSONArray(listOf(area.left, area.top, area.right, area.bottom)),
                        )
                TestEvidence.write(ctx, "baked-review.json", "application/json") {
                    it.write(report.toString(2).toByteArray())
                }
                TestEvidence.write(ctx, "baked-review-frame.png", "image/png") {
                    check(visible.compress(Bitmap.CompressFormat.PNG, 100, it))
                }
                TestEvidence.write(ctx, "baked-review-export.mp4", "video/mp4") { stream ->
                    requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                        it.copyTo(stream)
                    }
                }
                TestEvidence.write(ctx, "review-baked.png", "image/png") { stream ->
                    val screen = requireNotNull(inst.uiAutomation.takeScreenshot())
                    try {
                        check(screen.compress(Bitmap.CompressFormat.PNG, 100, stream))
                    } finally {
                        screen.recycle()
                    }
                }
                assertTrue(report.toString(), mae <= 3.0)
            } finally {
                encoded.recycle()
                visible.recycle()
            }
        } finally {
            inst.runOnMainSync {
                review?.finish()
                editor?.finish()
            }
            saved?.let { ctx.contentResolver.delete(it, null, null) }
            file.delete()
        }
    }
}
