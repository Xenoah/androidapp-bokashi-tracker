package jp.local.bokashi

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class CrossingEditorTest {
    @Test
    fun reviewALostCameraThenDrawItsNewAnchorAndExport() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val store = VideoStore(ctx)
        val file = File(ctx.cacheDir, "generated-crossing-editor.mp4")
        var activity: VideoActivity? = null
        var saved: Uri? = null
        fun click(label: String) = device.pressEditorLabel(inst, label)
        fun await(condition: () -> Boolean) {
            val end = SystemClock.elapsedRealtime() + 180_000
            while (!condition() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
            assertTrue(condition())
        }
        fun screenshot(name: String) {
            TestEvidence.write(ctx, name, "image/png") { stream ->
                val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
                try { check(bitmap.compress(Bitmap.CompressFormat.PNG, 100, stream)) }
                finally { bitmap.recycle() }
            }
        }
        try {
            if (Build.VERSION.SDK_INT >= 33)
                inst.uiAutomation.grantRuntimePermission(ctx.packageName, android.Manifest.permission.POST_NOTIFICATIONS)
            inst.context.assets.open("crossing-cameras.mp4").use { input ->
                file.outputStream().use(input::copyTo)
            }
            val first = Anchor(listOf(Box(32/320f, 66/192f, 96/320f, 112/192f)), false)
            val p = store.create(Uri.fromFile(file), true).copy(anchors = mapOf(0 to first))
            store.save(p)
            activity = inst.startActivitySync(Intent(ctx, VideoActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)) as VideoActivity
            fun analyze(): Plan {
                click("動画を解析する")
                await { store.state().phase == "ready" || store.state().phase == "error" }
                assertEquals("ready", store.state().phase)
                return requireNotNull(store.plan(requireNotNull(store.project())))
            }
            val before = analyze()
            assertTrue(12 in before.gaps && 13 in before.gaps)
            assertFalse(device.findEditorLabel("動画を書き出す").isEnabled)
            click("要確認区間へ　1件")
            device.findEditorLabel("対象を見失いました", contains = true)
            device.findEditorLabel("追跡結果を確認")
            screenshot("crossing-lost.png")
            for (i in before.gaps.first() + 1..14) {
                click("次のコマ ›")
                device.findEditorLabel("${i + 1} / 21 コマ", contains = true)
            }
            device.findEditorLabel("追跡結果を確認")
            val view = requireNotNull(device.findObject(By.desc("動画のモザイク範囲"))).visibleBounds
            val scale = minOf(view.width()/320f, view.height()/192f)
            val left = view.centerX() - 160*scale
            val top = view.centerY() - 96*scale
            // The initially selected camera is moving rightwards after the two paths cross.
            device.swipe((left + 157*scale).toInt(), (top + 79*scale).toInt(),
                (left + 223*scale).toInt(), (top + 127*scale).toInt(), 16)
            await { store.project()?.anchors?.containsKey(14) == true }
            device.findEditorLabel("追跡する場所を選ぶ")
            screenshot("crossing-anchor.png")
            val corrected = analyze()
            assertTrue(corrected.gaps.isNotEmpty() && corrected.gaps.all { it < 14 })
            for (i in 14..20) {
                val truth = Box((32+9*i)/320f, (66+i)/192f, (96+9*i)/320f, (112+i)/192f)
                assertTrue(corrected.frames[i].boxes.single().overlap(truth) > .65f)
            }
            click("要確認区間の全コマを全面モザイク")
            click("動画を書き出す")
            click("書き出す")
            await { store.state().phase in listOf("done", "error") }
            assertEquals("done", store.state().phase)
            val output = Uri.parse(store.state().output)
            saved = output
            assertArrayEquals(Clips.inspect(ctx, Uri.fromFile(file)).times, Clips.inspect(ctx, output).times)
            TestEvidence.write(ctx, "crossing-editor.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use { it.copyTo(stream) }
            }
        } finally {
            activity?.let { inst.runOnMainSync(it::finish) }
            saved?.let { ctx.contentResolver.delete(it, null, null) }
            file.delete()
        }
    }
}
