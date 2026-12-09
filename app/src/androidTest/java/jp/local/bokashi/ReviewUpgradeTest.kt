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
    fun olderPlansOnlyExpireWhenTheirDetectionOrTrackingRulesChanged() {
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
        assertNull(store.plan(p.copy(faces = false)))
        assertEquals(plan, store.plan(p.copy(faces = false, smart = false)))
        val file = File(ctx.filesDir, "video-plan.bin")
        RandomAccessFile(file, "rw").use { f -> f.seek(f.length()); f.writeInt(1) }
        assertNull(store.plan(p))
        assertEquals(plan, store.plan(p.copy(faces = false, anchors = emptyMap())))
        assertEquals(plan, store.plan(p.copy(faces = false, smart = false)))
        RandomAccessFile(file, "rw").use { f -> f.seek(f.length() - 4); f.writeInt(2) }
        assertNull(store.plan(p))
        assertNull(store.plan(p.copy(faces = false, people = true)))
        assertEquals(plan, store.plan(p.copy(faces = false)))
        RandomAccessFile(file, "rw").use { f -> f.seek(f.length() - 4); f.writeInt(3) }
        assertEquals(plan, store.plan(p))
        assertNull(store.plan(p.copy(people = true)))
    }

    /**
     * Also runnable against the preceding signed app without calling version-specific plan APIs.
     */
    @Test
    fun reopenAProjectAcrossAnInstalledUpdate() {
        val mode = InstrumentationRegistry.getArguments().getString("exerciseReviewUpgrade")
        org.junit.Assume.assumeTrue(mode == "prepare" || mode == "recover")
        val store = VideoStore(ctx)
        val scenario = InstrumentationRegistry.getArguments().getString("upgradeScenario")
        if (scenario == "tracking") {
            checkTrackedUpdate(store, mode == "prepare")
            return
        }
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
        if (mode == "prepare" && scenario == "wide-pose" && store.project()?.people == false) {
            device.pressEditorLabel(inst, "全身を検出")
            waitFor { store.project()?.people == true }
        }
        val initial = requireNotNull(store.project())
        if (scenario == "wide-pose") assertTrue(initial.people)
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
            device.findEditorLabel("以前の解析結果を更新します", contains = true)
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

    private fun checkTrackedUpdate(store: VideoStore, prepare: Boolean) {
        val source = File(ctx.filesDir, "test-update-crossing.mp4")
        val anchor = Anchor(listOf(Box(32/320f, 66/192f, 96/320f, 112/192f)), false)
        val testPrefs = ctx.getSharedPreferences("upgrade-test", 0)
        if (prepare) {
            inst.context.assets.open("crossing-cameras.mp4").use { src ->
                source.outputStream().use(src::copyTo)
            }
            val p = store.create(Uri.fromFile(source), true).copy(anchors = mapOf(0 to anchor))
            store.save(p)
            assertTrue(testPrefs.edit().putString("crossing-id", p.id).commit())
        }
        val project = requireNotNull(store.project())
        assertEquals(testPrefs.getString("crossing-id", null), project.id)
        assertEquals(anchor, project.anchors[0])
        assertEquals(Uri.fromFile(source), project.uri)
        inst.startActivitySync(Intent(ctx, VideoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        device.findEditorLabel("追跡する場所を選ぶ")
        if (!prepare) {
            assertNull(store.plan(project))
            device.findEditorLabel("以前の解析結果を更新します", contains = true)
        }
        device.pressEditorLabel(inst, "動画を解析する")
        waitFor { store.state().phase == "ready" || store.state().phase == "error" }
        assertEquals("ready", store.state().phase)
        val plan = requireNotNull(store.plan(project))
        assertEquals(21, plan.frames.size)
        assertEquals(!prepare, 12 in plan.gaps)
        assertEquals(!prepare, 13 in plan.gaps)
    }

    private fun waitFor(condition: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + 600_000
        while (!condition() && SystemClock.elapsedRealtime() < end) SystemClock.sleep(200)
        assertTrue("画面 ${device.currentPackageName}、動画ジョブ ${VideoStore(ctx).state()}", condition())
    }
}
