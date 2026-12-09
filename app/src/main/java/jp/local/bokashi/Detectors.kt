package jp.local.bokashi

import android.content.Context
import android.graphics.Bitmap
import kotlin.math.*
import org.opencv.android.OpenCVLoader
import org.opencv.android.Utils
import org.opencv.core.*
import org.opencv.dnn.Dnn
import org.opencv.imgproc.Imgproc
import org.opencv.objdetect.FaceDetectorYN

data class Candidate(val box: Box, val kind: String, val confidence: Float)

/** One warmed detector per process. Native networks must be used serially. */
class Detectors private constructor(private val assets: android.content.res.AssetManager) {
    companion object {
        @Volatile private var shared: Detectors? = null

        fun get(context: Context) =
            shared
                ?: synchronized(this) {
                    shared ?: Detectors(context.applicationContext.assets).also { shared = it }
                }
    }

    init {
        check(OpenCVLoader.initLocal()) { "端末内の画像処理エンジンを起動できませんでした。" }
        Core.setNumThreads(min(4, Runtime.getRuntime().availableProcessors()))
    }

    private fun bytes(name: String) =
        MatOfByte().apply {
            val data = assets.open("models/$name").use { it.readBytes() }
            alloc(data.size)
            put(0, 0, data)
        }

    private val faceNet by lazy {
        val model = bytes("face_detection_yunet_2023mar.onnx")
        val config = MatOfByte()
        try {
            FaceDetectorYN.create("onnx", model, config, Size(320.0, 320.0), .65f, .3f, 500)
        } finally {
            model.release()
            config.release()
        }
    }
    private val personNet by lazy {
        val model = bytes("object_detection_nanodet_2022nov.onnx")
        try {
            Dnn.readNetFromONNX(model)
        } finally {
            model.release()
        }
    }

    @Synchronized
    fun detect(
        bitmap: Bitmap,
        faces: Boolean,
        people: Boolean,
        detail: Boolean = false,
        progress: Progress = { _, _ -> },
    ): List<Candidate> {
        if (!faces && !people) return emptyList()
        val rgba = Mat()
        try {
            Utils.bitmapToMat(bitmap, rgba)
            val w = rgba.cols()
            val h = rgba.rows()
            val whole = Rect(0, 0, w, h)
            val windows = mutableListOf(whole)
            if (detail && max(w, h) > (if (people) 416 else 640)) {
                val tw = max(1, (w * .57).roundToInt())
                val th = max(1, (h * .57).roundToInt())
                for (y in listOf(0, h - th).distinct()) for (x in
                    listOf(0, w - tw).distinct()) windows += Rect(x, y, tw, th)
            }
            val found = mutableListOf<Candidate>()
            val total = windows.size * listOf(faces, people).count { it }
            var steps = 0
            progress(steps, total)
            for (tile in windows) {
                val patch = rgba.submat(tile)
                try {
                    fun addProposals(proposals: List<Candidate>) {
                        if (tile == whole) found += proposals
                        else
                            for (candidate in proposals) {
                                val b = candidate.box
                                // A clipped proposal on an interior crop edge can cover half a
                                // person.
                                if (
                                    (tile.x > 0 && b.left < .01f) ||
                                        (tile.y > 0 && b.top < .01f) ||
                                        (tile.x + tile.width < w && b.right > .99f) ||
                                        (tile.y + tile.height < h && b.bottom > .99f)
                                )
                                    continue
                                val mapped =
                                    Box(
                                        (tile.x + b.left * tile.width) / w,
                                        (tile.y + b.top * tile.height) / h,
                                        (tile.x + b.right * tile.width) / w,
                                        (tile.y + b.bottom * tile.height) / h,
                                    )
                                val match =
                                    found.indices
                                        .filter { found[it].kind == candidate.kind }
                                        .maxByOrNull { found[it].box.overlap(mapped) }
                                if (match != null && found[match].box.overlap(mapped) >= .5f) {
                                    val old = found[match]
                                    found[match] =
                                        old.copy(
                                            box =
                                                Box(
                                                    min(old.box.left, mapped.left),
                                                    min(old.box.top, mapped.top),
                                                    max(old.box.right, mapped.right),
                                                    max(old.box.bottom, mapped.bottom),
                                                ),
                                            confidence = max(old.confidence, candidate.confidence),
                                        )
                                } else found += candidate.copy(box = mapped)
                            }
                        progress(++steps, total)
                    }
                    if (faces) addProposals(faces(patch))
                    if (people) addProposals(people(patch))
                } finally {
                    patch.release()
                }
            }
            return found
        } finally {
            rgba.release()
        }
    }

