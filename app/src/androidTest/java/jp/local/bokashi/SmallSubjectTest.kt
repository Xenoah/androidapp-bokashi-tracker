package jp.local.bokashi

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.os.SystemClock
import androidx.test.platform.app.InstrumentationRegistry
import kotlin.math.max
import kotlin.math.min
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

internal data class SmallSubjectScene(
    val image: Bitmap,
    val faces: List<Box>,
    val bodies: List<Box>,
)

internal fun smallSubjectScene(ctx: Context): SmallSubjectScene {
    val source = Pictures.peopleSample(ctx)
    val image = Bitmap.createBitmap(1280, 800, Bitmap.Config.ARGB_8888)
    val positions = listOf(125 to 100, 835 to 501)
    val faces = mutableListOf<Box>()
    val bodies = mutableListOf<Box>()
    val canvas = Canvas(image)
    canvas.drawColor(Color.rgb(195, 195, 195))
    for ((x, y) in positions) {
        val target = Rect(x, y, x + 240, y + 160)
        canvas.drawBitmap(source, null, target, Paint(Paint.FILTER_BITMAP_FLAG))
        fun region(l: Int, t: Int, r: Int, b: Int) =
            Box(
                (x + l * 240f / 900) / image.width,
                (y + t * 160f / 600) / image.height,
                (x + r * 240f / 900) / image.width,
                (y + b * 160f / 600) / image.height,
            )
        faces += listOf(region(207, 82, 249, 134), region(641, 68, 688, 122))
        bodies += listOf(region(153, 63, 298, 570), region(581, 45, 755, 570))
    }
    source.recycle()
    return SmallSubjectScene(image, faces, bodies)
}

class SmallSubjectTest {
    @Test
    fun tiledScanFindsSmallFacesAndMapsThemBackToBothCorners() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val (image, faces, bodies) = smallSubjectScene(ctx)
        fun coverage(a: Box, b: Box): Float {
            val w = max(0f, min(a.right, b.right) - max(a.left, b.left))
            val h = max(0f, min(a.bottom, b.bottom) - max(a.top, b.top))
            return w * h / (a.width * a.height)
        }
        val report = JSONObject()
        try {
            val detector = Detectors.get(ctx)
            val hits = mutableListOf<Int>()
            for (detail in listOf(false, true)) {
                val start = SystemClock.elapsedRealtime()
                val candidates = detector.detect(image, true, true, detail)
                val elapsed = SystemClock.elapsedRealtime() - start
                val faceCandidates = candidates.filter { it.kind == "face" }
                val people = candidates.filter { it.kind == "person" }
                val faceCoverage =
                    faces.map { truth ->
                        faceCandidates.maxOfOrNull { coverage(truth, it.box) } ?: 0f
                    }
                val bodyIou =
                    bodies.map { truth -> people.maxOfOrNull { truth.overlap(it.box) } ?: 0f }
                hits += faceCoverage.count { it >= .9f }
                report.put(
                    if (detail) "detailed" else "standard",
                    JSONObject()
                        .put("elapsed_ms", elapsed)
                        .put("face_candidates", faceCandidates.size)
                        .put("person_candidates", people.size)
                        .put("reference_face_coverage", JSONArray(faceCoverage))
                        .put("reference_body_iou", JSONArray(bodyIou)),
                )
                if (detail) {
                    assertEquals(report.toString(), 4, faceCandidates.size)
                    assertTrue(report.toString(), bodyIou.all { it > .55f })
                }
            }
            assertTrue(report.toString(), hits.first() < hits.last())
            assertEquals(report.toString(), 4, hits.last())
        } finally {
            image.recycle()
            android.util.Log.i("BokashiTest", "small-subjects $report")
            TestEvidence.write(ctx, "small-subjects.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
        }
    }
}
