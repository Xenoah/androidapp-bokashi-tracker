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
    @Test fun publishedPngContainsBakedBlocksAndPreservesOutside() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val src=Bitmap.createBitmap(160,96,Bitmap.Config.ARGB_8888)
        for(y in 0 until src.height) for(x in 0 until src.width)
            src.setPixel(x,y,Color.rgb(x,y,(x*3+y)%256))
        val b=Box(.25f,.25f,.75f,.75f)
        val masked=Pictures.render(src,listOf(b),8)
        val uri=Pictures.saveImage(ctx,masked)
        try {
            val dst=ctx.contentResolver.openInputStream(uri)!!.use { BitmapFactory.decodeStream(it) }
            assertEquals(src.width,dst.width)
            val affected=Pictures.pixels(b,src.width,src.height)
            val colors=mutableSetOf<Int>()
            var changed=0
            for(y in 0 until src.height) for(x in 0 until src.width) {
                val rgb=dst.getPixel(x,y)
                if(affected.contains(x,y)) { colors.add(rgb);if(rgb!=src.getPixel(x,y)) changed++ }
                else assertEquals(src.getPixel(x,y),rgb)
            }
            assertTrue(changed>3500)
            assertTrue("distinct colors=${colors.size}",colors.size<130)
            ctx.contentResolver.query(uri,arrayOf(MediaStore.MediaColumns.IS_PENDING),null,null,null)!!.use {
                assertTrue(it.moveToFirst());assertEquals(0,it.getInt(0))
            }
        } finally { ctx.contentResolver.delete(uri,null,null) }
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
}
