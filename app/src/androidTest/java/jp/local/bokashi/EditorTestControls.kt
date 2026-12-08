package jp.local.bokashi

import android.app.Instrumentation
import android.os.SystemClock
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.uiautomator.*

internal fun UiDevice.findEditorLabel(label: String, contains: Boolean = false): UiObject2 {
    val selector = if (contains) By.textContains(label) else By.text(label)
    wait(Until.findObject(selector), 4_000)?.let {
        return it
    }
    val end = SystemClock.elapsedRealtime() + 120_000L
    do {
        try {
            val scroll = UiScrollable(UiSelector().scrollable(true)).setMaxSearchSwipes(8)
            if (scroll.exists()) {
                if (contains) scroll.scrollIntoView(UiSelector().textContains(label))
                else scroll.scrollTextIntoView(label)
            }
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

/** Browse the generated fixture through the ordinary local-storage drawer in DocumentsUI. */
internal fun UiDevice.browseFixtureFolder(
    ctx: android.content.Context,
    video: Boolean,
    display: String,
) {
    // The picker is opened anew by withPickedSample. Its idle toolbar can expose an
    // editable search affordance even without a search session. Back would dismiss it.
    val toolbar = By.res(java.util.regex.Pattern.compile(".*:id/toolbar"))
    val top =
        requireNotNull(wait(Until.findObject(toolbar), 30_000)) {
            "ファイル選択のツールバーがありません（画面 $currentPackageName）"
        }
    requireNotNull(top.findObject(By.clazz(android.widget.ImageButton::class.java))) {
            "ファイル選択の場所一覧を開けません"
        }
        .click()
    val drawer =
        wait(Until.findObject(By.res(java.util.regex.Pattern.compile(".*:id/roots_list"))), 5_000)
    val names =
        listOfNotNull(
            android.provider.Settings.Global.getString(
                ctx.contentResolver,
                android.provider.Settings.Global.DEVICE_NAME,
            ),
            android.os.Build.MODEL,
            "Internal storage",
            "Internal shared storage",
            "内部ストレージ",
        )
    val until = SystemClock.elapsedRealtime() + 5_000
    var storage: UiObject2? = null
    while (storage == null && SystemClock.elapsedRealtime() < until) {
        for (name in names.distinct()) {
            storage =
                if (drawer != null) drawer.findObject(By.text(name)) else findObject(By.text(name))
            if (storage != null) break
        }
        if (storage == null) SystemClock.sleep(200)
    }
    val folders =
        if (storage != null) {
            storage.click()
            listOf(if (video) "Movies" else "Pictures", "BokashiTests")
        } else {
            // Some Android 10 pickers hide the filesystem root. Recent finishes indexing
            // while the drawer is open, and the media provider offers a bucket as well.
            val recent =
                listOf("Recent", "最近", "最近使用したファイル").firstNotNullOfOrNull {
                    drawer?.findObject(By.text(it))
                }
            if (recent != null) {
                recent.click()
                if (wait(Until.hasObject(By.text(display)), 25_000)) return
                requireNotNull(
                        findObject(toolbar)
                            ?.findObject(By.clazz(android.widget.ImageButton::class.java))
                    )
                    .click()
            }
            val roots =
                wait(
                    Until.findObject(By.res(java.util.regex.Pattern.compile(".*:id/roots_list"))),
                    5_000,
                )
            val names = if (video) listOf("Videos", "動画") else listOf("Images", "画像")
            requireNotNull(names.firstNotNullOfOrNull { roots?.findObject(By.text(it)) }) {
                    "ファイル選択で素材のフォルダを開けません"
                }
                .click()
            listOf("BokashiTests")
        }
    for (folder in folders) {
        if (!wait(Until.hasObject(By.text(folder)), 3_000)) {
            val listing = UiScrollable(UiSelector().scrollable(true)).setMaxSearchSwipes(12)
            if (listing.exists()) listing.scrollTextIntoView(folder)
        }
        requireNotNull(wait(Until.findObject(By.text(folder)), 15_000)) { "フォルダを開けません: $folder" }
            .click()
    }
}
