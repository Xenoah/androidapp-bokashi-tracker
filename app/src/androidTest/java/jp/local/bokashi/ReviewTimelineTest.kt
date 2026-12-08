package jp.local.bokashi

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.drawable.BitmapDrawable
import android.net.Uri
import android.view.View
import android.widget.ImageView
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import kotlin.math.abs
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

internal fun displayedReviewBitmap(activity: Activity): Bitmap {
    val inst = InstrumentationRegistry.getInstrumentation()
    var displayed: Bitmap? = null
    inst.runOnMainSync {
        val views = ArrayList<View>()
        activity.window.decorView.findViewsWithText(
            views,
            "追跡結果の連続プレビュー",
            View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION,
        )
        val image = views.filterIsInstance<ImageView>().single()
        displayed = (image.drawable as BitmapDrawable).bitmap.copy(Bitmap.Config.ARGB_8888, false)
    }
    return requireNotNull(displayed)
}

class ReviewTimelineTest {
    @Test
    fun fullHdMovieOpensInTheEditorWhenAndroidCannotMakeAThumbnail() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val source = File(ctx.cacheDir, "hd-editor-frame.mp4")
        var activity: Activity? = null
        try {
            inst.context.assets.open("camera-1080.mp4").use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            val store = VideoStore(ctx)
            store.create(Uri.fromFile(source), true)
            activity =
                inst.startActivitySync(
                    Intent(ctx, VideoActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            val title = By.text(java.util.regex.Pattern.compile("追跡する場所を選ぶ|処理できませんでした"))
            assertTrue(device.wait(Until.hasObject(title), 120_000))
            val actualTitle = device.findObject(title).text
            TestEvidence.write(ctx, "hd-editor-state.txt", "text/plain") { out ->
                device.dumpWindowHierarchy(out)
            }
            assertEquals("追跡する場所を選ぶ", actualTitle)
            inst.runOnMainSync {
                val views = ArrayList<View>()
                activity.window.decorView.findViewsWithText(
                    views,
                    "動画のモザイク範囲",
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION,
                )
                val frame = requireNotNull(views.filterIsInstance<MaskCanvas>().single().source)
                assertEquals(16.0 / 9, frame.width.toDouble() / frame.height, .01)
                val colors = mutableSetOf<Int>()
                for (y in 0 until frame.height step 8) for (x in
                    0 until frame.width step 8) colors += frame.getPixel(x, y)
                assertTrue("Full-HD preview is blank", colors.size > 32)
            }
        } finally {
            activity?.let { inst.runOnMainSync { it.finish() } }
            source.delete()
        }
    }

    @Test
    fun displayedContinuousReviewUsesTheVisibleFrameOfATrimmedMovie() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val cut = File(ctx.cacheDir, "review-trimmed-fixture.mp4")
        val raw = File(ctx.cacheDir, "review-full-fixture.mp4")
        var activity: Activity? = null
        try {
            inst.context.assets.open("trimmed-timeline.mp4").use { source ->
                cut.outputStream().use { source.copyTo(it) }
            }
            ctx.assets.open("sample/camera.mp4").use { source ->
                raw.outputStream().use { source.copyTo(it) }
            }
            val clip = Clips.inspect(ctx, Uri.fromFile(cut))
            assertEquals(12, clip.times.size)
            val mask = Box(.40f, .33f, .64f, .61f)
            val store = VideoStore(ctx)
            val project = store.create(Uri.fromFile(cut), true)
            // Known reviewed masks isolate frame selection from detector or tracker variation.
            store.writePlan(
                project,
                Plan(clip.times.map { FrameMark(it, listOf(mask)) }, "0".repeat(64)),
            )
            store.state(JobState("ready", "解析完了", 100))
            activity =
                inst.startActivitySync(
                    Intent(ctx, ReviewActivity::class.java)
                        .putExtra("index", 11)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            assertTrue(device.wait(Until.hasObject(By.textContains("12 / 12 コマ")), 120_000))
            val actual = displayedReviewBitmap(activity)
            try {
                val original = Clips.inspect(ctx, Uri.fromFile(raw))
                fun errorAgainst(physicalFrame: Int): Double {
                    val expected = Clips.preview(ctx, Uri.fromFile(raw), original, physicalFrame)
                    try {
                        assertEquals(expected.width, actual.width)
                        assertEquals(expected.height, actual.height)
                        var error = 0L
                        var n = 0
                        for (y in 104 until 200 step 2) for (x in 35 until 320 step 2) {
                            if (
                                mask.contains(
                                    (x + .5f) / expected.width,
                                    (y + .5f) / expected.height,
                                )
                            )
                                continue
                            error +=
                                abs(
                                    Color.green(expected.getPixel(x, y)) -
                                        Color.green(actual.getPixel(x, y))
                                )
                            n++
                        }
                        return error.toDouble() / n
                    } finally {
                        expected.recycle()
                    }
                }
                val visible = errorAgainst(23)
                val hidden = errorAgainst(11)
                val report =
                    JSONObject()
                        .put("reviewFrame", 11)
                        .put("physicalFrame", 23)
                        .put("visibleFrameMAE", visible)
                        .put("hiddenFrameMAE", hidden)
                TestEvidence.write(ctx, "continuous-trim.json", "application/json") {
                    it.write(report.toString(2).toByteArray())
                }
                assertTrue(report.toString(), visible < 5 && hidden > 12)
                TestEvidence.write(ctx, "review-trim.png", "image/png") { stream ->
                    val ui = requireNotNull(inst.uiAutomation.takeScreenshot())
                    try {
                        check(ui.compress(Bitmap.CompressFormat.PNG, 100, stream))
                    } finally {
                        ui.recycle()
                    }
                }
            } finally {
                actual.recycle()
            }
        } finally {
            activity?.let { inst.runOnMainSync { it.finish() } }
            cut.delete()
            raw.delete()
        }
    }
}
