package jp.local.bokashi

import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.os.Build
import android.os.SystemClock
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.*
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class EditorFlowTest {
    private val inst=InstrumentationRegistry.getInstrumentation()
    private val ctx:Context get()=inst.targetContext
    private val device=UiDevice.getInstance(inst)
    private val timeout=120_000L
    private fun await(predicate:()->Boolean) {
        val end=SystemClock.elapsedRealtime()+timeout*3
        while(!predicate()) {
            if(SystemClock.elapsedRealtime()>end) throw AssertionError("画面またはジョブの待機時間を超えました")
            SystemClock.sleep(250)
        }
    }
    private fun launch() {
        ctx.startActivity(Intent(ctx,MainActivity::class.java).setAction(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK))
        assertTrue(device.wait(Until.hasObject(By.text("写真・動画を選ぶ")),timeout))
    }
    private fun find(label:String):UiObject2 {
        device.findObject(By.text(label))?.let { return it }
        val scroll=UiScrollable(UiSelector().scrollable(true))
        if(scroll.exists()) scroll.scrollTextIntoView(label)
        return requireNotNull(device.wait(Until.findObject(By.text(label)),timeout)) { label }
    }
    private fun click(label:String) { find(label).click() }
    private fun screenshot(name:String) {
        val dir=File(ctx.getExternalFilesDir(null),"test-screenshots").apply { mkdirs() }
        assertTrue(device.takeScreenshot(File(dir,"$name.png")))
    }
    private fun grantNotification() {
        if(Build.VERSION.SDK_INT>=33) {
            inst.uiAutomation.grantRuntimePermission(ctx.packageName,android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }
    @Test fun samplePhotoDetectEditAndSave() {
        grantNotification();launch()
        screenshot("home")
        click("写真サンプル")
        find("全身").click()
        click("自動検出")
        assertTrue(device.wait(Until.hasObject(By.textContains("顔 2件・全身 2件")),timeout*3))
        val view=requireNotNull(device.findObject(By.desc("モザイク範囲の編集")))
        val r=view.visibleBounds
        // Add a manual region to the background between the two people.
        device.swipe(r.centerX()-12,r.centerY()-12,r.centerX()+18,r.centerY()+18,12)
        assertTrue(device.wait(Until.hasObject(By.text("モザイク 5か所")),timeout))
        screenshot("photo")
        click("加工した写真を保存")
        await { PhotoStore(ctx).state().phase=="done" }
        val state=PhotoStore(ctx).state()
        val output=android.net.Uri.parse(state.output)
        try {
            val saved=ctx.contentResolver.openInputStream(output)!!.use { BitmapFactory.decodeStream(it) }
            assertEquals(900,saved.width);assertEquals(600,saved.height)
            find("保存した結果を開く")
        } finally { ctx.contentResolver.delete(output,null,null) }
    }
    @Test fun sampleVideoContinuesBehindHomeAndProducesPlayableExport() {
        grantNotification();launch();click("動画サンプル")
        find("動画を解析する")
        screenshot("track")
        click("動画を解析する");device.pressHome()
        await { VideoStore(ctx).state().phase in listOf("ready","error","interrupted") }
        assertEquals("ready",VideoStore(ctx).state().phase)
        launch();click("前回の動画編集を開く")
        find("動画を書き出す")
        click("次のコマ ›")
        await { device.hasObject(By.textContains("2 / 36 コマ")) }
        screenshot("review")
        click("動画を書き出す");click("書き出す")
        val end=SystemClock.elapsedRealtime()+20_000
        while(SystemClock.elapsedRealtime()<end && !device.hasObject(By.text("動画を処理しています")) && VideoStore(ctx).state().running)
            SystemClock.sleep(100)
        if(device.hasObject(By.text("動画を処理しています"))) screenshot("export")
        device.pressHome()
        await { VideoStore(ctx).state().phase in listOf("done","error","interrupted") }
        val done=VideoStore(ctx).state()
        assertEquals(done.message,"done",done.phase)
        val uri=android.net.Uri.parse(done.output)
        try {
            val clip=Clips.inspect(ctx,uri)
            assertEquals(36,clip.times.size)
            assertNotNull(Clips.preview(ctx,uri,clip,18))
        } finally { ctx.contentResolver.delete(uri,null,null) }
    }
    @Test fun pickAnImageFromSystemFilesAndEdit() {
        val display="Bokashi-fixture-${System.currentTimeMillis()}.jpg"
        val vals=ContentValues().apply {
            put(MediaStore.Images.Media.DISPLAY_NAME,display);put(MediaStore.Images.Media.MIME_TYPE,"image/jpeg")
            put(MediaStore.Images.Media.RELATIVE_PATH,"Pictures/BokashiTests");put(MediaStore.Images.Media.IS_PENDING,1)
        }
        val input=ctx.contentResolver.insert(MediaStore.Images.Media.EXTERNAL_CONTENT_URI,vals)!!
        try {
            ctx.contentResolver.openOutputStream(input)!!.use { out -> ctx.assets.open("sample/studio.jpg").use { it.copyTo(out) } }
            vals.clear();vals.put(MediaStore.Images.Media.IS_PENDING,0)
            ctx.contentResolver.update(input,vals,null,null)
            launch();click("写真・動画を選ぶ")
            val target=device.wait(Until.findObject(By.text(display)),timeout)
                ?: device.wait(Until.findObject(By.descContains(display)),10_000)
            requireNotNull(target) { "システムのファイル選択に試験素材が見つかりません" }.click()
            assertTrue(device.wait(Until.hasObject(By.text("隠す場所を選ぶ")),timeout))
            val rect=device.findObject(By.desc("モザイク範囲の編集")).visibleBounds
            device.click(rect.centerX(),rect.centerY())
            assertTrue(device.wait(Until.hasObject(By.text("モザイク 1か所")),timeout))
        } finally { ctx.contentResolver.delete(input,null,null) }
    }
}
