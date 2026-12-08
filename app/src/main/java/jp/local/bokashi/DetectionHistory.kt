package jp.local.bokashi

/** Retain unmatched proposals until they return or an editor anchor resets the scene. */
class DetectionHistory {
    private var prior = emptyList<Candidate>()

    fun clear() {
        prior = emptyList()
    }

    fun update(current: List<Candidate>, reset: Boolean): Int {
        val unmatched = if (reset) mutableListOf() else prior.toMutableList()
        for (next in current.sortedByDescending { it.confidence }) {
            val best =
                unmatched.indices
                    .filter { unmatched[it].kind == next.kind }
                    .maxByOrNull { unmatched[it].box.overlap(next.box) } ?: continue
            if (unmatched[best].box.overlap(next.box) > .12f) unmatched.removeAt(best)
        }
        prior = current + unmatched
        return unmatched.size
    }
}
