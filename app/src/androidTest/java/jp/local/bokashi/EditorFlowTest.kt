package jp.local.bokashi

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.json.JSONArray
import org.json.JSONObject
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

    private fun find(label: String) = device.findEditorLabel(label)

    private fun click(label: String) = device.pressEditorLabel(inst, label)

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

    private fun showPhotoCanvas() {
        // A vertical UiAutomator gesture across the image adds or moves a mask. Scroll the
        // surrounding editor itself to return from its detection summary to the image.
        fun container(node: AccessibilityNodeInfo?): AccessibilityNodeInfo? {
            if (node == null || node.isScrollable) return node
            for (i in 0 until node.childCount) {
                container(node.getChild(i))?.let { return it }
            }
            return null
        }
        val content = container(inst.uiAutomation.rootInActiveWindow)
        for (page in 1..12) {
            if (device.hasObject(By.text("隠す場所を選ぶ"))) return
            if (content?.performAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD) != true) break
            SystemClock.sleep(180)
        }
        find("隠す場所を選ぶ")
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
        device.findEditorLabel("顔 2件・全身 2件", contains = true)
        showPhotoCanvas()
        val view = requireNotNull(device.findObject(By.desc("モザイク範囲の編集")))
        val r = view.visibleBounds
        // Add a manual region to the background between the two people.
        device.swipe(r.centerX() - 12, r.centerY() - 12, r.centerX() + 18, r.centerY() + 18, 12)
        find("モザイク 5か所")
        showPhotoCanvas()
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
            find(ctx.getString(R.string.saved_photo_size, 900, 600))
            screenshot("photo-result")
        } finally {
            ctx.contentResolver.delete(output, null, null)
        }
    }

    @Test
    fun cancelBackgroundAnalysisUsingItsOngoingNotification() {
        grantNotification()
        val store = VideoStore(ctx)
        val clip = java.io.File(ctx.cacheDir, "notification-camera.mp4")
        inst.context.assets.open("long-camera.mp4").use { input ->
            clip.outputStream().use(input::copyTo)
        }
        try {
            val project = store.create(android.net.Uri.fromFile(clip), false).copy(
                smart = false,
                anchors = mapOf(0 to Anchor(listOf(Box(.09f, .33f, .35f, .61f)), false)),
            )
            store.save(project)
            inst.startActivitySync(
                Intent(ctx, MainActivity::class.java)
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
            )
            val manager = ctx.getSystemService(android.app.NotificationManager::class.java)
            manager.cancelAll()
            MediaJob.start(ctx, "analysis")
            fun ongoing() = manager.activeNotifications.firstOrNull {
                it.notification.flags and android.app.Notification.FLAG_FOREGROUND_SERVICE != 0 &&
                    it.notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)
                        ?.contains("動画を解析中") == true
            }
            await { ongoing() != null }
            device.pressHome()
            val notification = requireNotNull(ongoing()).notification
            val progress = notification.extras.getCharSequence(android.app.Notification.EXTRA_TEXT)
            val cancelAction = notification.actions.single { it.title.toString() == "キャンセル" }
            cancelAction.actionIntent.send()
            await { store.state().phase == "cancelled" }
            assertEquals(project.id, store.project()?.id)
            assertEquals("", store.state().output)
            TestEvidence.write(ctx, "notification-result.json", "application/json") {
                it.write(JSONObject().put("home_pressed", true).put("notification_text", progress.toString())
                    .put("notification_cancel_action_sent", true).put("edit_retained", true)
                    .put("published_output", false).toString(2).toByteArray())
            }
        } finally {
            if (MediaJob.active) {
                MediaJob.interrupt()
                await { !MediaJob.active }
            }
            device.pressBack()
            clip.delete()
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

    private fun withPickedSample(
        isVideo: Boolean,
        image: Bitmap? = null,
        testAsset: String? = null,
        automaticFaces: Boolean = false,
        edit: () -> Unit,
    ) {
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
        java.io
            .Closeable { ctx.contentResolver.delete(input, null, null) }
            .use {
                ctx.contentResolver.openOutputStream(input)!!.use { out ->
                    if (image != null) check(image.compress(Bitmap.CompressFormat.PNG, 100, out))
                    else if (testAsset != null)
                        inst.context.assets.open(testAsset).use { it.copyTo(out) }
                    else ctx.assets.open("sample/$sample").use { it.copyTo(out) }
                }
                vals.clear()
                vals.put(MediaStore.MediaColumns.IS_PENDING, 0)
                ctx.contentResolver.update(input, vals, null, null)
                val pickButton = if (automaticFaces) "写真・動画を選ぶ" else "手動で範囲を指定"
                launch()
                if (automaticFaces && !isVideo) screenshot("auto-face-home")
                click(pickButton)
                val picker = By.pkg(java.util.regex.Pattern.compile(".*documentsui"))
                if (!device.wait(Until.hasObject(picker), 8_000) &&
                    device.currentPackageName == ctx.packageName &&
                    device.hasObject(By.text("写真・動画を選ぶ"))
                ) {
                    // A restored job can redraw the launcher while the first tap is in flight.
                    click(pickButton)
                }
                assertTrue("Androidのファイル選択画面を開けませんでした", device.wait(Until.hasObject(picker), timeout))
                val file = By.text(display)
                // A just-published MediaStore row may not have entered DocumentsUI's Recent
                // or Search index. The folder path is available as soon as the file is published.
                if (InstrumentationRegistry.getArguments().getString("preferFolder") == "true" ||
                    !device.wait(Until.hasObject(file), 12_000)) {
                    try {
                        device.browseFixtureFolder(ctx, isVideo, display)
                    } catch (failure: Exception) {
                        if (InstrumentationRegistry.getArguments().getString("capturePickedMovie") == "true") {
                            TestEvidence.write(ctx, "picker-diagnostic.xml", "application/xml") { device.dumpWindowHierarchy(it) }
                            screenshot("picker-diagnostic")
                        }
                        throw failure
                    }
                }
                if (isVideo && InstrumentationRegistry.getArguments().getString("capturePickedMovie") == "true")
                    screenshot("system-video-picker")
                // DocumentsUI can replace a row after its thumbnail or provider metadata arrives.
                await(timeout) {
                    try {
                        device.findObject(file)?.also { it.click() } != null
                    } catch (_: StaleObjectException) {
                        false
                    }
                }
                if (testAsset == "large-chart.jpg") noteLargePhotoStage("document selected")
                edit()
            }
    }

    @Test
    fun pickAnImageFromSystemFilesAndEdit() =
        withPickedSample(false) {
            find("隠す場所を選ぶ")
            assertImportedWindowIsPrivate()
            val rect = device.findObject(By.desc("モザイク範囲の編集")).visibleBounds
            device.click(rect.centerX(), rect.centerY())
            find("モザイク 1か所")
        }

    @Test
    fun pickedPhotoAutomaticallyMosaicsBothFacesInTheSavedPng() {
        grantNotification()
        val store = PhotoStore(ctx)
        val previousId = store.request()?.id
        withPickedSample(false, automaticFaces = true) {
            await(10 * 60_000L) {
                val id = store.request()?.id
                id != null && id != previousId && store.state().phase in listOf("detected", "error")
            }
            assertEquals("detected", store.state().phase)
            device.findEditorLabel("顔 2件・全身 0件", contains = true)
            assertImportedWindowIsPrivate()
            showPhotoCanvas()
            TestEvidence.recordGeneratedEditor("auto-face-editor.png")
            assertEquals(listOf("face", "face"), requireNotNull(store.request()).kinds)
            assertEquals("", store.state().output)
            click("加工した写真を保存")
            await { store.state().phase in listOf("done", "error") }
            assertEquals("done", store.state().phase)
            val uri = android.net.Uri.parse(store.state().output)
            try {
                val saved = ctx.contentResolver.openInputStream(uri)!!.use { requireNotNull(BitmapFactory.decodeStream(it)) }
                val original = ctx.assets.open("sample/studio.jpg").use { requireNotNull(BitmapFactory.decodeStream(it)) }
                try {
                    assertEquals(original.width, saved.width)
                    assertEquals(original.height, saved.height)
                    val changed = listOf(.253f to .175f, .74f to .15f).map { (cx, cy) ->
                        val x = (cx * saved.width).toInt()
                        val y = (cy * saved.height).toInt()
                        (-5..5).sumOf { dy -> (-5..5).count { dx ->
                            original.getPixel(x + dx, y + dy) != saved.getPixel(x + dx, y + dy)
                        } }
                    }
                    assertTrue("faces: $changed", changed.all { it > 60 })
                    assertEquals(original.getPixel(10, 10), saved.getPixel(10, 10))
                    TestEvidence.write(ctx, "auto-face-output.png", "image/png") { out ->
                        requireNotNull(ctx.contentResolver.openInputStream(uri)).use { it.copyTo(out) }
                    }
                    TestEvidence.write(ctx, "auto-face-pixels.json", "application/json") { out ->
                        out.write(JSONObject().put("face_pixels_changed_out_of_121", JSONArray(changed))
                            .put("background_reference_unchanged", true).put("output_before_save", false)
                            .toString().toByteArray())
                    }
                } finally { original.recycle(); saved.recycle() }
            } finally { ctx.contentResolver.delete(uri, null, null) }
        }
    }

    private fun noteLargePhotoStage(stage: String) {
        inst.sendStatus(2, android.os.Bundle().apply { putString("largePhotoStage", stage) })
    }

    @Test
    fun pickLargeRotatedPhotoAndApproveTheDisplayedExportSize() {
        grantNotification()
        noteLargePhotoStage("opening system file picker")
        withPickedSample(false, testAsset = "large-chart.jpg") {
            find("隠す場所を選ぶ")
            noteLargePhotoStage("48 MP document preview opened")
            assertImportedWindowIsPrivate()
            val rect = device.findObject(By.desc("モザイク範囲の編集")).visibleBounds
            device.click(rect.centerX(), rect.centerY())
            find("モザイク 1か所")
            val store = PhotoStore(ctx)
            val prior = store.request()?.id
            val before = store.state().output
            val expected = PhotoSize(6000, 8000).fit(Pictures.outputPixelBudget)
            click("加工した写真を保存")
            find("写真の保存サイズ")
            noteLargePhotoStage("export size prompt shown")
            assertTrue(device.hasObject(By.textContains("6000 × 8000")))
            assertTrue(device.hasObject(By.textContains("${expected.width} × ${expected.height}")))
            click("編集に戻る")
            find("モザイク 1か所")
            assertEquals(prior, store.request()?.id)
            assertEquals(before, store.state().output)
            click("加工した写真を保存")
            click("縮小して保存")
            noteLargePhotoStage("reduced export approved")
            await {
                store.request()?.id != prior &&
                    store.state().phase in setOf("done", "error", "interrupted")
            }
            val state = store.state()
            assertEquals(state.message, "done", state.phase)
            val request = requireNotNull(store.request())
            assertEquals(expected, request.outputSize)
            noteLargePhotoStage("PNG published")
            val output = android.net.Uri.parse(state.output)
            try {
                val source = requireNotNull(request.uri)
                assertNotEquals(source, output)
                val original = Pictures.checkedDecode(ctx, source, true, request.signature).first
                val encoded = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                ctx.contentResolver.openInputStream(output)!!.use {
                    BitmapFactory.decodeStream(it, null, encoded)
                }
                assertEquals(expected.width, encoded.outWidth)
                assertEquals(expected.height, encoded.outHeight)
                val reduced = Pictures.decode(ctx, output, true)
                try {
                    assertEquals(original.width, reduced.width)
                    assertEquals(original.height, reduced.height)
                    val topLeft = reduced.getPixel(reduced.width / 12, reduced.height / 12)
                    val topRight = reduced.getPixel(reduced.width * 11 / 12, reduced.height / 12)
                    assertTrue(
                        android.graphics.Color.red(topLeft) > 175 &&
                            android.graphics.Color.blue(topLeft) < 90
                    )
                    assertTrue(
                        android.graphics.Color.blue(topRight) > 155 &&
                            android.graphics.Color.red(topRight) < 90
                    )
                    val region =
                        Pictures.pixels(request.boxes.single(), reduced.width, reduced.height)
                    var inside = 0L
                    var count = 0
                    for (y in region.top + 2 until region.bottom - 2 step 2) for (x in
                        region.left + 2 until region.right - 2 step 2) {
                        inside +=
                            kotlin.math.abs(
                                android.graphics.Color.green(original.getPixel(x, y)) -
                                    android.graphics.Color.green(reduced.getPixel(x, y))
                            )
                        count++
                    }
                    val mae = inside.toDouble() / count
                    assertTrue("mask MAE=$mae", mae > 35)
                    val report =
                        JSONObject()
                            .put("sourceDisplayWidth", 6000)
                            .put("sourceDisplayHeight", 8000)
                            .put("outputWidth", encoded.outWidth)
                            .put("outputHeight", encoded.outHeight)
                            .put("memoryClassBytes", Runtime.getRuntime().maxMemory())
                            .put("sourceFileSha256AfterSave", request.signature)
                            .put(
                                "normalizedMask",
                                request.boxes.single().let {
                                    JSONArray(listOf(it.left, it.top, it.right, it.bottom))
                                },
                            )
                            .put("maskGreenChannelMAE", mae)
                            .put("sampledPixels", count)
                    TestEvidence.write(ctx, "large-photo.json", "application/json") {
                        it.write(report.toString(2).toByteArray())
                    }
                    TestEvidence.write(ctx, "large-export.png", "image/png") { stream ->
                        ctx.contentResolver.openInputStream(output)!!.use { it.copyTo(stream) }
                    }
                } finally {
                    original.recycle()
                    reduced.recycle()
                }
                click("保存した結果を開く")
                find("保存した写真")
                find(ctx.getString(R.string.saved_photo_size, expected.width, expected.height))
                assertImportedWindowIsPrivate()
            } finally {
                ctx.contentResolver.delete(output, null, null)
            }
        }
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
    fun pickedClipWithAConsistentlyMissedFaceRequiresAnExplicitFirstFrameReview() {
        grantNotification()
        withPickedSample(true, testAsset = "persistently-small-face.mp4") {
            val store = VideoStore(ctx)
            find("追跡する場所を選ぶ")
            assertImportedWindowIsPrivate()
            click("動画を解析する")
            await { store.state().phase in listOf("ready", "error") }
            val plan = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(List(6) { 1 }, plan.frames.map { it.boxes.size })
            val allowed = find("動画を書き出す").isEnabled
            if (allowed) {
                // Negative control on an older signed app. Only a generated test clip is copied.
                click("動画を書き出す")
                click("書き出す")
                await { store.state().phase in listOf("done", "error") }
                assertEquals("done", store.state().phase)
                val output = android.net.Uri.parse(store.state().output)
                try {
                    TestEvidence.write(ctx, "minimum-faces-unreviewed.mp4", "video/mp4") { stream ->
                        requireNotNull(ctx.contentResolver.openInputStream(output)).use { it.copyTo(stream) }
                    }
                } finally {
                    ctx.contentResolver.delete(output, null, null)
                }
            }
            val report = JSONObject().put("unchecked_export_blocked", !allowed)
                .put("gaps", JSONArray(plan.gaps))
                .put("frames", JSONArray(plan.frames.map { frame ->
                    JSONObject().put("boxes", JSONArray(frame.boxes.map { listOf(it.left, it.top, it.right, it.bottom) }))
                }))
            TestEvidence.write(ctx, "minimum-control.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
            assertFalse("自動検出の先頭コマの確認が必要です", allowed)
            find("このコマの検出範囲を確認")
        }
    }

    @Test
    fun pickTwoFaceClipAndCoverTheFramesBeforeTheSecondDetection() {
        grantNotification()
        val previousId = VideoStore(ctx).project()?.id
        withPickedSample(true, testAsset = "initial-faces.mp4", automaticFaces = true) {
            val store = VideoStore(ctx)
            await { store.project()?.id != previousId && store.state().phase in listOf("ready", "error") }
            find("追跡結果を確認")
            assertImportedWindowIsPrivate()
            TestEvidence.recordGeneratedEditor("auto-face-video.png")
            assertEquals("", store.state().output)
            val plan = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(listOf(0, 1, 2), plan.gaps)
            assertFalse(find("動画を書き出す").isEnabled)
            device.findEditorLabel("後のコマで顔の候補が増えています", contains = true)
            click("後の検出コマを見る")
            device.findEditorLabel("4 / 6 コマ", contains = true)
            click("このコマから対象が登場")
            find("このコマが登場位置ですか？")
            click("戻る")
            click("要確認区間へ　1件")
            device.findEditorLabel("1 / 6 コマ", contains = true)
            click("要確認区間の全コマを全面モザイク")
            assertFalse(find("動画を書き出す").isEnabled)
            click("このコマの検出範囲を確認")
            click("範囲を確認した")
            assertTrue(find("動画を書き出す").isEnabled)
            click("動画を書き出す")
            device.findEditorLabel("全面モザイク 3コマ", contains = true)
            click("書き出す")
            await { store.state().phase in listOf("done", "error") }
            assertEquals("done", store.state().phase)
            val result = android.net.Uri.parse(store.state().output)
            try {
                TestEvidence.write(ctx, "picked-auto-faces.mp4", "video/mp4") { out ->
                    requireNotNull(ctx.contentResolver.openInputStream(result)).use { it.copyTo(out) }
                }
                assertEquals(6, Clips.inspect(ctx, result).times.size)
                click("保存した動画を再生")
                find("保存した動画")
            } finally {
                ctx.contentResolver.delete(result, null, null)
            }
        }
    }

    @Test fun followTurningHeadFromTheFirstRearViewThroughTheLastAndSave() {
        grantNotification()
        val store = VideoStore(ctx)
        val before = store.project()?.id
        withPickedSample(true, testAsset = "turnaround.mp4", automaticFaces = true) {
            await(12 * 60_000L) { store.project()?.id != before && store.state().phase == "ready" }
            val ordinary = requireNotNull(store.plan(requireNotNull(store.project())))
            assertTrue(0 in ordinary.gaps && ordinary.frames[0].boxes.isEmpty())
            assertTrue(ordinary.frames[3].boxes.isNotEmpty())
            click("後ろ向きの頭も追跡")
            await { store.project()?.turnHeads == true && store.state().phase == "idle" }
            click("動画を解析する")
            await(20 * 60_000L) { store.state().phase in listOf("ready", "error") }
            assertEquals(store.state().message, "ready", store.state().phase)
            val plan = requireNotNull(store.plan(requireNotNull(store.project())))
            val rows = JSONArray()
            for ((i, mark) in plan.frames.withIndex()) {
                rows.put(JSONObject().put("frame", i).put("issue", mark.issue).put("boxes",
                    JSONArray(mark.boxes.map { listOf(it.left, it.top, it.right, it.bottom) })))
            }
            TestEvidence.write(ctx, "turnaround-frames.json", "application/json") { stream ->
                stream.write(JSONObject().put("baseline_gaps", JSONArray(ordinary.gaps))
                    .put("frames", rows).toString(2).toByteArray())
            }
            assertEquals(rows.toString(), emptyList<Int>(), plan.gaps)
            assertEquals(13, plan.frames.size)
            for ((i, mark) in plan.frames.withIndex()) {
                val x = (141 + 9*i) / 480f
                assertTrue("head at frame $i", mark.boxes.any { it.contains(x, 35f/320) })
                assertFalse("lower body at frame $i", mark.boxes.any { it.contains(x, .75f) })
            }
            assertEquals("", store.state().output)
            assertFalse(find("動画を書き出す").isEnabled)
            click("このコマの検出範囲を確認")
            click("範囲を確認した")
            device.findEditorLabel("後ろ向きの頭も追跡")
            TestEvidence.recordGeneratedEditor("turnaround-setting.png")
            click("連続プレビューで確認")
            find("追跡結果を再生")
            await { device.hasObject(By.text("最初から再生")) }
            TestEvidence.recordGeneratedEditor("turnaround-rear-preview.png")
            click("編集に戻る")
            click("動画を書き出す")
            device.findEditorLabel("全面モザイク 0コマ", contains = true)
            click("書き出す")
            await { store.state().phase in listOf("done", "error") }
            assertEquals(store.state().message, "done", store.state().phase)
            val output = android.net.Uri.parse(store.state().output)
            try {
                TestEvidence.write(ctx, "turnaround-saved.mp4", "video/mp4") { stream ->
                    requireNotNull(ctx.contentResolver.openInputStream(output)).use { it.copyTo(stream) }
                }
                click("保存した動画を再生")
                find("保存した動画")
            } finally { ctx.contentResolver.delete(output, null, null) }
        }
    }

    @Test fun correctThreeInitialFramesWithOneOutline() = exerciseInterval(false)

    @Test fun leaveAnOcclusionForReviewAndCoverOnlyTheUnresolvedSpan() = exerciseInterval(true)

    private fun exerciseInterval(occlusion: Boolean) {
        grantNotification()
        val store = VideoStore(ctx)
        val previousId = store.project()?.id
        val name = if (occlusion) "interval-occlusion" else "interval-both-directions"
        withPickedSample(true, testAsset = if (occlusion) "interval-occlusion.mp4" else "initial-faces.mp4", automaticFaces = true) {
            await(12 * 60_000L) {
                val id = store.project()?.id
                id != null && previousId != id && store.state().phase == "ready"
            }
            find("追跡結果を確認")
            val initial = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(listOf(0..2), initial.ranges)
            click("後の検出コマを見る")
            device.findEditorLabel("4 / 6 コマ", contains = true)
            val bar = device.findObject(By.descContains("要確認のタイムライン")).visibleBounds
            device.click(bar.left + bar.width()/5, bar.centerY())
            device.findEditorLabel("1 / 6 コマ", contains = true)
            if (!occlusion) {
                click("次のコマ ›")
                device.findEditorLabel("2 / 6 コマ", contains = true)
            }
            TestEvidence.recordGeneratedEditor("$name-timeline.png")
            click("この区間の対象を囲む")
            device.findEditorLabel("このコマの対象を一度囲んでください", contains = true)
            val rect = device.findObject(By.desc("動画のモザイク範囲")).visibleBounds
            val scale = minOf(rect.width()/480f, rect.height()/320f)
            val x = rect.centerX() - 240*scale
            val y = rect.centerY() - 160*scale
            // One gesture around the first participant's small face, in the generated 480 x 320 source.
            device.swipe((x+106*scale).toInt(), (y+120*scale).toInt(),
                (x+135*scale).toInt(), (y+151*scale).toInt(), 22)
            find("区間の枠を確認")
            val button = find("この範囲の枠を確定")
            await { runCatching { button.isEnabled }.getOrDefault(false) }
            val count = if (occlusion) 1 else 3
            device.findEditorLabel("3コマ中 ${count}コマに枠を追加", contains = true)
            if (occlusion) device.findEditorLabel("2コマは要確認のまま", contains = true)
            TestEvidence.recordGeneratedEditor("$name-proposal.png")
            assertEquals(initial, store.plan(requireNotNull(store.project())))
            click("この範囲の枠を確定")
            await {
                for (heading in listOf("プレビューできませんでした", "処理できませんでした")) {
                    if (device.hasObject(By.text(heading))) {
                        val message = device.findObject(By.res("android", "message"))?.text
                        throw AssertionError("$heading　$message")
                    }
                }
                store.plan(requireNotNull(store.project()))?.editedSpans?.isNotEmpty() == true
            }
            try {
                find("直前の区間修正を取り消す")
            } catch (failure: AssertionError) {
                val labels = device.findObjects(By.clazz("android.widget.TextView")).map { it.text }
                throw AssertionError("区間確定後の画面 $labels。動画の状態 ${store.state().phase}", failure)
            }
            val corrected = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(if (occlusion) listOf(1..2) else emptyList<IntRange>(), corrected.ranges)
            assertTrue(corrected.frames[0].boxes.size == initial.frames[0].boxes.size + 1)
            for (i in initial.frames.indices) {
                assertTrue(corrected.frames[i].boxes.containsAll(initial.frames[i].boxes))
                if (i < count) assertTrue(corrected.frames[i].boxes.last().contains(.25f, .42f))
                else assertEquals(initial.frames[i], corrected.frames[i])
            }
            assertEquals("", store.state().output)
            if (!occlusion) {
                launch()
                click("前回の動画編集を開く")
                find("追跡結果を確認")
                assertEquals(corrected, store.plan(requireNotNull(store.project())))
                click("連続プレビューで確認")
                find("追跡結果を再生")
                click("編集に戻る")
            }
            assertFalse(find("動画を書き出す").isEnabled)
            if (occlusion) {
                click("要確認区間へ　1件")
                device.findEditorLabel("2 / 6 コマ", contains = true)
                TestEvidence.recordGeneratedEditor("$name-unresolved.png")
                click("この区間だけ全面モザイク")
                click("区間全体を隠す")
                await { store.plan(requireNotNull(store.project()))?.ranges?.isEmpty() == true }
                click("自動検出の先頭コマへ")
            }
            click("このコマの検出範囲を確認")
            click("範囲を確認した")
            val finalPlan = requireNotNull(store.plan(requireNotNull(store.project())))
            assertTrue(finalPlan.ranges.isEmpty())
            assertFalse(requireNotNull(store.project()).coverGaps)
            val full = finalPlan.frames.indices.filter { fullFrame in finalPlan.frames[it].boxes }
            assertEquals(if (occlusion) listOf(1,2) else emptyList<Int>(), full)
            click("動画を書き出す")
            device.findEditorLabel("全面モザイク ${full.size}コマ", contains = true)
            click("書き出す")
            await { store.state().phase in listOf("done", "error") }
            assertEquals("done", store.state().phase)
            val result = android.net.Uri.parse(store.state().output)
            try {
                TestEvidence.write(ctx, "$name.mp4", "video/mp4") { out ->
                    requireNotNull(ctx.contentResolver.openInputStream(result)).use { it.copyTo(out) }
                }
                click("保存した動画を再生")
                find("保存した動画")
                val record = JSONObject().put("outline_gestures",1).put("seed_frame",if (occlusion) 0 else 1)
                    .put("initial_gaps", JSONArray(initial.gaps)).put("after_outline_gaps", JSONArray(corrected.gaps))
                    .put("confirmed_track", JSONArray(listOf(0,count-1))).put("full_frames", JSONArray(full))
                    .put("final_gaps", JSONArray(finalPlan.gaps)).put("export_blocked_until_review",true)
                    .put("original_masks_preserved",true).put("saved_and_opened_in_player",true)
                TestEvidence.write(ctx, "$name.json","application/json") { it.write(record.toString(2).toByteArray()) }
            } finally { ctx.contentResolver.delete(result, null, null) }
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
            val aiAvailable = ObjectTracks.supportsVit(ctx)
            if (!aiAvailable) find("このエミュレータでは手動枠に軽量追跡を使います。")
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
            if (aiAvailable) {
                click("手動枠の追跡にAIを使う")
                await(30_000) { store.project()?.smart == false }
            }
            click("動画を解析する")
            await { store.state().phase in listOf("queued", "analysis", "ready", "error") }
            device.pressHome()
            await { store.state().phase in listOf("ready", "error", "interrupted") }
            assertEquals("ready", store.state().phase)
            val plan = requireNotNull(store.plan(requireNotNull(store.project())))
            assertEquals(36, plan.frames.size)
            assertTrue(plan.frames[1].boxes.isNotEmpty())
            launch()
            click("前回の動画編集を開く")
            find("追跡結果を確認")
            if (plan.ranges.isNotEmpty()) click("要確認区間の全コマを全面モザイク")
            click("動画を書き出す")
            click("書き出す")
            await { store.state().phase in listOf("done", "error", "interrupted") }
            assertEquals(store.state().message, "done", store.state().phase)
            val saved = android.net.Uri.parse(store.state().output)
            try {
                assertEquals(36, Clips.inspect(ctx, saved).times.size)
                TestEvidence.write(ctx, "picked-camera-export.mp4", "video/mp4") { out ->
                    requireNotNull(ctx.contentResolver.openInputStream(saved)).use { it.copyTo(out) }
                }
                click("保存した動画を再生")
                find("保存した動画")
                await { device.hasObject(By.text("最初から再生")) }
            } finally {
                ctx.contentResolver.delete(saved, null, null)
            }
        }
    }
}
