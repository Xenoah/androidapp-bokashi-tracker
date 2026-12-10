package jp.local.bokashi

import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sqrt

/** A person detection and the colour distribution of the middle of its shirt. */
internal data class TurnBody(
    val box: Box,
    val shirt: FloatArray,
    val usable: Boolean,
    val needsFace: Boolean = false,
)

internal fun AnalysisFrame.turnBody(person: Candidate): TurnBody {
    val b = person.box
    val aspect = b.width * bitmap.width / (b.height * bitmap.height)
    return TurnBody(
        b,
        shirtColour(b),
        aspect in .12f..1.05f &&
            b.top > .002f &&
            b.height * bitmap.height >= 45,
        needsFace = person.confidence < .48f,
    )
}

internal fun AnalysisFrame.shirtColour(b: Box): FloatArray =
    colors(
        Box(
            b.left + .35f * b.width,
            b.top + .24f * b.height,
            b.right - .35f * b.width,
            b.top + .50f * b.height,
        )
    )

/**
 * Connect neighbouring person detections only on an unambiguous continuous path. A real face
 * anchors the height of the head mask. Until that happens, retain just frame numbers and rectangles
 * for the uninterrupted prefix, never video pictures.
 */
internal class TurnHeads(private val put: (Int, Candidate?, Box) -> Unit) {
    private class Track(val originalShirt: FloatArray, var last: TurnBody) {
        var headDepth: Float? = null
        var dx = 0f
        var dy = 0f
        val prefix = mutableListOf<Pair<Int, Box>>()
    }

    private var previous = emptyList<Track>()

    fun reset() {
        previous = emptyList()
    }

    private fun close(a: Box, b: Box): Boolean =
        b.height / a.height in .72f..1.39f &&
            b.width / a.width in .42f..2.38f &&
            abs((a.top + a.bottom) - (b.top + b.bottom)) < .40f * min(a.height, b.height) &&
            abs((a.left + a.right) - (b.left + b.right)) < 1.30f * min(a.width, b.width) &&
            a.overlap(b) >= .25f

    private fun colourScore(a: FloatArray, b: FloatArray): Float {
        var score = 0f
        for (i in a.indices) score += sqrt(a[i] * b[i])
        return score
    }

    private fun headFits(face: Box, person: Box): Boolean {
        val cx = (face.left + face.right) / 2
        val cy = (face.top + face.bottom) / 2
        return cx in person.left..person.right &&
            cy in (person.top - .03f * person.height)..(person.top + .32f * person.height) &&
            face.bottom < person.top + .49f * person.height &&
            face.width <= person.width * 1.12f
    }

    private fun mask(body: Box, depth: Float, observed: Box? = null): Box {
        val left = body.left - .05f * body.width
        val top = body.top - .045f * body.height
        val right = body.right + .05f * body.width
        val bottom = body.top + depth * body.height
        return Box(
            min(left, observed?.left ?: left).coerceAtLeast(0f),
            min(top, observed?.top ?: top).coerceAtLeast(0f),
            max(right, observed?.right ?: right).coerceAtMost(1f),
            max(bottom, observed?.bottom ?: bottom).coerceAtMost(1f),
        )
    }

