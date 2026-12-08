package jp.local.bokashi

import android.app.Activity
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs
import org.junit.Assert.*
import org.junit.Test

class VideoOrientationTest {
    private val inst = InstrumentationRegistry.getInstrumentation()
    private val ctx
        get() = inst.targetContext

    private val original
        get() = inst.context.assets.open("orientation-chart.mp4").use { it.readBytes() }

    private data class Case(
        val angle: Int,
        val mirror: Boolean,
        val coefficients: List<Int>,
        val corners: String,
    )

    private val cases =
        listOf(
            Case(0, false, listOf(1, 0, 0, 1), "RGBY"),
            Case(90, false, listOf(0, 1, -1, 0), "BRYG"),
            Case(180, false, listOf(-1, 0, 0, -1), "YBGR"),
            Case(270, false, listOf(0, -1, 1, 0), "GYRB"),
            Case(0, true, listOf(-1, 0, 0, 1), "GRYB"),
            Case(90, true, listOf(0, -1, -1, 0), "YGBR"),
            Case(180, true, listOf(1, 0, 0, -1), "BYRG"),
            Case(270, true, listOf(0, 1, 1, 0), "RBGY"),
        )

    // This fixture has one video track before its audio track, both version-zero headers.
    private fun writeChart(
        coefficients: List<Int>,
        translate: Boolean,
        movie: Boolean = false,
    ): Uri {
        val data = original
        val tag = if (movie) "mvhd" else "tkhd"
        val box = data.toString(Charsets.ISO_8859_1).indexOf(tag)
        check(box > 0 && data[box + 4] == 0.toByte())
        val (a, b, c, d) = coefficients
        val x = if (!translate) 0 else if (a < 0) 160 else if (c < 0) 96 else 0
        val y = if (!translate) 0 else if (b < 0) 160 else if (d < 0) 96 else 0
        val buffer = ByteBuffer.wrap(data)
        buffer.position(box + 4 + if (movie) 36 else 40)
        for (value in listOf(a, b, 0, c, d, 0, x, y)) buffer.putInt(value shl 16)
        buffer.putInt(1 shl 30)
        val file = File(ctx.cacheDir, "orientation-chart-test.mp4")
        file.writeBytes(data)
        return Uri.fromFile(file)
    }

    private fun verifyCorners(bitmap: Bitmap, expected: String) {
        fun colorAt(x: Int, y: Int): Char {
            val p = bitmap.getPixel(x, y)
            val r = Color.red(p)
            val g = Color.green(p)
            val b = Color.blue(p)
            return when {
                r > b + 60 && g > b + 60 -> 'Y'
                r > g + 65 && r > b + 65 -> 'R'
                g > r + 65 && g > b + 65 -> 'G'
                b > r + 65 && b > g + 65 -> 'B'
                else -> error("unrecognized color " + Integer.toHexString(p))
            }
        }
        val corners = buildString {
            for (y in listOf(bitmap.height / 10, bitmap.height * 9 / 10)) for (x in
                listOf(bitmap.width / 10, bitmap.width * 9 / 10)) append(colorAt(x, y))
        }
        assertEquals(expected, corners)
    }

    @Test
    fun previewAndBakedMovieCoverTheSelectedDisplayRegionInAllEightOrientations() {
        val mask = Box(.12f, .18f, .42f, .46f)
        val report = org.json.JSONArray()
        try {
            for (case in cases) {
                val uri = writeChart(case.coefficients, case.mirror)
                val input = Clips.inspect(ctx, uri)
                assertEquals(case.angle, input.rotation)
                assertEquals(case.mirror, input.mirrorInput)
                val before = Clips.preview(ctx, uri, input, 0)
                try {
                    verifyCorners(before, case.corners)
                    val plan =
                        MovieCodec.analyze(
                            ctx,
                            uri,
                            input,
                            input.times.indices.associateWith { Anchor(listOf(mask), false) },
                            false,
                            false,
                            {},
                            { _, _ -> },
                            false,
                        )
                    val output =
                        MovieCodec.export(ctx, uri, input, plan, 10, false, {}, {}, { _, _ -> })
                    try {
                        val saved = Clips.inspect(ctx, output)
                        assertEquals(case.angle, saved.rotation)
                        assertFalse(saved.mirrorInput)
                        assertArrayEquals(input.times, saved.times)
                        val actual = Clips.preview(ctx, output, saved, 0)
                        try {
                            verifyCorners(actual, case.corners)
                            assertEquals(before.width, actual.width)
                            assertEquals(before.height, actual.height)
                            val box = Pictures.pixels(mask, actual.width, actual.height)
                            var inside = 0L
                            var outside = 0L
                            var n = 0
                            for (y in 0 until actual.height) for (x in 0 until actual.width) {
                                val delta =
                                    abs(
                                        Color.green(before.getPixel(x, y)) -
                                            Color.green(actual.getPixel(x, y))
                                    )
                                if (box.contains(x, y)) {
                                    inside += delta
                                    n++
                                } else outside += delta
                            }
                            val masked = inside.toDouble() / n
                            val clear = outside.toDouble() / (actual.width * actual.height - n)
                            assertTrue(
                                "inside=$masked outside=$clear $case",
                                masked > 18 && clear < 12,
                            )
                            report.put(
                                org.json
                                    .JSONObject()
                                    .put("rotation", case.angle)
                                    .put("mirror", case.mirror)
                                    .put("display_corners", case.corners)
                                    .put("mask_mae", masked)
                                    .put("outside_mae", clear)
                            )
                        } finally {
                            actual.recycle()
                        }
                        if (case.mirror && case.angle == 90) {
                            TestEvidence.write(ctx, "mirror-90-export.mp4", "video/mp4") { stream ->
                                ctx.contentResolver.openInputStream(output)!!.use {
                                    it.copyTo(stream)
                                }
                            }
                        }
                    } finally {
                        ctx.contentResolver.delete(output, null, null)
                    }
                } finally {
                    before.recycle()
                }
            }
            TestEvidence.write(ctx, "video-orientations.json", "application/json") {
                it.write(report.toString(2).toByteArray())
            }
        } finally {
            File(ctx.cacheDir, "orientation-chart-test.mp4").delete()
        }
    }

