package jp.local.bokashi

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Build
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class MinimumFacesTest {
    @Test
    fun approvalFollowsTheReviewedSourceAndEditAndSkipsManualOnlyIntervals() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val store = VideoStore(ctx)
        val p =
            store
                .create(Uri.parse("file:///generated-minimum.mp4"), true)
                .copy(
                    faces = true,
                    minimumFaces = 2,
                    revision = 7,
                    anchors = mapOf(0 to Anchor(emptyList(), false), 2 to Anchor(emptyList(), true)),
                )
        val plan = Plan((0..3).map { FrameMark(it.toLong(), emptyList()) }, "a".repeat(64))
        assertEquals(2, p.uncheckedAutomaticStart(plan))
        val accepted =
            p.copy(checkedSource = requireNotNull(plan.sourceSignature), checkedRevision = 7)
        store.save(accepted)
        assertEquals(accepted, store.project())
        assertNull(accepted.uncheckedAutomaticStart(plan))
        assertEquals(2, accepted.copy(revision = 8).uncheckedAutomaticStart(plan))
        assertEquals(
            2,
            accepted.uncheckedAutomaticStart(plan.copy(sourceSignature = "b".repeat(64))),
        )
        assertNull(
            p.copy(anchors = mapOf(0 to Anchor(emptyList(), false))).uncheckedAutomaticStart(plan)
        )
    }

    @Test
    fun firstFrameReviewAndMinimumCountProtectASecondFaceMissedThroughout() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val store = VideoStore(ctx)
        val input = File(ctx.cacheDir, "generated-minimum-faces.mp4")
        var activity: VideoActivity? = null
        var saved: Uri? = null
        try {
            if (Build.VERSION.SDK_INT >= 33)
                inst.uiAutomation.grantRuntimePermission(
                    ctx.packageName,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                )
            inst.context.assets.open("persistently-small-face.mp4").use { src ->
                input.outputStream().use(src::copyTo)
            }
            val project = store.create(Uri.fromFile(input), true).copy(faces = true)
            store.save(project)
            activity =
                inst.startActivitySync(
                    Intent(ctx, VideoActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                ) as VideoActivity
            fun await(phase: String) {
                val deadline = SystemClock.elapsedRealtime() + 180_000
                while (store.state().phase != phase && SystemClock.elapsedRealtime() < deadline) {
                    SystemClock.sleep(200)
                }
                assertEquals(store.state().message, phase, store.state().phase)
            }
            fun click(label: String) = device.pressEditorLabel(inst, label)
            click("動画を解析する")
            await("ready")
            val initial = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(List(6) { 1 }, initial.frames.map { it.boxes.size })
            assertTrue(initial.gaps.isEmpty())
            assertFalse(device.findEditorLabel("動画を書き出す").isEnabled)
            MediaJob.start(ctx, "export")
            await("error")
            assertEquals("自動検出を始めたコマの範囲を確認してください。", store.state().message)
            assertTrue(store.state().output.isEmpty())
            click("検出する最低人数を指定")
            val field = requireNotNull(device.wait(Until.findObject(By.desc("顔の最低人数")), 10_000))
            field.text = "2"
            click("適用")
            assertEquals(2, requireNotNull(store.project()).minimumFaces)
            click("動画を解析する")
            await("ready")
            val checked = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals((0..5).toList(), checked.gaps)
            assertTrue(checked.frames.all { it.issue.contains("顔 1 / 2件") })
            assertFalse(device.findEditorLabel("動画を書き出す").isEnabled)
            device.findEditorLabel("指定した最低数に届きません", contains = true)
            TestEvidence.write(ctx, "minimum-review.png", "image/png") { stream ->
                val screen = requireNotNull(inst.uiAutomation.takeScreenshot())
                try {
                    check(screen.compress(Bitmap.CompressFormat.PNG, 100, stream))
                } finally {
                    screen.recycle()
                }
            }
            click("要確認区間の全コマを全面モザイク")
            assertTrue(device.findEditorLabel("動画を書き出す").isEnabled)
            click("動画を書き出す")
            device.findEditorLabel("全面モザイク 6コマ", contains = true)
            click("書き出す")
            await("done")
            val output = Uri.parse(store.state().output)
            saved = output
            TestEvidence.write(ctx, "minimum-faces-covered.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                    it.copyTo(stream)
                }
            }
            val rows =
                checked.frames.map { f ->
                    JSONObject()
                        .put("issue", f.issue)
                        .put(
                            "boxes",
                            JSONArray(f.boxes.map { listOf(it.left, it.top, it.right, it.bottom) }),
                        )
                }
            val report =
                JSONObject()
                    .put("unchecked_export_blocked", true)
                    .put("gaps", JSONArray(checked.gaps))
                    .put("frames", JSONArray(rows))
                    .put("minimum_faces", 2)
            TestEvidence.write(ctx, "minimum-faces.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
        } finally {
            activity?.let { inst.runOnMainSync(it::finish) }
            saved?.let { ctx.contentResolver.delete(it, null, null) }
            input.delete()
        }
    }
}
