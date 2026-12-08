package jp.local.bokashi

import android.app.Instrumentation
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.uiautomator.*

internal fun UiDevice.findEditorLabel(label: String): UiObject2 {
    val selector = By.text(label)
    wait(Until.findObject(selector), 4_000)?.let {
        return it
    }
    val end = SystemClock.elapsedRealtime() + 120_000L
    do {
        try {
            val scroll = UiScrollable(UiSelector().scrollable(true)).setMaxSearchSwipes(8)
            if (scroll.exists()) scroll.scrollTextIntoView(label)
        } catch (_: UiObjectNotFoundException) {
            // Navigation or a job-state transition can replace the scroll view.
        } catch (_: StaleObjectException) {
            // Inspect the new accessibility tree on the next pass.
        }
        wait(Until.findObject(selector), 2_000)?.let {
            return it
        }
    } while (SystemClock.elapsedRealtime() < end)
    throw AssertionError("画面に見つかりません: $label")
}

internal fun UiDevice.pressEditorLabel(inst: Instrumentation, label: String) {
    findEditorLabel(label)
    // Seek and progress updates can replace a visible button before a coordinate tap lands.
    val end = SystemClock.elapsedRealtime() + 30_000L
    do {
        val node =
            inst.uiAutomation.rootInActiveWindow
                ?.findAccessibilityNodeInfosByText(label)
                ?.firstOrNull {
                    it.text?.toString() == label &&
                        it.isVisibleToUser &&
                        it.isClickable &&
                        it.isEnabled
                }
        if (node?.performAction(AccessibilityNodeInfo.ACTION_CLICK) == true) {
            inst.waitForIdleSync()
            return
        }
        SystemClock.sleep(250)
    } while (SystemClock.elapsedRealtime() < end)
    throw AssertionError("操作できるボタンが見つかりません: $label")
}
