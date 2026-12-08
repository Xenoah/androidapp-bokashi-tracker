package jp.local.bokashi

import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.net.Uri
import android.os.SystemClock
import android.view.View
import android.view.WindowManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.util.regex.Pattern
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class PrivatePreviewTest {
    // A row must contain six consecutive transitions between these otherwise uncommon colors.
    private fun markedRows(image: Bitmap): Int {
        return (0 until image.height step 8).count { y ->
            var previous = 0
            var switches = 0
            var blanks = 0
            (0 until image.width step 3).any { x ->
                val p = image.getPixel(x, y)
                val c =
                    when {
                        Color.red(p) > 174 && Color.green(p) < 92 && Color.blue(p) > 160 -> 1
                        Color.green(p) > 174 && Color.red(p) < 92 && Color.blue(p) < 92 -> 2
                        else -> 0
                    }
                if (c == 0) {
                    if (++blanks > 2) {
                        previous = 0
                        switches = 0
                    }
                } else {
                    if (previous != 0 && previous != c) switches++
                    previous = c
                    blanks = 0
                }
                switches >= 6
            }
        }
    }

    @Test
    fun importedMarkerStaysOutOfScreenshotsAndTheTaskOverview() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val fixture = File(ctx.cacheDir, "generated-private-stripes.png")
        val marker = Bitmap.createBitmap(384, 192, Bitmap.Config.ARGB_8888)
        try {
            val c = Canvas(marker)
            val paint = Paint()
            repeat(12) {
                paint.color = if (it % 2 == 0) Color.MAGENTA else Color.GREEN
                c.drawRect(it * 32f, 0f, (it + 1) * 32f, 192f, paint)
            }
            fixture.outputStream().use {
                check(marker.compress(Bitmap.CompressFormat.PNG, 100, it))
            }
        } finally {
            marker.recycle()
        }

        val store = PhotoStore(ctx)
        val priorRequest = store.prefs.getString("request", null)
        val priorState = store.state()
        val request = store.prepare(Uri.fromFile(fixture), emptyList(), 5)
        store.state(JobState())
        val activity =
            inst.startActivitySync(
                Intent(ctx, MainActivity::class.java)
                    .putExtra("restore_photo", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        try {
            assertTrue(device.wait(Until.hasObject(By.desc("モザイク範囲の編集")), 90_000))
            var drawnRows = 0
            inst.runOnMainSync {
                assertTrue(
                    activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
                )
                val views = ArrayList<View>()
                activity.window.decorView.findViewsWithText(
                    views,
                    "モザイク範囲の編集",
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION,
                )
                val view = views.filterIsInstance<MaskCanvas>().single()
                val control = Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888)
                try {
                    view.draw(Canvas(control))
                    drawnRows = markedRows(control)
                } finally {
                    control.recycle()
                }
            }
            assertTrue("Generated marker must actually be rendered in the editor", drawnRows >= 8)
            fun captureRows(): Int? {
                val bitmap = inst.uiAutomation.takeScreenshot() ?: return null
                return try {
                    markedRows(bitmap)
                } finally {
                    bitmap.recycle()
                }
            }
            val foreground = captureRows()
            assertTrue("Foreground marker rows: $foreground", foreground == null || foreground == 0)
            assertTrue(device.pressRecentApps())
            val overview =
                By.res(
                    Pattern.compile(
                        ".*:id/(overview_panel|task_view|snapshot|task_view_thumbnail|recents_view)"
                    )
                )
            assertTrue(
                "Task overview did not open: ${device.currentPackageName}",
                device.wait(Until.hasObject(overview), 30_000),
            )
            device.waitForIdle(1200)
            SystemClock.sleep(800)
            val recentRows =
                requireNotNull(captureRows()) { "System overview could not be captured" }
            assertEquals("The generated marker appeared in the overview", 0, recentRows)
            val evidence =
                JSONObject()
                    .put("editor_control_rows", drawnRows)
                    .put("foreground_capture_available", foreground != null)
                    .put("foreground_marker_rows", foreground ?: JSONObject.NULL)
                    .put("overview_package", device.currentPackageName)
                    .put("overview_marker_rows", recentRows)
            TestEvidence.write(ctx, "private-preview.json", "application/json") {
                it.write(evidence.toString(2).toByteArray())
            }
        } finally {
            device.pressHome()
            inst.runOnMainSync { activity.finish() }
            if (store.request()?.id == request) {
                check(store.prefs.edit().putString("request", priorRequest).commit())
                store.state(priorState)
            }
            fixture.delete()
        }
    }
}
