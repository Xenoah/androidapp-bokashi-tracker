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
}