    private fun faces(rgba: Mat): List<Candidate> {
        val bgr = Mat()
        val input = Mat()
        val detected = Mat()
        try {
            val scale = min(1.0, 640.0 / max(rgba.cols(), rgba.rows()))
            Imgproc.resize(
                rgba,
                input,
                Size(max(1.0, round(rgba.cols() * scale)), max(1.0, round(rgba.rows() * scale))),
            )
            Imgproc.cvtColor(input, bgr, Imgproc.COLOR_RGBA2BGR)
            faceNet.setInputSize(bgr.size())
            faceNet.detect(bgr, detected)
            return buildList {
                for (i in 0 until detected.rows()) {
                    val r = FloatArray(15)
                    detected.get(i, 0, r)
                    val x = r[0]
                    val y = r[1]
                    val w = r[2]
                    val h = r[3]
                    // In profile the nose is offset from the eyes, towards the front of
                    // the face. Reserve extra room on the opposite side for the cheek and ear.
                    val yaw = (r[4] + r[6]) * .5f - r[8]
                    val side = ((abs(yaw) - .05f * w) * 1.5f).coerceIn(0f, .4f * w)
                    Box.between(
                            (x - .15f * w - if (yaw < 0f) side else 0f) / bgr.cols(),
                            (y - .28f * h) / bgr.rows(),
                            (x + 1.15f * w + if (yaw > 0f) side else 0f) / bgr.cols(),
                            (y + 1.15f * h) / bgr.rows(),
                        )
                        ?.let { add(Candidate(it, "face", r[14])) }
                }
            }
        } finally {
            detected.release()
            input.release()
            bgr.release()
        }
    }

    // NanoDet-Plus m 1.5x, 416px. Letterbox and normalize in the same channel
    // order as the OpenCV Zoo reference. Class 0 is COCO "person".
    private fun people(rgba: Mat): List<Candidate> {
        val m = 416
        val scale = m.toDouble() / max(rgba.cols(), rgba.rows())
        val w = max(1, (rgba.cols() * scale).roundToInt())
        val h = max(1, (rgba.rows() * scale).roundToInt())
        val left = (m - w) / 2
        val top = (m - h) / 2
        val small = Mat()
        val rgb = Mat()
        val padded = Mat()
        val norm = Mat()
        val outputs = mutableListOf<Mat>()
        try {
            Imgproc.resize(
                rgba,
                small,
                Size(w.toDouble(), h.toDouble()),
                0.0,
                0.0,
                Imgproc.INTER_AREA,
            )
            Imgproc.cvtColor(small, rgb, Imgproc.COLOR_RGBA2RGB)
            Core.copyMakeBorder(
                rgb,
                padded,
                top,
                m - h - top,
                left,
                m - w - left,
                Core.BORDER_CONSTANT,
                Scalar.all(0.0),
            )
            padded.convertTo(norm, CvType.CV_32FC3)
            Core.subtract(norm, Scalar(103.53, 116.28, 123.675), norm)
            Core.multiply(norm, Scalar(1 / 57.375, 1 / 57.12, 1 / 58.395), norm)
            val blob = Dnn.blobFromImage(norm)
            try {
                personNet.setInput(blob)
                personNet.forward(outputs, personNet.unconnectedOutLayersNames)
            } finally {
                blob.release()
            }

            val candidates = mutableListOf<Candidate>()
            for (cls in outputs.filter { it.size(it.dims() - 1) == 80 }) {
                val rows = (cls.total() / 80).toInt()
                val reg =
                    outputs.single { it.size(it.dims() - 1) == 32 && it.total() == rows * 32L }
                val grid = sqrt(rows.toDouble()).roundToInt()
                val stride = listOf(8, 16, 32, 64).first { m / it == grid }
                val scores = FloatArray(rows * 80)
                val distances = FloatArray(rows * 32)
                cls.get(IntArray(cls.dims()), scores)
                reg.get(IntArray(reg.dims()), distances)
                for (i in 0 until rows) {
                    val score = scores[i * 80]
                    if (score < .35f || (1 until 80).any { scores[i * 80 + it] > score }) continue
                    val x = (i % grid) * stride + (stride - 1) * .5f
                    val y = (i / grid) * stride + (stride - 1) * .5f
                    fun edge(side: Int): Float {
                        val base = i * 32 + side * 8
                        val peak = (0..7).maxOf { distances[base + it] }
                        var sum = 0.0
                        var weighted = 0.0
                        for (j in 0..7) {
                            val prob = exp((distances[base + j] - peak).toDouble())
                            sum += prob
                            weighted += j * prob
                        }
                        return (weighted / sum * stride).toFloat()
                    }
                    val box =
                        Box.between(
                            (x - edge(0) - left) / w,
                            (y - edge(1) - top) / h,
                            (x + edge(2) - left) / w,
                            (y + edge(3) - top) / h,
                        ) ?: continue
                    candidates.add(Candidate(box, "person", score))
                }
            }
            val kept = mutableListOf<Candidate>()
            for (c in candidates.sortedByDescending { it.confidence }) {
                if (kept.none { it.box.overlap(c.box) > .55f }) kept.add(c)
            }
            return kept.map { c ->
                val b = c.box
                // A wide pose can include extended arms or clothes beyond the detector's torso.
                val aspect = b.width * w / (b.height * h)
                val horizontal = .04f + ((aspect - .4f) * .35f).coerceIn(0f, .17f)
                c.copy(
                    box =
                        Box.between(
                            b.left - horizontal * b.width,
                            b.top - .04f * b.height,
                            b.right + horizontal * b.width,
                            b.bottom + .04f * b.height,
                        ) ?: b
                )
            }
        } finally {
            outputs.forEach { it.release() }
            small.release()
            rgb.release()
            padded.release()
            norm.release()
        }
    }
}
