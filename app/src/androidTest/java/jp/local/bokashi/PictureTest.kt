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
    fun everyExifRotationAndReflectionIsBakedIntoTheSavedPng() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val colors = intArrayOf(Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW)
        val order = listOf("0123", "1032", "3210", "2301", "0213", "2031", "3120", "1302")
        val jpeg = java.io.File(ctx.cacheDir, "eight-orientations.jpg")
        val source = Bitmap.createBitmap(160, 100, Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(source)
        val paint = android.graphics.Paint()
        for (index in colors.indices) {
            val left = index % 2 * 80f
            val top = index / 2 * 50f
            paint.color = colors[index]
            canvas.drawRect(left, top, left + 80, top + 50, paint)
        }
        try {
            for ((index, expected) in order.withIndex()) {
                jpeg.outputStream().use {
                    assertTrue(source.compress(Bitmap.CompressFormat.JPEG, 100, it))
                }
                android.media.ExifInterface(jpeg.absolutePath).apply {
                    setAttribute(
                        android.media.ExifInterface.TAG_ORIENTATION,
                        (index + 1).toString(),
                    )
                    saveAttributes()
                }
                val decoded = Pictures.decode(ctx, android.net.Uri.fromFile(jpeg), false)
                val masked = Pictures.render(decoded, listOf(Box(.45f, .45f, .55f, .55f)), 7)
                val saved =
                    try {
                        Pictures.saveImage(ctx, masked)
                    } finally {
                        masked.recycle()
                        decoded.recycle()
                    }
                try {
                    val actual =
                        requireNotNull(ctx.contentResolver.openInputStream(saved)).use {
                            android.graphics.BitmapFactory.decodeStream(it)
                        }
                    try {
                        assertEquals(if (index < 4) 160 else 100, actual.width)
                        assertEquals(if (index < 4) 100 else 160, actual.height)
                        for (corner in colors.indices) {
                            val x = (if (corner % 2 == 0) 1 else 3) * actual.width / 4
                            val y = (if (corner < 2) 1 else 3) * actual.height / 4
                            val pixel = actual.getPixel(x, y)
                            val reference = colors[expected[corner].digitToInt()]
                            val error =
                                kotlin.math.abs(Color.red(pixel) - Color.red(reference)) +
                                    kotlin.math.abs(Color.green(pixel) - Color.green(reference)) +
                                    kotlin.math.abs(Color.blue(pixel) - Color.blue(reference))
                            assertTrue(
                                "EXIF " + (index + 1) + " corner " + corner + " RGB error " + error,
                                error < 15,
                            )
                        }
                    } finally {
                        actual.recycle()
                    }
                } finally {
                    ctx.contentResolver.delete(saved, null, null)
                }
            }
        } finally {
            jpeg.delete()
            source.recycle()
        }
    }

    @Test
    fun originalExifThumbnailIsAbsentFromPublishedPng() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val file = java.io.File(ctx.cacheDir, "private-preview-fixture.jpg")
        val marker = "BOKASHI_ORIGINAL_PREVIEW"
        try {
            inst.context.assets.open("embedded-preview.jpg").use { input ->
                file.outputStream().use { input.copyTo(it) }
            }
            val original = android.media.ExifInterface(file.absolutePath)
            assertTrue(
                requireNotNull(original.thumbnail).toString(Charsets.ISO_8859_1).contains(marker)
            )
            val photo = Pictures.decode(ctx, android.net.Uri.fromFile(file), false)
            val masked = Pictures.render(photo, listOf(Box(0f, 0f, 1f, 1f)), 10)
            val saved =
                try {
                    Pictures.saveImage(ctx, masked)
                } finally {
                    masked.recycle()
                    photo.recycle()
                }
            try {
                val bytes =
                    requireNotNull(ctx.contentResolver.openInputStream(saved)).use {
                        it.readBytes()
                    }
                assertFalse(bytes.toString(Charsets.ISO_8859_1).contains(marker))
                assertFalse(android.media.ExifInterface(bytes.inputStream()).hasThumbnail())
            } finally {
                ctx.contentResolver.delete(saved, null, null)
            }
        } finally {
            file.delete()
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

    @Test
    fun semitransparentSourcePatternIsReplacedInsideEachSavedBlock() {
        val ctx =
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val source =
            android.graphics.Bitmap.createBitmap(64, 64, android.graphics.Bitmap.Config.ARGB_8888)
        val colors = intArrayOf(0x44ff0000, 0x990000ff.toInt())
        for (y in 0 until 64) for (x in 0 until 64) source.setPixel(x, y, colors[(x + y) % 2])
        val output = Pictures.render(source, listOf(Box(0f, 0f, 1f, 1f)), 10)
        val uri = Pictures.saveImage(ctx, output)
        try {
            val read =
                ctx.contentResolver.openInputStream(uri)!!.use {
                    android.graphics.BitmapFactory.decodeStream(it)
                }
            // The first 2x2 lies wholly inside one block. Original fine color and alpha must
            // disappear.
            val pixels =
                listOf(
                    read.getPixel(0, 0),
                    read.getPixel(1, 0),
                    read.getPixel(0, 1),
                    read.getPixel(1, 1),
                )
            assertEquals(1, pixels.distinct().size)
            assertTrue(android.graphics.Color.alpha(pixels.first()) in 1..254)
        } finally {
            ctx.contentResolver.delete(uri, null, null)
            source.recycle()
            output.recycle()
        }
    }

    @Test
    fun aReplacedImageCannotBeExportedUsingPreviouslySelectedBoxes() {
        val ctx =
            androidx.test.platform.app.InstrumentationRegistry.getInstrumentation().targetContext
        val file = java.io.File(ctx.cacheDir, "replacement-test.png")
        try {
            val b =
                android.graphics.Bitmap.createBitmap(
                    96,
                    64,
                    android.graphics.Bitmap.Config.ARGB_8888,
                )
            fun replace(color: Int) {
                b.eraseColor(color)
                file.outputStream().use {
                    assertTrue(b.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, it))
                }
            }
            replace(android.graphics.Color.BLUE)
            val uri = android.net.Uri.fromFile(file)
            val (view, signature) = Pictures.checkedDecode(ctx, uri, true, null)
            view.recycle()
            val s = PhotoStore(ctx)
            s.prepare(uri, listOf(Box(.1f, .1f, .9f, .9f)), 8, signature = signature)
            replace(android.graphics.Color.GREEN)
            b.recycle()
            val e =
                org.junit.Assert.assertThrows(IllegalArgumentException::class.java) {
                    s.export({}, { _, _ -> })
                }
            assertTrue(e.message.orEmpty().contains("元の写真が変わりました"))
        } finally {
            file.delete()
        }
    }
}
