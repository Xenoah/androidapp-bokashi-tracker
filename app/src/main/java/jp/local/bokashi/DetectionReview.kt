package jp.local.bokashi

/** Compare earlier detections only with later frames in the same editor-defined shot. */
internal class DetectionReview(size: Int) {
    companion object {
        private const val PREFIX = "後のコマで"

        fun needsEarlierReview(frame: FrameMark?) = frame?.issue?.startsWith(PREFIX) == true
    }

    private val faceCounts = IntArray(size)
    private val personCounts = IntArray(size)
    private val starts = BooleanArray(size)

    fun observe(index: Int, candidates: List<Candidate>, startsShot: Boolean) {
        faceCounts[index] = candidates.count { it.kind == "face" }
        personCounts[index] = candidates.count { it.kind == "person" }
        starts[index] = startsShot
    }

    fun belowMinimum(index: Int, minimumFaces: Int, minimumPeople: Int, detectedFaces: Int = faceCounts[index]): String {
        val counts = buildList {
            if (detectedFaces < minimumFaces) add("顔 ${detectedFaces} / ${minimumFaces}件")
            if (personCounts[index] < minimumPeople)
                add("全身 ${personCounts[index]} / ${minimumPeople}件")
        }
        return if (counts.isEmpty()) "" else "指定した最低数に届きません（${counts.joinToString("・")}）"
    }

    fun manual(index: Int) {
        starts[index] = true
        faceCounts[index] = -1
    }

    fun markEarlierMisses(frames: MutableList<FrameMark>, entries: Set<Int> = emptySet()) {
        var facesLater = 0
        var peopleLater = 0
        for (i in frames.indices.reversed()) {
            val faces = faceCounts[i]
            val people = personCounts[i]
            if (faces >= 0) {
                if (frames[i].issue.isEmpty() && (faces < facesLater || people < peopleLater)) {
                    val subject =
                        when {
                            faces < facesLater && people < peopleLater -> "顔と全身"
                            faces < facesLater -> "顔"
                            else -> "全身"
                        }
                    frames[i] =
                        frames[i].copy(issue = "${PREFIX}${subject}の候補が増えています。登場前か見落としかを確認してください")
                }
                facesLater = maxOf(facesLater, faces)
                peopleLater = maxOf(peopleLater, people)
            }
            if (starts[i] || i in entries) {
                facesLater = 0
                peopleLater = 0
            }
        }
    }
}
