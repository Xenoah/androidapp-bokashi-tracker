package jp.local.bokashi

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class LargePhotoTest {
    @Test
    fun oversizedFileNeedsAnApprovedSizeAndProducesASeparateRotatedMaskedPng() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val original = File(ctx.cacheDir, "48mp-chart-source.jpg")
        var output: Uri? = null
        try {
            inst.context.assets.open("large-chart.jpg").use { stream ->
                original.outputStream().use { stream.copyTo(it) }
            }
            val uri = Uri.fromFile(original)
            var observed: PhotoSize? = null
            val (preview, signature) =
                Pictures.checkedDecode(ctx, uri, true, null, onSourceSize = { observed = it })
            preview.recycle()
            val size = requireNotNull(observed)
            assertEquals(PhotoSize(6000, 8000), size)
            val approved = size.fit(Pictures.outputPixelBudget)
            assertNotEquals(size, approved)
            val box = Box(.40f, .40f, .60f, .60f)
            val store = PhotoStore(ctx)
            store.prepare(uri, listOf(box), 7, signature = signature)
            val refused = runCatching { store.export({}, { _, _ -> }) }
            refused.getOrNull()?.let { ctx.contentResolver.delete(it, null, null) }
            assertTrue(
                "Full-size export should require consent",
                refused.exceptionOrNull() is IllegalArgumentException,
            )
            store.prepare(uri, listOf(box), 7, signature = signature, outputSize = approved)
            val exported = store.export({}, { _, _ -> })
            output = exported
            assertNotEquals(uri, exported)
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            ctx.contentResolver.openInputStream(exported)!!.use {
                BitmapFactory.decodeStream(it, null, bounds)
            }
            assertEquals(approved.width, bounds.outWidth)
            assertEquals(approved.height, bounds.outHeight)
            val (after, digest) = Pictures.checkedDecode(ctx, uri, true, signature)
            after.recycle()
            assertEquals(signature, digest)
            // The host independently compares the rotated source, the saved grid and the outside.
            val report =
                JSONObject()
                    .put("sourceDisplayWidth", size.width)
                    .put("sourceDisplayHeight", size.height)
                    .put("outputWidth", bounds.outWidth)
                    .put("outputHeight", bounds.outHeight)
                    .put("sourceFileSha256AfterSave", digest)
                    .put(
                        "normalizedMask",
                        JSONArray(listOf(box.left, box.top, box.right, box.bottom)),
                    )
                    .put("unapprovedOriginalSizeRefused", true)
            TestEvidence.write(ctx, "large-file.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
            TestEvidence.write(ctx, "large-file-export.png", "image/png") { out ->
                ctx.contentResolver.openInputStream(exported)!!.use { it.copyTo(out) }
            }
        } finally {
            output?.let { ctx.contentResolver.delete(it, null, null) }
            original.delete()
        }
    }
}
