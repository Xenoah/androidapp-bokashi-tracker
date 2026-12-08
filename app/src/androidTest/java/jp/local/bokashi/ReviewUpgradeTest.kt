package jp.local.bokashi

import android.content.Intent
import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import java.io.RandomAccessFile
import org.junit.Assert.*
import org.junit.Test

class ReviewUpgradeTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx
        get() = inst.targetContext

    private val device = UiDevice.getInstance(inst)

    @Test
    fun oldAutomaticPlansRequireAnalysisAndOldManualPlansKeepTheirFrames() {
        val store = VideoStore(ctx)
        val p =
            store
                .create(Uri.parse("file:///generated-review.mp4"), true)
                .copy(
                    faces = true,
                    anchors = mapOf(0 to Anchor(listOf(Box(.1f, .2f, .3f, .4f)), true)),
                )
        store.save(p)
        val plan = Plan(listOf(FrameMark(0, emptyList())), "a".repeat(64))
        store.writePlan(p, plan)
        assertEquals(plan, store.plan(p))
        RandomAccessFile(File(ctx.filesDir, "video-plan.bin"), "rw").use {
            it.setLength(it.length() - 4)
        }
        assertNull(store.plan(p))
        assertEquals(p, store.project())
        assertEquals(plan, store.plan(p.copy(faces = false)))
    }

    /**
     * Also runnable against the preceding signed app without calling version-specific plan APIs.
     */
    @Test
    fun reopenAProjectAcrossAnInstalledUpdate() {
        val mode = InstrumentationRegistry.getArguments().getString("exerciseReviewUpgrade")
        org.junit.Assume.assumeTrue(mode == "prepare" || mode == "recover")
        val store = VideoStore(ctx)
        val source = File(ctx.filesDir, "test-update-initial.mp4")
        val intent =
            Intent(ctx, VideoActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        if (mode == "prepare") {
            inst.context.assets.open("initial-faces.mp4").use { input ->
                source.outputStream().use(input::copyTo)
            }
            intent.data = Uri.fromFile(source)
        }
        inst.startActivitySync(intent)
        device.findEditorLabel("追跡する場所を選ぶ")
        val initial = requireNotNull(store.project())
        assertEquals(Uri.fromFile(source), initial.uri)
        assertTrue(initial.faces)
        if (mode == "prepare") {
            // Save a real user correction on the right-hand person's clothing.
            val canvas = requireNotNull(device.findObject(By.desc("動画のモザイク範囲"))).visibleBounds
            val scale = minOf(canvas.width() / 480f, canvas.height() / 320f)
            val x = canvas.centerX() - 240 * scale
            val y = canvas.centerY() - 160 * scale
            device.swipe(
                (x + 312 * scale).toInt(),
                (y + 82 * scale).toInt(),
                (x + 395 * scale).toInt(),
                (y + 234 * scale).toInt(),
                16,
            )
            waitFor { store.project()?.anchors?.containsKey(0) == true }
            ctx.getSharedPreferences("upgrade-test", 0).edit().putString("id", initial.id).commit()
        } else {
            assertEquals(
                ctx.getSharedPreferences("upgrade-test", 0).getString("id", null),
                initial.id,
            )
            assertNotNull(initial.anchors[0])
            assertNull(store.plan(initial))
            device.findEditorLabel("以前の自動検出結果を更新します", contains = true)
        }
        device.pressEditorLabel(inst, "動画を解析する")
        waitFor { store.state().phase == "ready" || store.state().phase == "error" }
        assertEquals("ready", store.state().phase)
        val result = requireNotNull(store.plan(requireNotNull(store.project())))
        assertEquals(6, result.frames.size)
        if (mode == "recover") {
            assertTrue(result.frames.take(3).all { it.issue.isNotEmpty() })
            assertFalse(device.findEditorLabel("動画を書き出す").isEnabled)
        }
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 180_000
        while (!condition() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
        assertTrue(condition())
    }
}
