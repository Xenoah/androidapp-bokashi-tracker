package jp.local.bokashi

import android.app.Notification
import android.app.NotificationManager
import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.PowerManager
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Configurator
import androidx.test.uiautomator.UiDevice
import java.io.File
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class ScreenOffTest {
    @Test
    fun fullHdExportCompletesWithDisplayOffAndReleasesItsCpuLock() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        fun shell(command: String) =
            ParcelFileDescriptor.AutoCloseInputStream(
                    inst.uiAutomation.executeShellCommand(command)
                )
                .bufferedReader()
                .use { it.readText() }
        assumeTrue(
            InstrumentationRegistry.getArguments().getString("exerciseScreenOff") == "true" &&
                (shell("getprop ro.boot.qemu").trim() == "1" ||
                    shell("getprop ro.kernel.qemu").trim() == "1")
        )
        val oldIdleTimeout = Configurator.getInstance().waitForIdleTimeout
        Configurator.getInstance().setWaitForIdleTimeout(250)
        val power = ctx.getSystemService(PowerManager::class.java)
        fun cpuHeld() =
            shell("dumpsys power").lineSequence().any {
                "PARTIAL_WAKE_LOCK" in it && "jp.local.bokashi:media_processing" in it
            }
        fun waitFor(limit: Long, detail: String, done: () -> Boolean) {
            val deadline = SystemClock.elapsedRealtime() + limit
            while (!done()) {
                assertTrue(detail, SystemClock.elapsedRealtime() < deadline)
                SystemClock.sleep(200)
            }
        }
        val source = File(ctx.cacheDir, "camera-screen-off.mp4")
        val store = VideoStore(ctx)
        var output: Uri? = null
        try {
            inst.context.assets.open("camera-1080.mp4").use { input ->
                source.outputStream().use { input.copyTo(it) }
            }
            device.wakeUp()
            shell("wm dismiss-keyguard")
            inst.startActivitySync(
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            val uri = Uri.fromFile(source)
            val info = Clips.inspect(ctx, uri)
            assertEquals(72, info.times.size)
            assertEquals(1920, info.width)
            assertEquals(1080, info.height)
            // The generated camera moves right, then resets at frame 36.
            val camera =
                Box(
                    (150f + 45f * 3.375f) / 1920,
                    107f / 320,
                    (150f + 167f * 3.375f) / 1920,
                    194f / 320,
                )
            val anchors =
                mapOf(0 to Anchor(listOf(camera), false), 36 to Anchor(listOf(camera), false))
            val p = store.create(uri, true).copy(smart = false, anchors = anchors)
            store.save(p)
            val plan =
                MovieCodec.analyze(ctx, uri, info, anchors, false, false, {}, { _, _ -> }, false)
            assertTrue("tracking gaps: " + plan.ranges, plan.gaps.isEmpty())
            store.writePlan(p, plan)
            val captureProgress =
                InstrumentationRegistry.getArguments().getString("captureProgress") == "true"
            if (captureProgress && android.os.Build.VERSION.SDK_INT >= 33) {
                inst.uiAutomation.grantRuntimePermission(
                    ctx.packageName,
                    android.Manifest.permission.POST_NOTIFICATIONS,
                )
            }
            val start = SystemClock.elapsedRealtime()
            inst.runOnMainSync { MediaJob.start(ctx, "export") }
            waitFor(30_000, "CPU lock was never acquired") { cpuHeld() }
            if (captureProgress) {
                val manager = ctx.getSystemService(NotificationManager::class.java)
                waitFor(20_000, "foreground notification did not appear") {
                    manager.activeNotifications.any {
                        it.notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0
                    }
                }
                manager.activeNotifications
                    .first { it.notification.flags and Notification.FLAG_FOREGROUND_SERVICE != 0 }
                    .notification
                    .contentIntent
                    .send()
                val deadline = SystemClock.elapsedRealtime() + 28_000
                var captured = false
                while (
                    store.state().let { it.running && it.percent < 70 } &&
                        SystemClock.elapsedRealtime() < deadline
                ) {
                    if (
                        device.hasObject(By.textContains("/ 72フレーム")) && store.state().percent > 0
                    ) {
                        TestEvidence.write(ctx, "export-progress.png", "image/png") { output ->
                            val screenshot = requireNotNull(inst.uiAutomation.takeScreenshot())
                            try {
                                check(
                                    screenshot.compress(
                                        android.graphics.Bitmap.CompressFormat.PNG,
                                        100,
                                        output,
                                    )
                                )
                            } finally {
                                screenshot.recycle()
                            }
                        }
                        captured = true
                        break
                    }
                    SystemClock.sleep(150)
                }
                if (!captured)
                    TestEvidence.write(ctx, "progress-window.txt", "text/plain") { out ->
                        device.dumpWindowHierarchy(out)
                    }
            }
            if (captureProgress && store.state().running) {
                assertTrue(
                    "Opening the job notification should show the live progress screen",
                    device.hasObject(By.text("動画を処理しています")),
                )
            }
            device.pressHome()
            device.sleep()
            waitFor(20_000, "display remained interactive") { !power.isInteractive }
            assertTrue("encoder had finished before the display went off", store.state().running)
            val offStart = SystemClock.elapsedRealtime()
            waitFor(900_000, "1080p export did not complete") {
                val state = store.state()
                assertFalse(
                    state.message,
                    state.phase in listOf("error", "cancelled", "interrupted"),
                )
                state.phase == "done"
            }
            val offMs = SystemClock.elapsedRealtime() - offStart
            assertFalse(power.isInteractive)
            assertTrue("export should do work with the display off", offMs > 0)
            waitFor(30_000, "finished job retained its CPU lock") { !cpuHeld() }
            output = Uri.parse(store.state().output)
            val infoOut = Clips.inspect(ctx, output)
            assertEquals(72, infoOut.times.size)
            assertEquals(1920, infoOut.width)
            assertEquals(1080, infoOut.height)
            val report =
                JSONObject()
                    .put("frames", 72)
                    .put("width", 1920)
                    .put("height", 1080)
                    .put("elapsed_ms", SystemClock.elapsedRealtime() - start)
                    .put("screen_off_ms", offMs)
                    .put("display_interactive_at_completion", power.isInteractive)
                    .put("cpu_lock_after_completion", false)
            TestEvidence.write(ctx, "screen-off.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
            TestEvidence.write(ctx, "screen-off-export.mp4", "video/mp4") { stream ->
                requireNotNull(ctx.contentResolver.openInputStream(output)).use {
                    it.copyTo(stream)
                }
            }
        } finally {
            Configurator.getInstance().setWaitForIdleTimeout(oldIdleTimeout)
            device.wakeUp()
            shell("wm dismiss-keyguard")
            if (MediaJob.active) {
                MediaJob.interrupt()
                waitFor(180_000, "job did not cancel") { !MediaJob.active }
            }
            output?.let { ctx.contentResolver.delete(it, null, null) }
            source.delete()
        }
    }
}
