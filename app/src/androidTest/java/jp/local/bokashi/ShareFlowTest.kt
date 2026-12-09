package jp.local.bokashi

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Canvas
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import android.view.WindowManager
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import androidx.test.uiautomator.*
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ShareFlowTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx = inst.targetContext
    private val device = UiDevice.getInstance(inst)

    private val previousIdle = Configurator.getInstance().waitForIdleTimeout

    @org.junit.Before
    fun trackActiveProgress() {
        Configurator.getInstance().setWaitForIdleTimeout(250)
    }

    @org.junit.After
    fun restoreIdle() {
        Configurator.getInstance().setWaitForIdleTimeout(previousIdle)
    }

    private fun await(detail: String, limit: Long = 480_000, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + limit
        while (!predicate()) {
            assertTrue(
                "$detail (foreground=${device.currentPackageName}, photo=${PhotoStore(ctx).state().phase}, video=${VideoStore(ctx).state().phase})",
                SystemClock.elapsedRealtime() < end,
            )
            SystemClock.sleep(200)
        }
    }

    @Suppress("DEPRECATION")
    private fun outputRows(): Set<Long> {
        val collection = android.provider.MediaStore.Files.getContentUri("external")
        val includePending = android.provider.MediaStore.setIncludePending(collection)
        return requireNotNull(
                ctx.contentResolver.query(
                    includePending,
                    arrayOf("_id"),
                    "relative_path IN (?, ?)",
                    arrayOf("Pictures/Bokashi/", "Movies/Bokashi/"),
                    null,
                )
            )
            .use { rows -> buildSet { while (rows.moveToNext()) add(rows.getLong(0)) } }
    }

    private fun send(kind: String) {
        val component = "jp.local.bokashi.test/jp.local.bokashi.ShareSenderActivity"
        val command = "am start -f 0x10008000 -n $component --es fixture $kind"
        val log =
            ParcelFileDescriptor.AutoCloseInputStream(
                    inst.uiAutomation.executeShellCommand(command)
                )
                .bufferedReader()
                .use { it.readText() }
        assertFalse(log, log.contains("Error"))
    }

    private fun choose(kind: String) {
        val chooser = java.util.regex.Pattern.compile("""(?:android|com\.(?:google\.)?android\.intentresolver)""")
        val target = By.pkg(chooser).text("ぼかし手帖")
        val item =
            device.wait(Until.findObject(target), 30_000)
                ?: run {
                    device.swipe(
                        device.displayWidth / 2,
                        device.displayHeight * 4 / 5,
                        device.displayWidth / 2,
                        device.displayHeight / 4,
                        20,
                    )
                    requireNotNull(device.wait(Until.findObject(target), 30_000))
                }
        assertTrue(chooser.matcher(item.applicationPackage).matches())
        device.waitForIdle(500)
        TestEvidence.write(ctx, "sharesheet-$kind.png", "image/png") { output ->
            val screen = requireNotNull(inst.uiAutomation.takeScreenshot())
            try {
                assertTrue(screen.compress(Bitmap.CompressFormat.PNG, 100, output))
            } finally {
                screen.recycle()
            }
        }
        // Sharesheet can replace its predicted-target row as app icons arrive.
        await("choose app on system sharesheet", 30_000) {
            try {
                val current = device.findObject(target)
                current != null &&
                    chooser.matcher(current.applicationPackage).matches() &&
                    current.let {
                        it.click()
                        true
                    }
            } catch (_: StaleObjectException) {
                false
            }
        }
        val once =
            device.wait(
                Until.findObject(
                    By.text(java.util.regex.Pattern.compile("(?i)(just once|今回のみ|1回のみ)"))
                ),
                1_500,
            )
        once?.click()
    }

    private fun visible(action: (Activity) -> Unit) {
        inst.runOnMainSync {
            val resumed =
                ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED)
            action(resumed.single())
        }
    }

    // Read the live decor in the signed test process. FLAG_SECURE stays on for real imports.
    private fun recordGeneratedEditor(name: String) {
        var image: Bitmap? = null
        visible { activity ->
            assertTrue(
                activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
            )
            val view = activity.window.decorView
            image =
                Bitmap.createBitmap(view.width, view.height, Bitmap.Config.ARGB_8888).also {
                    view.draw(Canvas(it))
                }
        }
        val rendered = requireNotNull(image)
        try {
            TestEvidence.write(ctx, name, "image/png") { output ->
                assertTrue(rendered.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        } finally {
            rendered.recycle()
        }
    }

    @Test
    fun sharingAPhotoStartsBothDetectorsAndRestoresTheSameEdit() {
        val store = PhotoStore(ctx)
        val before = store.request()?.id
        val published = outputRows()
        inst.startActivitySync(
            android.content.Intent(ctx, MainActivity::class.java).addFlags(
                android.content.Intent.FLAG_ACTIVITY_NEW_TASK or android.content.Intent.FLAG_ACTIVITY_CLEAR_TASK
            )
        )
        device.pressEditorLabel(inst, "写真・動画を選ぶ")
        val picker = By.pkg(java.util.regex.Pattern.compile(".*documentsui"))
        assertTrue("existing system picker", device.wait(Until.hasObject(picker), 60_000))
        send("slowphoto")
        choose("photo")
        await("recreate receiver while the source is still open", 30_000) {
            var recreated = false
            inst.runOnMainSync {
                val activity =
                    ActivityLifecycleMonitorRegistry.getInstance()
                        .getActivitiesInStage(Stage.RESUMED)
                        .filterIsInstance<ShareActivity>()
                        .singleOrNull { it.intent.action == SharedTransfer.SHOW }
                activity?.let {
                    it.recreate()
                    recreated = true
                }
            }
            recreated
        }
        device.pressHome()
        await("background shared photo detection") {
            val edit = store.request()
            edit != null &&
                edit.id != before &&
                edit.kinds.contains("face") &&
                store.state().phase == "detected" &&
                !MediaJob.active
        }
        val request = requireNotNull(store.request())
        assertNotEquals(ctx.packageName, device.currentPackageName)
        ParcelFileDescriptor.AutoCloseInputStream(
                inst.uiAutomation.executeShellCommand(
                    "am start -a android.intent.action.MAIN -c android.intent.category.LAUNCHER " +
                        "-n jp.local.bokashi/.MainActivity"
                )
            )
            .bufferedReader()
            .use { assertFalse(it.readText().contains("Error")) }
        assertTrue(request.faces && request.people)
        assertTrue(request.kinds.contains("face"))
        assertTrue(request.kinds.contains("person"))
        assertEquals("", store.state().output)
        assertEquals(published, outputRows())
        assertTrue(device.wait(Until.hasObject(By.text("隠す場所を選ぶ")), 60_000))
        recordGeneratedEditor("shared-photo-editor.png")
        visible { it.recreate() }
        await("photo editor after recreation") {
            device.hasObject(By.text("隠す場所を選ぶ")) && store.state().phase == "detected"
        }
        assertEquals(request.id, store.request()?.id)
        assertTrue(requireNotNull(request.uri?.path).startsWith(ctx.noBackupFilesDir.path + "/"))
        TestEvidence.write(ctx, "shared-photo.json", "application/json") { out ->
            out.write(
                JSONObject()
                    .put("faces", request.kinds.count { it == "face" })
                    .put("people", request.kinds.count { it == "person" })
                    .put("same_edit_after_recreate", true)
                    .put("recreated_during_import", true)
                    .put("completed_while_home_visible", true)
                    .put("existing_picker_before_share", true)
                    .put("published_output", false)
                    .toString(2)
                    .toByteArray()
            )
        }
    }

    @Test
    fun sharingAVideoStartsAnalysisAndLeavesItsGapsForReview() {
        val store = VideoStore(ctx)
        val before = store.project()?.id
        val published = outputRows()
        send("video")
        choose("video")
        await("shared video analysis") {
            val edit = store.project()
            edit != null &&
                edit.id != before &&
                store.state().phase == "ready" &&
                !MediaJob.active &&
                store.plan(edit)?.frames?.size == 6
        }
        val project = requireNotNull(store.project())
        val plan = requireNotNull(store.plan(project))
        assertTrue(project.faces && !project.people)
        assertEquals(6, plan.frames.size)
        assertTrue(plan.gaps.containsAll(listOf(0, 1, 2)))
        assertEquals("", store.state().output)
        assertEquals(published, outputRows())
        assertTrue(device.wait(Until.hasObject(By.text("追跡結果を確認")), 60_000))
        recordGeneratedEditor("shared-video-review.png")
        device.pressEditorLabel(inst, "区間の一覧")
        assertTrue(device.wait(Until.hasObject(By.text("確認する区間を選ぶ")), 10_000))
        val first = requireNotNull(device.wait(Until.findObject(By.textContains("1〜3コマ")), 10_000))
        first.click()
        device.findEditorLabel("1 / 6 コマ", contains = true)
        visible { it.recreate() }
        await("video editor after recreation") { device.hasObject(By.text("追跡結果を確認")) }
        assertEquals(project.id, store.project()?.id)
        assertEquals("ready", store.state().phase)
        TestEvidence.write(ctx, "shared-video.json", "application/json") { out ->
            out.write(
                JSONObject()
                    .put("frames", plan.frames.size)
                    .put("review_frames", org.json.JSONArray(plan.gaps))
                    .put("same_edit_after_recreate", true)
                    .put("published_output", false)
                    .toString(2)
                    .toByteArray()
            )
        }
    }

    @Test
    fun cancellingSlowShareKeepsThePrecedingEdits() {
        val photo = PhotoStore(ctx).request()?.id
        val video = VideoStore(ctx).project()?.id
        val published = outputRows()
        val folder = java.io.File(ctx.noBackupFilesDir, "shared-media")
        send("slowphoto")
        choose("cancel")
        await("shared copy started", 30_000) { MediaJob.importing }
        device.pressEditorLabel(inst, "取り込みをキャンセル")
        await("import cancellation") { !MediaJob.active }
        assertEquals("cancelled", SharedTransfer(ctx).state().phase)
        assertEquals(photo, PhotoStore(ctx).request()?.id)
        assertEquals(video, VideoStore(ctx).project()?.id)
        assertEquals(published, outputRows())
        assertFalse(folder.listFiles().orEmpty().any { it.name.endsWith(".part") })
    }

    @Test
    fun invalidMultipleAndUngrantedSharesPreserveBothEdits() {
        val photo = PhotoStore(ctx).request()?.id
        val video = VideoStore(ctx).project()?.id
        for (kind in listOf("multiple", "text", "revoked", "invalid")) {
            send(kind)
            assertTrue("$kind error", device.wait(Until.hasObject(By.text("閉じる")), 60_000))
            assertEquals(photo, PhotoStore(ctx).request()?.id)
            assertEquals(video, VideoStore(ctx).project()?.id)
            assertFalse(MediaJob.active)
            device.findObject(By.text("閉じる")).click()
            device.wait(Until.gone(By.text("共有から取り込み")), 15_000)
        }
    }
}
