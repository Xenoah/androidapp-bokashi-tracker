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
class Detectors private constructor(private val context: Context) {
    companion object {
        @Volatile private var shared: Detectors? = null

        fun get(context: Context) =
            shared
                ?: synchronized(this) {
                    shared ?: Detectors(context.applicationContext).also { shared = it }
                }
    }

    init {
        check(OpenCVLoader.initLocal()) { "端末内の画像処理エンジンを起動できませんでした。" }
        Core.setNumThreads(min(4, Runtime.getRuntime().availableProcessors()))
    }

    private fun bytes(name: String) =
        MatOfByte().apply {
            val data = context.assets.open("models/$name").use { it.readBytes() }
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
        progress: Progress = { _, _ -> },
    ): List<Candidate> {
        val rgba = Mat()
        return try {
            Utils.bitmapToMat(bitmap, rgba)
            buildList {
                val total = listOf(faces, people).count { it }
                if (total == 0) return@buildList
                progress(0, total)
                if (faces) {
                    addAll(faces(rgba))
                    progress(1, total)
                }
                if (people) {
                    addAll(people(rgba))
                    progress(total, total)
                }
            }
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
                    Box.between(
                            (x - .15f * w) / bgr.cols(),
                            (y - .28f * h) / bgr.rows(),
                            (x + 1.15f * w) / bgr.cols(),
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
                c.copy(
                    box =
                        Box.between(
                            b.left - .04f * b.width,
                            b.top - .04f * b.height,
                            b.right + .04f * b.width,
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
