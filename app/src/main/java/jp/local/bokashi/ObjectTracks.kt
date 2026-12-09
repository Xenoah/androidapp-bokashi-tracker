package jp.local.bokashi

import android.content.Context
import java.io.Closeable
import kotlin.math.*
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.Mat
import org.opencv.core.MatOfByte
import org.opencv.core.Rect
import org.opencv.dnn.Dnn
import org.opencv.imgproc.Imgproc
import org.opencv.video.TrackerVit

class AnalysisFrame(picture: Planar, info: ClipInfo, detail: Boolean = false) : Closeable {
    val gray = picture.gray(info)
    private val color = lazy { picture.bitmap(info, if (detail) 1280 else 640) }
    val bitmap
        get() = color.value

    private val matrix = lazy {
        val rgba = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            Mat().also { Imgproc.cvtColor(rgba, it, Imgproc.COLOR_RGBA2BGR) }
        } finally {
            rgba.release()
        }
    }
    val bgr
        get() = matrix.value

    override fun close() {
        if (matrix.isInitialized()) matrix.value.release()
        if (color.isInitialized()) bitmap.recycle()
    }

    fun colors(box: Box): FloatArray {
        val bins = FloatArray(64)
        for (row in 0 until 12) for (col in 0 until 12) {
            val x =
                ((box.left + box.width * (col + .5f) / 12) * bitmap.width)
                    .toInt()
                    .coerceIn(0, bitmap.width - 1)
            val y =
                ((box.top + box.height * (row + .5f) / 12) * bitmap.height)
                    .toInt()
                    .coerceIn(0, bitmap.height - 1)
            val c = bitmap.getPixel(x, y)
            val r = (c ushr 22) and 3
            val g = (c ushr 14) and 3
            val b = (c ushr 6) and 3
            bins[(r shl 4) or (g shl 2) or b] += 1f / 144f
        }
        return bins
    }
}

class ObjectTracks(private val ctx: Context, preferAi: Boolean) {
    companion object {
        // The Google Android 11 x86 emulator's ARM64 translator traps during ViT inference.
        // A native ARM64 handset, a native x86 build, and later system images keep their AI path.
        @JvmName("supportsVitOnDevice")
        internal fun supportsVit(ctx: Context): Boolean =
            supportsVit(android.os.Build.VERSION.SDK_INT, android.os.Build.PRODUCT,
                android.os.Build.HARDWARE, ctx.applicationInfo.nativeLibraryDir)

        internal fun supportsVit(api: Int, product: String, hardware: String, libs: String): Boolean =
            !(api == 30 && product == "sdk_gphone_x86_64" && hardware == "ranchu"
                && libs.substringAfterLast('/') == "arm64")
    }

    private val smart = preferAi && supportsVit(ctx)
    private val engines = mutableListOf<TrackerVit>()
    private val weights by lazy {
        check(OpenCVLoader.initLocal()) { "追跡用AIを起動できませんでした。" }
        ctx.assets.open("models/object_tracking_vittrack_2023sep.onnx").use { it.readBytes() }
    }

    private data class Region(
        var patch: PatchTracker,
        val net: TrackerVit?,
        val reference: FloatArray?,
        val initialAspect: Float,
        var last: Box,
    )

    private val regions = mutableListOf<Region>()
    val hasTracks
        get() = regions.isNotEmpty()

    fun clear() {
        regions.clear()
    }

    fun reset(frame: AnalysisFrame, boxes: List<Box>) {
        regions.clear()
        for ((index, box) in boxes.withIndex()) {
            val net =
                if (smart) {
                    if (engines.size <= index) {
                        val data = weights
                        val buffer = MatOfByte()
                        try {
                            buffer.alloc(data.size)
                            buffer.put(0, 0, data)
                            // A separate Net holds the template for each active region.
                            engines += TrackerVit.create(Dnn.readNetFromONNX(buffer))
                        } finally {
                            buffer.release()
                        }
                    }
                    val native = engines[index]
                    val r = Pictures.pixels(box, frame.bgr.cols(), frame.bgr.rows())
                    native.init(frame.bgr, Rect(r.left, r.top, r.width(), r.height()))
                    native
                } else null
            regions +=
                Region(
                    PatchTracker(frame.gray, box),
                    net,
                    if (smart) frame.colors(box) else null,
                    box.width / box.height,
                    box,
                )
        }
    }

    fun advance(frame: AnalysisFrame, output: MutableList<Box>): Boolean {
        var lost = false
        val it = regions.iterator()
        while (it.hasNext()) {
            val region = it.next()
            val patch = region.patch.advance(frame.gray)
            val box = if (region.net == null) patch else withModel(region, frame, patch)
            if (box == null) {
                lost = true
                it.remove()
            } else {
                if (patch == null) region.patch = PatchTracker(frame.gray, box)
                region.last = box
                output += box
            }
        }
        return lost
    }

    private fun withModel(region: Region, frame: AnalysisFrame, patch: Box?): Box? {
        val net = requireNotNull(region.net)
        val rect = Rect()
        val located = net.update(frame.bgr, rect)
        val score = net.trackingScore
        val w = frame.bgr.cols().toFloat()
        val h = frame.bgr.rows().toFloat()
        val predicted =
            if (located)
                Box.between(
                    rect.x / w,
                    rect.y / h,
                    (rect.x + rect.width) / w,
                    (rect.y + rect.height) / h,
                )
            else null
        if (predicted == null || score < .38f) return null
        if (patch != null) {
            // Models can each settle on a different lookalike. A union can appear to
            // follow both while leaving the edge of the selected subject uncovered.
            val dx = abs((patch.left + patch.right) - (predicted.left + predicted.right)) / 2f
            val dy = abs((patch.top + patch.bottom) - (predicted.top + predicted.bottom)) / 2f
            if (patch.overlap(predicted) < .35f ||
                dx > .30f * min(patch.width, predicted.width) ||
                dy > .30f * min(patch.height, predicted.height)
            ) return null
        }
        val current = frame.colors(predicted)
        val ref = requireNotNull(region.reference)
        var similarity = 0f
        for (i in ref.indices) similarity += sqrt(ref[i] * current[i])
        if (similarity < .55f || predicted.overlap(region.last) < .08f) return null
        if (patch == null && (score < .60f || similarity < .70f)) return null
        val padded =
            Box.between(
                predicted.left - .025f * predicted.width,
                predicted.top - .025f * predicted.height,
                predicted.right + .025f * predicted.width,
                predicted.bottom + .025f * predicted.height,
            ) ?: predicted
        val result = if (patch == null) padded
        else
            Box(
                min(padded.left, patch.left),
                min(padded.top, patch.top),
                max(padded.right, patch.right),
                max(padded.bottom, patch.bottom),
            )
        // A single-object tracker can widen around two copies while its center stays stable.
        // Requiring a new anchor also lets the editor accept a genuine change of shape.
        val relativeAspect = (result.width / result.height) / region.initialAspect
        return result.takeIf { relativeAspect in (2f / 3f)..1.5f }
    }
}
