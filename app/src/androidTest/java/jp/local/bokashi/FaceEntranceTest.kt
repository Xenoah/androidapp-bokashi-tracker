package jp.local.bokashi

import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import java.io.File
import org.junit.Assert.*
import org.junit.Test

class FaceEntranceTest {
    @Test
    fun confirmAnActualEntranceAndUndoItFromTheEditor() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val device = UiDevice.getInstance(inst)
        val store = VideoStore(ctx)
        val file = File(ctx.cacheDir, "generated-face-entrance.mp4")
        var activity: VideoActivity? = null
        try {
            inst.context.assets.open("face-entrance.mp4").use { src ->
                file.outputStream().use(src::copyTo)
            }
            val p = store.create(Uri.fromFile(file), true).copy(faces = true)
            store.save(p)
            activity =
                inst.startActivitySync(
                    Intent(ctx, VideoActivity::class.java)
                        .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK or Intent.FLAG_ACTIVITY_NEW_TASK)
                ) as VideoActivity
            fun analyze(): Plan {
                device.pressEditorLabel(inst, "動画を解析する")
                val deadline = SystemClock.elapsedRealtime() + 180_000
                while (
                    store.state().phase !in listOf("ready", "error") &&
                        SystemClock.elapsedRealtime() < deadline
                ) SystemClock.sleep(200)
                assertEquals("ready", store.state().phase)
                return requireNotNull(store.plan(requireNotNull(store.project())))
            }
            assertEquals(listOf(0, 1, 2), analyze().gaps)
            device.findEditorLabel("後のコマで顔の候補が増えています", contains = true)
            TestEvidence.write(ctx, "initial-review.png", "image/png") { stream ->
                val screenshot = requireNotNull(inst.uiAutomation.takeScreenshot())
                try {
                    check(screenshot.compress(Bitmap.CompressFormat.PNG, 100, stream))
                } finally {
                    screenshot.recycle()
                }
            }
            device.pressEditorLabel(inst, "後の検出コマを見る")
            device.findEditorLabel("4 / 6 コマ", contains = true)
            device.pressEditorLabel(inst, "このコマから対象が登場")
            device.pressEditorLabel(inst, "登場位置に指定")
            assertEquals(setOf(3), requireNotNull(store.project()).confirmedEntries)
            assertTrue(analyze().gaps.isEmpty())
            assertFalse(device.findEditorLabel("動画を書き出す").isEnabled)
            device.pressEditorLabel(inst, "自動検出の先頭コマへ")
            device.pressEditorLabel(inst, "このコマの検出範囲を確認")
            device.pressEditorLabel(inst, "範囲を確認した")
            assertTrue(device.findEditorLabel("動画を書き出す").isEnabled)
            repeat(3) { step ->
                device.pressEditorLabel(inst, "次のコマ ›")
                device.findEditorLabel("${step + 2} / 6 コマ", contains = true)
            }
            device.pressEditorLabel(inst, "登場位置の指定を取り消す")
            assertTrue(requireNotNull(store.project()).confirmedEntries.isEmpty())
            assertEquals(listOf(0, 1, 2), analyze().gaps)
        } finally {
            activity?.let { inst.runOnMainSync(it::finish) }
            file.delete()
        }
    }
}
