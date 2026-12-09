package jp.local.bokashi

import android.content.Intent
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.os.SystemClock
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import org.junit.Assert.*
import org.junit.Assume.assumeTrue
import org.junit.Test

class TimeoutFlowTest {
    @Test
    @SdkSuppress(minSdkVersion = 35)
    fun systemMediaProcessingTimeoutPreservesTheProjectAndAllowsRetry() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        fun shell(command: String) =
            ParcelFileDescriptor.AutoCloseInputStream(
                    inst.uiAutomation.executeShellCommand(command)
                )
                .bufferedReader()
                .use { it.readText().trim() }
        assumeTrue(
            InstrumentationRegistry.getArguments().getString("exerciseSystemTimeout") == "true" &&
                (shell("getprop ro.boot.qemu").trim() == "1" ||
                    shell("getprop ro.kernel.qemu").trim() == "1")
        )
        val key = "media_processing_fgs_timeout_duration"
        val original = shell("device_config get activity_manager $key")
        require(original == "null" || original.toLongOrNull() != null)
        // DeviceConfig can report the new value before ActivityManager has received the callback.
        fun effectiveTimeout() =
            shell("dumpsys activity settings")
                .lineSequence()
                .map { it.trim() }
                .firstOrNull { it.startsWith("$key=") }
                ?.substringAfter("=")
                ?.toLongOrNull()
        fun restore() {
            if (original == "null") shell("device_config delete activity_manager $key")
            else shell("device_config put activity_manager $key $original")
            assertEquals(original, shell("device_config get activity_manager $key"))
        }
        fun waitUntil(limit: Long, predicate: () -> Boolean) {
            val until = SystemClock.elapsedRealtime() + limit
            while (!predicate()) {
                assertTrue("Androidの処理状態が遷移しませんでした", SystemClock.elapsedRealtime() < until)
                SystemClock.sleep(150)
            }
        }
        fun openApp() {
            ctx.startActivity(
                Intent(ctx, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            assertTrue(device.wait(Until.hasObject(By.text("写真・動画を選ぶ")), 90_000))
        }
        val file = File(ctx.filesDir, "timeout-test-camera.mp4")
        ctx.assets.open("sample/camera.mp4").use { input ->
            file.outputStream().use { input.copyTo(it) }
        }
        val store = VideoStore(ctx)
        try {
            val p = store.create(Uri.fromFile(file), true).copy(faces = true, people = true)
            store.save(p)
            fun runWithShortLimit(): Boolean {
                openApp()
                shell("device_config put activity_manager $key 2000")
                assertEquals("2000", shell("device_config get activity_manager $key"))
                waitUntil(30_000) { effectiveTimeout() == 2000L }
                inst.runOnMainSync { MediaJob.start(ctx, "analysis") }
                waitUntil(30_000) { store.state().phase in setOf("analysis", "interrupted") }
                device.pressHome()
                val until = SystemClock.elapsedRealtime() + 180_000
                while (store.state().phase != "interrupted") {
                    // A Google APIs image can replace DeviceConfig after it applied our value.
                    // When that happened, repeat the exercise from the same saved edit.
                    val phase = store.state().phase
                    if (phase in setOf("ready", "error") || SystemClock.elapsedRealtime() >= until) {
                        if (phase == "ready" && effectiveTimeout() != 2000L) return false
                        fail("OSの時間切れを待機: 状態=${store.state()}, 実効上限=${effectiveTimeout()}, 画面=${device.currentPackageName}")
                    }
                    SystemClock.sleep(150)
                }
                return true
            }
            if (!runWithShortLimit()) {
                waitUntil(30_000) { !MediaJob.active }
                assertTrue("専用端末が再設定した処理上限を保持できませんでした", runWithShortLimit())
            }
            assertTrue(store.state().message.contains("処理時間上限"))
            assertEquals(p.id, store.project()?.id)
            assertTrue(store.state().output.isEmpty())
            waitUntil(240_000) { !MediaJob.active }
            restore()
            openApp()
            // An explicit editor keyframe and a short lightweight pass exercise retry.
            store.save(
                p.copy(
                    faces = false,
                    people = false,
                    smart = false,
                    anchors = mapOf(0 to Anchor(listOf(Box(.089f, .334f, .35f, .606f)), false)),
                )
            )
            inst.runOnMainSync { MediaJob.start(ctx, "analysis") }
            waitUntil(180_000) { store.state().phase in listOf("ready", "error") }
            assertEquals(store.state().message, "ready", store.state().phase)
        } finally {
            restore()
            if (MediaJob.active) {
                MediaJob.interrupt()
                waitUntil(240_000) { !MediaJob.active }
            }
            file.delete()
        }
    }
}