    // Side profiles can retain a real face detection while the full-body detector
    // misses the narrow silhouette. Use it only with one plausible predecessor
    // and the same measured shirt. No proposal can coast on motion alone.
    private fun withProfileSupport(
        detected: List<TurnBody>,
        faces: List<Candidate>,
        colour: (Box) -> FloatArray,
    ): List<TurnBody> {
        val extra = mutableListOf<TurnBody>()
        val unseen = previous.filter { t -> detected.none { close(t.last.box, it.box) } }
        val orphans = faces.filter { f -> detected.none { headFits(f.box, it.box) } }
        val pairs =
            orphans.map { f ->
                unseen.filter { track ->
                    val b = track.last.box
                    val cx = (f.box.left + f.box.right) / 2
                    val cy = (f.box.top + f.box.bottom) / 2
                    abs(cx - (b.left + b.right) / 2) <= b.width * .58f &&
                        cy in (b.top - b.height * .02f)..(b.top + b.height * .29f) &&
                        f.box.width <= b.width &&
                        f.box.height in (b.height * .06f)..(b.height * .33f)
                }
            }
        for ((i, face) in orphans.withIndex()) {
            val track = pairs[i].singleOrNull() ?: continue
            if (pairs.count { track in it } != 1) continue
            val b = track.last.box
            val centred =
                b.move(
                    (face.box.left + face.box.right - b.left - b.right) / 2,
                    (face.box.top + face.box.bottom) / 2 - (b.top + b.height * .14f),
                )
            // The face centre moves towards the nose in profile. Test the measured shirt
            // both under that face and along its prior motion, within the same head area.
            val forecast = b.move(track.dx, track.dy)
            val positions = listOf(
                forecast, centred, centred.move(.14f * b.width, 0f),
                centred.move(-.14f * b.width, 0f),
            ).distinct().filter { close(b, it) && headFits(face.box, it) }
            var bestScore = .78f
            var best: TurnBody? = null
            for (position in positions) {
                val shirt = colour(position)
                val score = min(colourScore(shirt, track.last.shirt), colourScore(shirt, track.originalShirt))
                if (score >= bestScore) {
                    bestScore = score
                    best = TurnBody(position, shirt, true)
                }
            }
            best?.let(extra::add)
        }
        return if (extra.isEmpty()) detected else detected + extra
    }

    /** Returns true if a blocked association needs an editor's review on this frame. */
    fun observe(
        index: Int,
        detected: List<TurnBody>,
        faces: List<Candidate>,
        colour: (Box) -> FloatArray,
    ): Boolean {
        val bodies = withProfileSupport(detected, faces, colour)
        val matches = bodies.map { current -> previous.filter { close(it.last.box, current.box) } }
        val faceMatches = bodies.map { body -> faces.filter { headFits(it.box, body.box) } }
        val next = mutableListOf<Track>()
        var uncertain = false
        for ((i, body) in bodies.withIndex()) {
            val nearby = matches[i]
            val matchedFaces = faceMatches[i]
            // Reject overlaps even if one of the two detections has a low score.
            val overlap =
                bodies.indices.any { j -> j != i && overlapsSubject(body.box, bodies[j].box) }
            if (
                !body.usable ||
                    (body.needsFace && matchedFaces.size != 1) ||
                    overlap ||
                    matchedFaces.size > 1 ||
                    matchedFaces.any { f -> faceMatches.count { f in it } != 1 } ||
                    nearby.size > 1 ||
                    nearby.any { t -> matches.count { t in it } != 1 }
            ) {
                uncertain =
                    uncertain ||
                        nearby.any { it.headDepth != null } ||
                        matchedFaces.isNotEmpty() ||
                        overlap
                continue
            }
            val old = nearby.singleOrNull()
            val same =
                old != null &&
                    colourScore(body.shirt, old.last.shirt) >= .78f &&
                    colourScore(body.shirt, old.originalShirt) >= .78f
            if (old != null && !same && old.headDepth != null) uncertain = true
            val track = if (same) requireNotNull(old) else Track(body.shirt, body)
            val last = track.last.box
            track.dx = ((body.box.left + body.box.right - last.left - last.right) / 2)
                .coerceIn(-.35f * last.width, .35f * last.width)
            track.dy = ((body.box.top + body.box.bottom - last.top - last.bottom) / 2)
                .coerceIn(-.12f * last.height, .12f * last.height)
            track.last = body
            val face = matchedFaces.singleOrNull()
            if (face != null) {
                val depth =
                    ((face.box.bottom - body.box.top) / body.box.height + .08f).coerceIn(.29f, .57f)
                track.headDepth = depth
                for ((frame, box) in track.prefix) put(frame, null, mask(box, depth))
                track.prefix.clear()
                put(index, face, mask(body.box, depth, face.box))
            } else {
                val depth = track.headDepth
                if (depth == null) track.prefix.add(index to body.box)
                else put(index, null, mask(body.box, depth))
            }
            next.add(track)
        }
        previous = next
        return uncertain
    }
}
