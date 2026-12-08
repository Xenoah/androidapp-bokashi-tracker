package jp.local.bokashi

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.os.SystemClock
import android.util.Log
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.Assert.*
import org.junit.Test

class DetectionTest {
    @Test
    fun bundledNetworksFindKnownFaceAndPersonOffline() {
        val inst = InstrumentationRegistry.getInstrumentation()
        val source =
            inst.context.assets.open("astronaut.png").use { BitmapFactory.decodeStream(it) }
        val detector = Detectors.get(inst.targetContext)
        val start = SystemClock.elapsedRealtime()
        val found = detector.detect(source, true, true)
        Log.i(
            "BokashiTest",
            "512px face+person cold inference ${SystemClock.elapsedRealtime()-start} ms, faces=${found.count { it.kind=="face" }}, people=${found.count { it.kind=="person" }}",
        )
        assertEquals(1, found.count { it.kind == "face" })
        assertTrue(found.any { it.kind == "face" && it.box.contains(.43f, .23f) })
        assertTrue(found.any { it.kind == "person" && it.box.contains(.40f, .38f) })
    }

    @Test
    fun twoGeneratedSubjectsHaveSeparateHeadsAndFullBodies() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val sample = Pictures.peopleSample(ctx)
        val elapsed = SystemClock.elapsedRealtime()
        val result = Detectors.get(ctx).detect(sample, true, true)
        val body = result.filter { it.kind == "person" }
        val face = result.filter { it.kind == "face" }
        val truth =
            listOf(
                Box(99 / 576f, 41 / 384f, 191 / 576f, 365 / 384f),
                Box(371 / 576f, 29 / 384f, 483 / 576f, 364 / 384f),
            )
        assertEquals(2, body.size)
        assertEquals(2, face.size)
        val iou = truth.map { ref -> body.maxOf { it.box.overlap(ref) } }
        assertTrue("body IoUs $iou", iou.all { it > .7f })
        assertTrue(face.any { it.box.contains(.253f, .175f) })
        assertTrue(face.any { it.box.contains(.74f, .15f) })
        Log.i(
            "BokashiTest",
            "two-subjects 900x600 IoU=$iou faces=2 people=2, elapsed=${SystemClock.elapsedRealtime()-elapsed}ms",
        )
    }

    @Test
    fun flatImageHasNoCandidates() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val blank = Bitmap.createBitmap(320, 192, Bitmap.Config.ARGB_8888)
        assertTrue(Detectors.get(ctx).detect(blank, true, true).isEmpty())
    }
}
