package jp.local.bokashi

import java.io.DataOutputStream
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/** Downsampled display-oriented YUV samples. Keep the seed appearance fixed in both directions. */
internal data class IntervalImage(val gray: GrayFrame, val blue: GrayFrame, val red: GrayFrame) {
    fun matches(box: Box, seed: IntervalImage, seedBox: Box): Boolean {
        var light = 0
        var chroma = 0
        for (y in 0 until 8) for (x in 0 until 8) {
            val dx = (x + .5f) / 8
            val dy = (y + .5f) / 8
            val u = box.left + dx * box.width
            val v = box.top + dy * box.height
            val oldU = seedBox.left + dx * seedBox.width
            val oldV = seedBox.top + dy * seedBox.height
            light += abs(gray.sample(u, v) - seed.gray.sample(oldU, oldV))
            chroma +=
                abs(blue.sample(u, v) - seed.blue.sample(oldU, oldV)) +
                    abs(red.sample(u, v) - seed.red.sample(oldU, oldV))
        }
        return light <= 64 * 26 && chroma <= 64 * 24
    }
}

internal fun overlapsSubject(box: Box, other: Box): Boolean {
    val width = max(0f, min(box.right, other.right) - max(box.left, other.left))
    val height = max(0f, min(box.bottom, other.bottom) - max(box.top, other.top))
    return width * height > .3f * min(box.width * box.height, other.width * other.height)
}

/** Only the part reached continuously from the chosen frame may be offered for review. */
internal class IntervalTracker(private val seed: IntervalImage, initial: Box) {
    private val tracker = PatchTracker(seed.gray, initial)
    private var previous = seed.gray
    private val original = initial
    private var stopped = false

    fun next(image: IntervalImage, otherMasks: List<Box>): Box? {
        val frame = image.gray
        if (stopped) return null
        val last = tracker.box
        val result = if (frame.differsFrom(previous)) null else tracker.advance(frame)
        if (
            result != null &&
                result.width / original.width in .7f..1.45f &&
                result.height / original.height in .7f..1.45f &&
                image.matches(result, seed, original) &&
                otherMasks.none { overlapsSubject(it, result) } &&
                PatchTracker(frame, result).advance(previous)?.overlap(last)?.let { it >= .72f } ==
                    true
        ) {
            previous = frame
            return result
        }
        stopped = true
        return null
    }
}

internal val fullFrame = Box(0f, 0f, 1f, 1f)

/** An empty box list records the explicit full-frame command for the whole span. */
internal data class IntervalRepair(
    val span: IntRange,
    val boxes: List<Box>,
    val revision: Int,
    val baseline: String,
    val confirmed: Boolean = true,
) {
    init {
        require(!span.isEmpty() && (boxes.isEmpty() || boxes.size == span.count()))
    }

    fun apply(frames: MutableList<FrameMark>, currentRevision: Int, anchors: Map<Int, Anchor>) {
        val full = boxes.isEmpty()
        val accepted =
            full ||
                (confirmed && revision == currentRevision && baseline == fingerprint(frames, span))
        for (i in span) {
            // A later explicit keyframe supplies the complete list of masks on that frame.
            if ((anchors[i]?.editedAtRevision ?: 0) > revision) continue
            val old = frames[i]
            val box = if (full) fullFrame else boxes[i - span.first]
            frames[i] =
                old.copy(
                    boxes = if (box in old.boxes) old.boxes else old.boxes + box,
                    issue = if (accepted) "" else old.issue.ifEmpty { "解析結果が変わりました。区間の枠を確認してください" },
                )
        }
    }

    companion object {
        fun fingerprint(frames: List<FrameMark>, span: IntRange): String {
            val digest = MessageDigest.getInstance("SHA-256")
            val discard =
                object : OutputStream() {
                    override fun write(b: Int) {}

                    override fun write(b: ByteArray, off: Int, len: Int) {}
                }
            DataOutputStream(DigestOutputStream(discard, digest)).use { out ->
                for (i in span) {
                    val mark = frames[i]
                    out.writeLong(mark.pts)
                    out.writeUTF(mark.issue)
                    out.writeInt(mark.boxes.size)
                    for (b in mark.boxes) {
                        out.writeFloat(b.left)
                        out.writeFloat(b.top)
                        out.writeFloat(b.right)
                        out.writeFloat(b.bottom)
                    }
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