    @Test
    fun continuousReviewShowsTheMirroredChartWithItsMaskAtDisplayCoordinates() {
        val case = cases.single { it.mirror && it.angle == 90 }
        val uri = writeChart(case.coefficients, true)
        var activity: Activity? = null
        try {
            val clip = Clips.inspect(ctx, uri)
            val mask = Box(.12f, .18f, .42f, .46f)
            val store = VideoStore(ctx)
            val project = store.create(uri, true)
            val anchors = clip.times.indices.associateWith { Anchor(listOf(mask), false) }
            val plan =
                MovieCodec.analyze(ctx, uri, clip, anchors, false, false, {}, { _, _ -> }, false)
            store.writePlan(project, plan)
            store.state(JobState("ready", "解析完了", 100))
            val index = clip.times.lastIndex
            activity =
                inst.startActivitySync(
                    Intent(ctx, ReviewActivity::class.java)
                        .putExtra("index", index)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
                )
            assertTrue(
                UiDevice.getInstance(inst)
                    .wait(Until.hasObject(By.textContains("3 / 3 コマ")), 120_000)
            )
            val actual = displayedReviewBitmap(activity)
            try {
                verifyCorners(actual, case.corners)
                val output =
                    MovieCodec.export(
                        ctx,
                        uri,
                        clip,
                        plan,
                        project.strength,
                        false,
                        {},
                        {},
                        { _, _ -> },
                    )
                try {
                    val saved =
                        Clips.preview(
                            ctx,
                            output,
                            Clips.inspect(ctx, output).copy(needsExactPreview = true),
                            index,
                        )
                    try {
                        assertEquals(saved.width, actual.width)
                        assertEquals(saved.height, actual.height)
                        val region = Pictures.pixels(mask, actual.width, actual.height)
                        var total = 0L
                        for (y in region.top until region.bottom) for (x in
                            region.left until region.right) {
                            total +=
                                abs(
                                    Color.green(saved.getPixel(x, y)) -
                                        Color.green(actual.getPixel(x, y))
                                )
                        }
                        val mae = total.toDouble() / (region.width() * region.height())
                        assertTrue("Rotated mosaic MAE $mae", mae <= 4.0)
                    } finally {
                        saved.recycle()
                    }
                } finally {
                    ctx.contentResolver.delete(output, null, null)
                }
                TestEvidence.write(ctx, "review-mirror.png", "image/png") { out ->
                    val screen = requireNotNull(inst.uiAutomation.takeScreenshot())
                    try {
                        check(screen.compress(Bitmap.CompressFormat.PNG, 100, out))
                    } finally {
                        screen.recycle()
                    }
                }
            } finally {
                actual.recycle()
            }
        } finally {
            activity?.let { inst.runOnMainSync { it.finish() } }
            File(ctx.cacheDir, "orientation-chart-test.mp4").delete()
        }
    }

    @Test
    fun changedOrientationInvalidatesReviewedMasksAndUnsupportedTransformsAreExplained() {
        val identity = cases.first()
        val mirrored = cases[4]
        try {
            val uri = writeChart(identity.coefficients, false)
            val first = Clips.inspect(ctx, uri)
            val plan =
                MovieCodec.analyze(
                    ctx,
                    uri,
                    first,
                    first.times.indices.associateWith {
                        Anchor(listOf(Box(.12f, .18f, .42f, .46f)), false)
                    },
                    false,
                    false,
                    {},
                    { _, _ -> },
                    false,
                )
            writeChart(mirrored.coefficients, true)
            val second = Clips.inspect(ctx, uri)
            val outcome = runCatching {
                MovieCodec.export(ctx, uri, second, plan, 8, false, {}, {}, { _, _ -> })
            }
            outcome.getOrNull()?.let { ctx.contentResolver.delete(it, null, null) }
            assertTrue(outcome.exceptionOrNull()?.message.orEmpty().contains("変"))
            for (movie in listOf(false, true)) {
                writeChart(listOf(1, 1, 0, 1), false, movie)
                val error = runCatching { Clips.inspect(ctx, uri) }.exceptionOrNull()
                assertTrue(error?.message.orEmpty().contains("表示変形"))
            }
        } finally {
            File(ctx.cacheDir, "orientation-chart-test.mp4").delete()
        }
    }
}
