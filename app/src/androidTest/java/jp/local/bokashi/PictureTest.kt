package jp.local.bokashi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Color
import android.provider.MediaStore
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class PictureTest {
    @Test
    fun publishedPngContainsBakedBlocksAndPreservesOutside() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val src = Bitmap.createBitmap(160, 96, Bitmap.Config.ARGB_8888)
        for (y in 0 until src.height) for (x in 0 until src.width) src.setPixel(
            x,
            y,
            Color.rgb(x, y, (x * 3 + y) % 256),
        )
        val b = Box(.25f, .25f, .75f, .75f)
        val masked = Pictures.render(src, listOf(b), 8)
        val uri = Pictures.saveImage(ctx, masked)
        try {
            val dst =
                ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
            assertEquals(src.width, dst.width)
            val affected = Pictures.pixels(b, src.width, src.height)
            val colors = mutableSetOf<Int>()
            var changed = 0
            for (y in 0 until src.height) for (x in 0 until src.width) {
                val rgb = dst.getPixel(x, y)
                if (affected.contains(x, y)) {
                    colors.add(rgb)
                    if (rgb != src.getPixel(x, y)) changed++
                } else assertEquals(src.getPixel(x, y), rgb)
            }
            assertTrue(changed > 3500)
            assertTrue("distinct colors=${colors.size}", colors.size < 130)
            ctx.contentResolver
                .query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)!!
                .use {
                    assertTrue(it.moveToFirst())
                    assertEquals(0, it.getInt(0))
                }
        } finally {
            ctx.contentResolver.delete(uri, null, null)
        }
    }

    @Test
    fun orientationIsAppliedAndLocationIsRemoved() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val jpeg = java.io.File(ctx.cacheDir, "orientation-fixture.jpg")
        val bitmap = Bitmap.createBitmap(96, 64, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        canvas.drawColor(Color.BLUE)
        canvas.drawRect(0f, 0f, 48f, 64f, android.graphics.Paint().apply { color = Color.RED })
        jpeg.outputStream().use { bitmap.compress(Bitmap.CompressFormat.JPEG, 100, it) }
        android.media.ExifInterface(jpeg.absolutePath).apply {
            setAttribute(android.media.ExifInterface.TAG_ORIENTATION, "6")
            setAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE, "35/1,0/1,0/1")
            setAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE_REF, "N")
            setAttribute(android.media.ExifInterface.TAG_GPS_LONGITUDE, "135/1,0/1,0/1")
            setAttribute(android.media.ExifInterface.TAG_GPS_LONGITUDE_REF, "E")
            saveAttributes()
        }
        val src = Pictures.decode(ctx, android.net.Uri.fromFile(jpeg), false)
        assertEquals(64, src.width)
        assertEquals(96, src.height)
        assertTrue(Color.red(src.getPixel(32, 12)) > 240)
        assertTrue(Color.blue(src.getPixel(32, 82)) > 240)
        val out =
            Pictures.saveImage(ctx, Pictures.render(src, listOf(Box(.25f, .25f, .65f, .65f)), 6))
        try {
            ctx.contentResolver.openInputStream(out)!!.use { stream ->
                val exif = android.media.ExifInterface(stream)
                assertNull(exif.getAttribute(android.media.ExifInterface.TAG_GPS_LATITUDE))
                assertNull(exif.getAttribute(android.media.ExifInterface.TAG_GPS_LONGITUDE))
            }
        } finally {
            ctx.contentResolver.delete(out, null, null)
            jpeg.delete()
        }
    }
}
