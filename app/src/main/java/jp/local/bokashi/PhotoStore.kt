package jp.local.bokashi

import android.content.Context
import android.net.Uri
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class PhotoRequest(
    val id: String,
    val uri: Uri?,
    val boxes: List<Box>,
    val strength: Int,
    val kinds: List<String> = boxes.map { "manual" },
    val faces: Boolean = true,
    val people: Boolean = false,
    val signature: String? = null,
    val detail: Boolean = false,
    val outputSize: PhotoSize? = null,
)

// Old automatic photo boxes carry no landmarks. Expand them horizontally when restored;
// a new detection pass can compute the pose-specific margin. Preserve every manual edit.
internal fun restorePhotoBoxes(boxes: List<Box>, kinds: List<String>, boundsVersion: Int): List<Box> {
    if (boundsVersion >= 2) return boxes
    return boxes.mapIndexed { index, b ->
        val extra = when (kinds.getOrNull(index)) {
            "face" -> if (boundsVersion == 0) .32f * b.width else 0f
            "person" -> if (boundsVersion == 0) .18f * b.width else .08f * b.width
            else -> 0f
        }
        b.copy(left = (b.left - extra).coerceAtLeast(0f), right = (b.right + extra).coerceAtMost(1f))
    }
}

class PhotoStore(context: Context) : JobStorage(context, "photo") {
    override fun currentEditId(): String? = request()?.id

    fun prepare(
        uri: Uri?,
        boxes: List<Box>,
        strength: Int,
        kinds: List<String> = boxes.map { "manual" },
        faces: Boolean = true,
        people: Boolean = false,
        signature: String? = null,
        detail: Boolean = false,
        outputSize: PhotoSize? = null,
    ): String {
        require(boxes.size == kinds.size)
        val previous = request()?.uri
        val id = UUID.randomUUID().toString()
        save(
            PhotoRequest(
                id,
                uri,
                boxes,
                strength,
                kinds,
                faces,
                people,
                signature,
                detail,
                outputSize,
            )
        )
        if (previous != uri) SharedMedia.removeIfUnused(context, previous)
        return id
    }

    private fun save(spec: PhotoRequest) {
        val (id, uri, boxes, strength) = spec
        val areas = JSONArray()
        boxes.forEach { b -> areas.put(JSONArray(listOf(b.left, b.top, b.right, b.bottom))) }
        val json =
            JSONObject()
                .put("id", id)
                .put("uri", uri?.toString().orEmpty())
                .put("boxes", areas)
                .put("boundsVersion", 2)
                .put("strength", strength)
                .put("kinds", JSONArray(spec.kinds))
                .put("faces", spec.faces)
                .put("people", spec.people)
                .put("signature", spec.signature.orEmpty())
                .put("detail", spec.detail)
                .apply {
                    spec.outputSize?.let {
                        put("outputWidth", it.width)
                        put("outputHeight", it.height)
                    }
                }
        check(prefs.edit().putString("request", json.toString()).commit())
    }

    fun request(): PhotoRequest? {
        val obj = JSONObject(prefs.getString("request", null) ?: return null)
        val arr = obj.getJSONArray("boxes")
        val boxes =
            (0 until arr.length()).map { i ->
                val b = arr.getJSONArray(i)
                Box(
                    b.getDouble(0).toFloat(),
                    b.getDouble(1).toFloat(),
                    b.getDouble(2).toFloat(),
                    b.getDouble(3).toFloat(),
                )
            }
        val kinds = boxes.indices.map { obj.optJSONArray("kinds")?.optString(it, "manual") ?: "manual" }
        return PhotoRequest(
            obj.getString("id"),
            obj.getString("uri").takeIf { it.isNotEmpty() }?.let(Uri::parse),
            restorePhotoBoxes(boxes, kinds, obj.optInt("boundsVersion", if (obj.optBoolean("poseBounds")) 1 else 0)),
            obj.getInt("strength"),
            kinds,
            obj.optBoolean("faces", true),
            obj.optBoolean("people", false),
            obj.optString("signature").takeIf { it.isNotEmpty() },
            obj.optBoolean("detail", false),
            if (obj.has("outputWidth") && obj.has("outputHeight"))
                PhotoSize(obj.getInt("outputWidth"), obj.getInt("outputHeight"))
            else null,
        )
    }

    fun detect(check: () -> Unit, progress: Progress): JobState {
        val spec = requireNotNull(request())
        require(spec.faces || spec.people)
        check()
        val frame =
            spec.uri?.let { Pictures.checkedDecode(context, it, true, spec.signature, check).first }
                ?: Pictures.peopleSample(context)
        val candidates =
            try {
                Detectors.get(context).detect(frame, spec.faces, spec.people, spec.detail) {
                    complete,
                    total ->
                    check()
                    progress(5 + complete * 90 / total, 100)
                }
            } finally {
                frame.recycle()
            }
        check()
        val manual = spec.boxes.filterIndexed { i, _ -> spec.kinds[i] == "manual" }
        save(
            spec.copy(
                boxes = manual + candidates.map { it.box },
                kinds = manual.map { "manual" } + candidates.map { it.kind },
            )
        )
        val faces = candidates.count { it.kind == "face" }
        val people = candidates.count { it.kind == "person" }
        return JobState("detected", "検出　顔 ${faces}件・全身 ${people}件。隠す場所を確認してください。", 100)
    }

    fun export(check: () -> Unit, progress: Progress): Uri {
        val spec = requireNotNull(request())
        check()
        progress(5, 100)
        val source =
            spec.uri?.let {
                Pictures.checkedDecode(context, it, false, spec.signature, check, spec.outputSize)
                    .first
            } ?: Pictures.peopleSample(context)
        try {
            check()
            progress(35, 100)
            val rendered = Pictures.render(source, spec.boxes, spec.strength)
            try {
                check()
                progress(75, 100)
                return Pictures.saveImage(context, rendered, ::pending, check)
            } finally {
                rendered.recycle()
            }
        } finally {
            source.recycle()
        }
    }
}
