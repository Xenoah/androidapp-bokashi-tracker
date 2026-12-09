package jp.local.bokashi

import android.content.ContentValues
import android.graphics.Bitmap
import android.graphics.Canvas
import android.view.WindowManager
import androidx.test.runner.lifecycle.ActivityLifecycleMonitorRegistry
import androidx.test.runner.lifecycle.Stage
import android.content.Context
import android.provider.MediaStore
import androidx.test.platform.app.InstrumentationRegistry
import java.io.OutputStream

internal object TestEvidence {
    // Read the live decor in the signed test process. FLAG_SECURE stays on for real imports.
    fun recordGeneratedEditor(name: String) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        var image: Bitmap? = null
        inst.runOnMainSync {
            val activity = ActivityLifecycleMonitorRegistry.getInstance().getActivitiesInStage(Stage.RESUMED).single()
            check(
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
                check(rendered.compress(Bitmap.CompressFormat.PNG, 100, output))
            }
        } finally {
            rendered.recycle()
        }
    }

    /** Test APK only. The callers below use bundled, originally generated media. */
    fun write(ctx: Context, name: String, mime: String, write: (OutputStream) -> Unit) {
        val run = InstrumentationRegistry.getArguments().getString("evidenceRun") ?: return
        require(run.matches(Regex("[A-Za-z0-9_-]{1,40}")))
        val resolver = ctx.contentResolver
        val vals =
            ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, name)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "Download/BokashiTests/$run")
                put(MediaStore.MediaColumns.IS_PENDING, 1)
            }
        val uri = requireNotNull(resolver.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, vals))
        try {
            requireNotNull(resolver.openOutputStream(uri)).use(write)
            vals.clear()
            vals.put(MediaStore.MediaColumns.IS_PENDING, 0)
            check(resolver.update(uri, vals, null, null) == 1)
        } catch (e: Throwable) {
            resolver.delete(uri, null, null)
            throw e
        }
    }
}
