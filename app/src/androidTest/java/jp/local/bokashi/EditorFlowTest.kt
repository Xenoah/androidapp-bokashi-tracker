package jp.local.bokashi

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.Assert.*
import org.junit.Test

class EditorFlowTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx: Context
        get() = inst.targetContext

    private val device = UiDevice.getInstance(inst)
    private val timeout = 120_000L
    private val oldIdleTimeout = Configurator.getInstance().waitForIdleTimeout

    @org.junit.Before
    fun observeInteractiveProgress() {
        // Frequent progress events are expected. Waiting for ten seconds of silence can miss a job.
        Configurator.getInstance().setWaitForIdleTimeout(300)
    }

    @org.junit.After
    fun restoreUiAutomationTimeout() {
        Configurator.getInstance().setWaitForIdleTimeout(oldIdleTimeout)
    }

    private fun await(limit: Long = timeout * 3, predicate: () -> Boolean) {
        val end = SystemClock.elapsedRealtime() + limit
        while (!predicate()) {
            if (SystemClock.elapsedRealtime() > end)
                throw AssertionError(
                    "画面またはジョブの待機時間を超えました（画面 " +
                        device.currentPackageName +
                        "、動画 " +
                        VideoStore(ctx).state().phase +
                        "、写真 " +
                        PhotoStore(ctx).state().phase +
                        "）"
                )
            SystemClock.sleep(250)
        }
    }

    private fun launch() {
        // Finish recovering a fixture left behind by an interrupted prior test run.
        // Its saved edit stays accessible from the launcher.
        if (!MediaJob.active) PhotoStore(ctx).recover()
        inst.startActivitySync(
            Intent(ctx, MainActivity::class.java)
                .setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
        )
        inst.waitForIdleSync()
        assertTrue(device.wait(Until.hasObject(By.text("写真・動画を選ぶ")), timeout))
    }

    private fun find(label: String): UiObject2 {
        val selector = By.text(label)
        device.wait(Until.findObject(selector), 4_000)?.let {
            return it
        }
        val end = SystemClock.elapsedRealtime() + timeout
        do {
            try {
                val scroll = UiScrollable(UiSelector().scrollable(true)).setMaxSearchSwipes(8)
                if (scroll.exists()) scroll.scrollTextIntoView(label)
            } catch (_: UiObjectNotFoundException) {
                // Navigation or a job-state transition can replace the scroll view.
            } catch (_: StaleObjectException) {
                // Inspect the new accessibility tree on the next pass.
            }
            device.wait(Until.findObject(selector), 2_000)?.let {
                return it
            }
        } while (SystemClock.elapsedRealtime() < end)
        throw AssertionError("画面に見つかりません: $label")
    }

    private fun click(label: String) {
        find(label)
        // A seek or a progress update can relayout a scrolled button after its bounds are read.
        // Activate the visible control by its accessibility action, as a switch user would.
        await(30_000) {
            val root = inst.uiAutomation.rootInActiveWindow
            val node =
                root?.findAccessibilityNodeInfosByText(label)?.firstOrNull {
                    it.text?.toString() == label &&
                        it.isVisibleToUser &&
                        it.isClickable &&
                        it.isEnabled
                }
            node?.performAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_CLICK) ==
                true
        }
        inst.waitForIdleSync()
    }

    private fun screenshot(name: String) {
        TestEvidence.write(ctx, "$name.png", "image/png") { output ->
            val end = SystemClock.elapsedRealtime() + 15_000
            do {
                val bitmap = requireNotNull(inst.uiAutomation.takeScreenshot())
                try {
                    // Accessibility can already expose the next screen while its surface is blank.
                    val values =
                        (1..18).flatMap { row ->
                            (1..12).map { col ->
                                android.graphics.Color.green(
                                    bitmap.getPixel(
                                        bitmap.width * col / 13,
                                        bitmap.height * row / 19,
                                    )
                                )
                            }
                        }
                    if (values.count { it < 150 } > 9 && values.count { it > 180 } > 12) {
                        check(
                            bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, output)
                        )
                        return@write
                    }
                } finally {
                    bitmap.recycle()
                }
                SystemClock.sleep(250)
            } while (SystemClock.elapsedRealtime() < end)
            error("画面描画を確認できませんでした: $name")
        }
    }

    private fun assertImportedWindowIsPrivate() {
        var secure = false
        inst.runOnMainSync {
            val resumed =
                androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry.getInstance()
                    .getActivitiesInStage(androidx.test.runner.lifecycle.Stage.RESUMED)
            secure =
                resumed.any {
                    it.window.attributes.flags and
                        android.view.WindowManager.LayoutParams.FLAG_SECURE != 0
                }
        }
        assertTrue("取り込み素材のプレビューが画面キャプチャから保護されていません", secure)
    }

    private fun grantNotification() {
        if (Build.VERSION.SDK_INT >= 33) {
            inst.uiAutomation.grantRuntimePermission(
                ctx.packageName,
                android.Manifest.permission.POST_NOTIFICATIONS,
            )
        }
    }

    @Test
    fun samplePhotoDetectEditAndSave() {
        grantNotification()
        launch()
        screenshot("home")
        click("写真サンプル")
        click("全身")
        click("自動検出")
        device.pressHome()
        await(10 * 60_000L) {
            PhotoStore(ctx).state().phase in listOf("detected", "error", "interrupted")
        }
        assertEquals("detected", PhotoStore(ctx).state().phase)
        launch()
        click("前回の写真編集を開く")
        assertTrue(device.wait(Until.hasObject(By.textContains("顔 2件・全身 2件")), timeout * 3))
        val view = requireNotNull(device.findObject(By.desc("モザイク範囲の編集")))
        val r = view.visibleBounds
        // Add a manual region to the background between the two people.
        device.swipe(r.centerX() - 12, r.centerY() - 12, r.centerX() + 18, r.centerY() + 18, 12)
        assertTrue(device.wait(Until.hasObject(By.text("モザイク 5か所")), timeout))
        screenshot("photo")
        val previousOutput = PhotoStore(ctx).state().output
        click("加工した写真を保存")
        await {
            val state = PhotoStore(ctx).state()
            state.phase == "done" && state.output.isNotEmpty() && state.output != previousOutput
        }
        val state = PhotoStore(ctx).state()
        val output = android.net.Uri.parse(state.output)
        try {
            val saved =
                ctx.contentResolver.openInputStream(output)!!.use { BitmapFactory.decodeStream(it) }
            assertEquals(900, saved.width)
            assertEquals(600, saved.height)
            click("保存した結果を開く")
            find("保存した写真")
            find(ctx.getString(R.string.saved_photo_folder))
        } finally {
            ctx.contentResolver.delete(output, null, null)
        }
    }

    @Test
    fun sampleVideoContinuesBehindHomeAndProducesPlayableExport() {
        grantNotification()
        launch()
        click("動画サンプル")
        find("追跡する場所を選ぶ")
        screenshot("track")
        click("動画を解析する")
        await {
            ctx.getSystemService(android.app.NotificationManager::class.java)
                .activeNotifications
                .any {
                    it.notification.flags and android.app.Notification.FLAG_FOREGROUND_SERVICE != 0
                }
        }
        device.pressHome()
        if (
            InstrumentationRegistry.getArguments().getString("captureNotification") == "true" &&
                device.openNotification()
        ) {
            try {
                if (
                    device.wait(Until.hasObject(By.textContains("解析")), 8_000) &&
                        VideoStore(ctx).state().running
                )
                    screenshot("notification")
            } finally {
                device.pressBack()
            }
        }
        await(30 * 60_000L) {
            VideoStore(ctx).state().phase in listOf("ready", "error", "interrupted")
        }
        assertEquals("ready", VideoStore(ctx).state().phase)
        launch()
        click("前回の動画編集を開く")
        find("動画を書き出す")
        click("次のコマ ›")
        await { device.hasObject(By.textContains("2 / 36 コマ")) }
        find("追跡結果を確認")
        screenshot("review")
        click("連続プレビューで確認")
        find("追跡結果を再生")
        await { device.hasObject(By.textContains("/ 36 コマ")) }
        if (device.hasObject(By.text("一時停止"))) click("一時停止")
        screenshot("playback")
        click("このコマを修正する")
        find("追跡結果を確認")
        click("動画を書き出す")
        find("この内容で保存しますか？")
        click("書き出す")
        await(30_000) {
            VideoStore(ctx).state().phase in listOf("queued", "export", "done", "error")
        }
        val end = SystemClock.elapsedRealtime() + 20_000
        while (
            SystemClock.elapsedRealtime() < end &&
                !device.hasObject(By.text("動画を処理しています")) &&
                VideoStore(ctx).state().running
        ) SystemClock.sleep(100)
        if (device.hasObject(By.text("動画を処理しています"))) {
            // Prefer a progress screen that shows encoded frames when the encoder allows it.
            val until = SystemClock.elapsedRealtime() + 12_000
            val movie = VideoStore(ctx)
            while (
                movie.state().running &&
                    !device.hasObject(By.textContains("フレーム")) &&
                    SystemClock.elapsedRealtime() < until
            ) SystemClock.sleep(100)
            if (movie.state().running) screenshot("export")
        }
        device.pressHome()
        await { VideoStore(ctx).state().phase in listOf("done", "error", "interrupted") }
        val done = VideoStore(ctx).state()
        assertEquals(done.message, "done", done.phase)
        val uri = android.net.Uri.parse(done.output)
        try {
            val clip = Clips.inspect(ctx, uri)
            assertEquals(36, clip.times.size)
            assertNotNull(Clips.preview(ctx, uri, clip, 18))
            TestEvidence.write(ctx, "camera-export.mp4", "video/mp4") { output ->
                requireNotNull(ctx.contentResolver.openInputStream(uri)).use { it.copyTo(output) }
            }
            launch()
            click("前回の動画編集を開く")
            click("保存した動画を再生")
            find("保存した動画")
            await { device.hasObject(By.text("一時停止")) || device.hasObject(By.text("最初から再生")) }
            await { device.hasObject(By.text("最初から再生")) }
            screenshot("result")
        } finally {
            ctx.contentResolver.delete(uri, null, null)
        }
    }

    private fun withPickedSample(isVideo: Boolean, image: Bitmap? = null, edit: () -> Unit) {
        val type =
            when {
                isVideo -> "video/mp4"
                image != null -> "image/png"
                else -> "image/jpeg"
            }
        val sample = if (isVideo) "camera.mp4" else "studio.jpg"
        val token = "BKT${System.currentTimeMillis()%10_000_000}"
        val extension = if (image != null) "png" else sample.substringAfterLast('.')
        val display = "$token.$extension"
        val collection =
            if (isVideo) MediaStore.Video.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val vals =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, display)
                put(MediaStore.MediaColumns.MIME_TYPE, type)
                put(
                    MediaStore.MediaColumns.RELATIVE_PATH,
                    if (isVideo) "Movies/BokashiTests" else "Pictures/BokashiTests",
                )
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val input = requireNotNull(ctx.contentResolver.insert(collection, vals))
        try {
            ctx.contentResolver.openOutputStream(input)!!.use { out ->
                if (image != null) check(image.compress(Bitmap.CompressFormat.PNG, 100, out))
                else ctx.assets.open("sample/$sample").use { it.copyTo(out) }
            }
            vals.clear()
            vals.put(MediaStore.MediaColumns.IS_PENDING, 0)
            ctx.contentResolver.update(input, vals, null, null)
            launch()
            click("写真・動画を選ぶ")
            val file = By.text(display)
            if (!device.wait(Until.hasObject(file), 12_000)) {
                // The provider can replace both its search field and its rows while indexing.
                val search = By.res(java.util.regex.Pattern.compile(".*:id/option_menu_search"))
                val field = By.clazz(android.widget.EditText::class.java)
                await(timeout) {
                    try {
                        if (device.hasObject(file)) true
                        else {
                            val entry = device.findObject(field)
                            if (entry != null) {
                                if (entry.text != token) entry.text = token
                                device.pressEnter()
                                true
                            } else {
                                device.findObject(search)?.click()
                                false
                            }
                        }
                    } catch (_: StaleObjectException) {
                        false
                    }
                }
            }
            // DocumentsUI can replace a row after its thumbnail or provider metadata arrives.
            await(timeout) {
                try {
                    device.findObject(file)?.also { it.click() } != null
                } catch (_: StaleObjectException) {
                    false
                }
            }
            edit()
        } finally {
            ctx.contentResolver.delete(input, null, null)
        }
    }

    @Test
    fun pickAnImageFromSystemFilesAndEdit() =
        withPickedSample(false) {
            find("隠す場所を選ぶ")
            assertImportedWindowIsPrivate()
            val rect = device.findObject(By.desc("モザイク範囲の編集")).visibleBounds
            device.click(rect.centerX(), rect.centerY())
            assertTrue(device.wait(Until.hasObject(By.text("モザイク 1か所")), timeout))
        }

    @Test
    fun pickSmallFacesEnableDetailAndReopenTheDetectedPhoto() {
        grantNotification()
        val (image, _, _) = smallSubjectScene(ctx)
        try {
            withPickedSample(false, image) {
                val store = PhotoStore(ctx)
                val oldId = store.request()?.id
                val option = "小さい顔・人物も探す（時間がかかります）"
                click(option)
                click("自動検出")
                await(12 * 60_000L) { store.request()?.id != oldId && !store.state().running }
                assertEquals(store.state().message, "detected", store.state().phase)
                val request = requireNotNull(store.request())
                assertTrue(request.detail)
                assertEquals(4, request.kinds.count { it == "face" })
                assertFalse(request.people)
                launch()
                click("前回の写真編集を開く")
                assertTrue(find(option).isChecked)
                find("モザイク 4か所")
                assertImportedWindowIsPrivate()
            }
        } finally {
            image.recycle()
        }
    }

    @Test
    fun pickAVideoAddTwoAnchorsCancelAndRetry() {
        grantNotification()
        withPickedSample(true) {
            val store = VideoStore(ctx)
            find("追跡する場所を選ぶ")
            assertImportedWindowIsPrivate()
            click("顔を検出")
            await(30_000) { store.project()?.faces == false && store.project()?.smart == true }
            fun selectCamera(offset: Int) {
                find("追跡する場所を選ぶ")
                val r = device.findObject(By.desc("動画のモザイク範囲")).visibleBounds
                val scale = minOf(r.width() / 480f, r.height() / 320f)
                val x = r.centerX() - 240 * scale
                val y = r.centerY() - 160 * scale
                device.swipe(
                    (x + (43 + offset) * scale).toInt(),
                    (y + 107 * scale).toInt(),
                    (x + (168 + offset) * scale).toInt(),
                    (y + 194 * scale).toInt(),
                    15,
                )
            }
            selectCamera(0)
            await { store.project()?.anchors?.containsKey(0) == true }
            click("次のコマ ›")
            await { device.hasObject(By.textContains("2 / 36 コマ")) }
            selectCamera(6)
            await { store.project()?.anchors?.containsKey(1) == true }
            click("動画を解析する")
            click("処理をキャンセル")
            await { store.state().phase == "cancelled" }
            assertEquals(setOf(0, 1), store.project()?.anchors?.keys)
            click("手動枠の追跡にAIを使う")
            await(30_000) { store.project()?.smart == false }
            click("動画を解析する")
            await { store.state().phase in listOf("queued", "analysis", "ready", "error") }
            device.pressHome()
            await { store.state().phase in listOf("ready", "error", "interrupted") }
            assertEquals("ready", store.state().phase)
            val plan = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(36, plan.frames.size)
            assertTrue(plan.frames[1].boxes.isNotEmpty())
        }
    }
}
