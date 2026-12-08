package jp.local.bokashi

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * The host runs the two stages separately and force-stops the dedicated emulator app between them.
 */
class ProcessLossTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx
        get() = inst.targetContext

    private val args
        get() = InstrumentationRegistry.getArguments()

    private val device = UiDevice.getInstance(inst)
    private val store
        get() = VideoStore(ctx)

    private val source
        get() = File(ctx.filesDir, "process-loss-chart.mp4")

    private fun waitFor(limit: Long, detail: String, done: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + limit
        while (!done()) {
            assertTrue(
                detail + " (" + store.state().phase + ")",
                SystemClock.elapsedRealtime() < end,
            )
            SystemClock.sleep(100)
        }
    }

    private fun openHome() {
        if (Build.VERSION.SDK_INT >= 33)
            inst.uiAutomation.grantRuntimePermission(
                ctx.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        inst.startActivitySync(
            Intent(ctx, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
    }

    private fun select(text: String) = device.pressEditorLabel(inst, text)

    private fun pendingFlag(uri: Uri): Int? =
        ctx.contentResolver
            .query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)
            ?.use { if (it.moveToFirst()) it.getInt(0) else null }

    @Test
    fun startActualExportAndWaitForHostProcessStop() {
        assumeTrue(args.getString("exerciseProcessLoss") == "prepare")
        inst.context.assets.open("camera-1080.mp4").use { input ->
            source.outputStream().use { input.copyTo(it) }
        }
        val clip = Clips.inspect(ctx, Uri.fromFile(source))
        val cam =
            Box((150f + 45f * 3.375f) / 1920, 107f / 320, (150f + 167f * 3.375f) / 1920, 194f / 320)
        val anchors = listOf(0, 36).associateWith { Anchor(listOf(cam), false) }
        val project =
            store.create(Uri.fromFile(source), true).copy(smart = false, anchors = anchors)
        store.save(project)
        val plan =
            MovieCodec.analyze(
                ctx,
                project.uri,
                clip,
                anchors,
                false,
                false,
                {},
                { _, _ -> },
                false,
            )
        assertTrue(plan.gaps.isEmpty())
        store.writePlan(project, plan)
        store.state(JobState("ready", "解析完了", 100))
        openHome()
        select("前回の動画編集を開く")
        select("動画を書き出す")
        val prefs = store.prefs
        val observer = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, key ->
            if (key == "percent") {
                val state = store.state()
                val current = prefs.getString("pending", null)
                if (current != null && state.phase == "export" && state.percent in 3..90 &&
                    pendingFlag(Uri.parse(current)) == 1) {
                    inst.sendStatus(2, Bundle().apply {
                        putString("pendingOutput", current)
                        putString("projectBeforeStop", project.id)
                        putString("exportPercent", state.percent.toString())
                    })
                    // Hold this dedicated instrumentation process at a real partially written
                    // file. The host force-stops it and independently starts the recovery test.
                    android.os.Process.sendSignal(android.os.Process.myPid(), android.system.OsConstants.SIGSTOP)
                }
            }
        }
        prefs.registerOnSharedPreferenceChangeListener(observer)
        try {
            select("書き出す")
            waitFor(180_000, "host did not stop the process during export") { false }
        } finally {
            prefs.unregisterOnSharedPreferenceChangeListener(observer)
        }
    }

    @Test
    fun reopenTheSavedEditAndRetryAfterARealProcessStop() {
        assumeTrue(args.getString("exerciseProcessLoss") == "recover")
        val prior = Uri.parse(requireNotNull(args.getString("pendingOutput")))
        val project = requireNotNull(store.project())
        assertEquals(args.getString("projectBeforeStop"), project.id)
        assertEquals(prior.toString(), store.prefs.getString("pending", null))
        assertEquals(1, pendingFlag(prior))
        assertFalse(MediaJob.active)
        openHome()
        select("前回の動画編集を開く")
        waitFor(120_000, "incomplete output was not removed on reopening") {
            !store.state().running && store.prefs.getString("pending", null) == null
        }
        assertNull(pendingFlag(prior))
        assertEquals("interrupted", store.state().phase)
        assertEquals(project.id, store.project()?.id)
        assertEquals(72, store.plan(project)?.frames?.size)
        var out: Uri? = null
        try {
            select("動画を書き出す")
            select("書き出す")
            waitFor(15 * 60_000L, "retry did not complete") {
                store.state().phase in listOf("done", "error")
            }
            assertEquals(store.state().message, "done", store.state().phase)
            out = Uri.parse(store.state().output)
            assertNotEquals(prior, out)
            assertEquals(0, pendingFlag(out))
            val clip = Clips.inspect(ctx, out)
            assertEquals(72, clip.times.size)
            TestEvidence.write(ctx, "recovered-export.mp4", "video/mp4") { sink ->
                ctx.contentResolver.openInputStream(out)!!.use { it.copyTo(sink) }
            }
            TestEvidence.write(ctx, "process-loss.json", "application/json") {
                it.write(
                    JSONObject()
                        .put("incomplete_output_removed", true)
                        .put("project_retained", true)
                        .put("reviewed_frames_retained", 72)
                        .put("published_retry_frames", clip.times.size)
                        .put("new_output_uri", out != prior)
                        .toString(2)
                        .toByteArray()
                )
            }
        } finally {
            out?.let { ctx.contentResolver.delete(it, null, null) }
            source.delete()
        }
    }
}
