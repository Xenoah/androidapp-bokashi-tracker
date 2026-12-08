package jp.local.bokashi

import android.content.Intent
import android.graphics.Bitmap
import android.view.View
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import kotlin.math.min
import kotlin.math.roundToInt
import org.junit.Assert.*
import org.junit.Test

class OverlappingRegionsTest {
    @Test
    fun selectMoveAndRemoveOnlyTheFaceInsideAFullBody() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val context = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val face = Box(.215f, .12f, .29f, .23f)
        val body = Box(.17f, .105f, .34f, .95f)
        val store = PhotoStore(context)
        store.state(JobState())
        store.prepare(null, listOf(face, body), 6, listOf("face", "person"), people = true)
        val activity =
            inst.startActivitySync(
                Intent(context, MainActivity::class.java)
                    .putExtra("restore_photo", true)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
        fun <T> canvasValue(read: (MaskCanvas) -> T): T {
            var value: T? = null
            inst.runOnMainSync {
                val views = ArrayList<View>()
                activity.window.decorView.findViewsWithText(
                    views,
                    "モザイク範囲の編集",
                    View.FIND_VIEWS_WITH_CONTENT_DESCRIPTION,
                )
                value = read(views.filterIsInstance<MaskCanvas>().single())
            }
            return requireNotNull(value)
        }
        fun tap(x: Int, y: Int) {
            assertTrue(device.click(x, y))
            device.waitForIdle(500)
            inst.waitForIdleSync()
        }
        try {
            assertTrue(device.wait(Until.hasObject(By.desc("モザイク範囲の編集")), 60_000))
            device.waitForIdle()
            val point = canvasValue { view ->
                val source = requireNotNull(view.source)
                val scale =
                    min(view.width.toFloat() / source.width, view.height.toFloat() / source.height)
                val w = source.width * scale
                val h = source.height * scale
                val origin = IntArray(2).also(view::getLocationOnScreen)
                intArrayOf(
                    (origin[0] + view.width / 2 + (.253f - .5f) * w).roundToInt(),
                    (origin[1] + view.height / 2 + (.175f - .5f) * h).roundToInt(),
                    (w * .08f).roundToInt(),
                )
            }
            val (x, y, dx) = point
            tap(x, y)
            assertEquals(
                "The inner face must be reachable inside the body",
                0,
                canvasValue { it.selected },
            )
            tap(x, y)
            assertEquals(
                "The body at the same location must remain reachable",
                1,
                canvasValue { it.selected },
            )
            tap(x, y)
            assertEquals(0, canvasValue { it.selected })
            assertTrue(device.swipe(x, y, x + dx, y, 16))
            device.waitForIdle()
            val edited = canvasValue { it.boxes.toList() }
            assertEquals(body, edited[1])
            assertTrue("Only the selected face should move", edited[0].left > face.left + .05f)
            assertEquals(face.width, edited[0].width, .002f)
            TestEvidence.write(context, "overlap-edit.png", "image/png") { out ->
                val image = requireNotNull(inst.uiAutomation.takeScreenshot())
                try {
                    check(image.compress(Bitmap.CompressFormat.PNG, 100, out))
                } finally {
                    image.recycle()
                }
            }
            device.pressEditorLabel(inst, "枠を削除")
            assertEquals(listOf(body), canvasValue { it.boxes })
        } finally {
            inst.runOnMainSync { activity.finish() }
        }
    }
}
