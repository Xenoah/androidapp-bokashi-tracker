package jp.local.bokashi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class DetectionTest {
    @Test fun bundledNetworksFindKnownFaceAndPersonOffline() {
        val inst=InstrumentationRegistry.getInstrumentation()
        val source=inst.context.assets.open("astronaut.png").use { BitmapFactory.decodeStream(it) }
        val detector=Detectors.get(inst.targetContext)
        val start=SystemClock.elapsedRealtime()
        val found=detector.detect(source,true,true)
        Log.i("BokashiTest","512px face+person cold inference ${SystemClock.elapsedRealtime()-start} ms, faces=${found.count { it.kind=="face" }}, people=${found.count { it.kind=="person" }}")
        assertEquals(1,found.count { it.kind=="face" })
        assertTrue(found.any { it.kind=="face" && it.box.contains(.43f,.23f) })
        assertTrue(found.any { it.kind=="person" && it.box.contains(.40f,.38f) })
    }
    @Test fun flatImageHasNoCandidates() {
        val ctx=InstrumentationRegistry.getInstrumentation().targetContext
        val blank=Bitmap.createBitmap(320,192,Bitmap.Config.ARGB_8888)
        assertTrue(Detectors.get(ctx).detect(blank,true,true).isEmpty())
    }
}
