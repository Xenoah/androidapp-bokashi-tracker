package jp.local.bokashi

import android.content.Context
import android.net.Uri
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class PhotoRequest(val id: String, val uri: Uri?, val boxes: List<Box>, val strength: Int)

class PhotoStore(context: Context) : JobStorage(context, "photo") {
    fun prepare(uri: Uri?, boxes: List<Box>, strength: Int): String {
        val id = UUID.randomUUID().toString()
        val areas = JSONArray()
        boxes.forEach { b -> areas.put(JSONArray(listOf(b.left, b.top, b.right, b.bottom))) }
        val json =
            JSONObject()
                .put("id", id)
                .put("uri", uri?.toString().orEmpty())
                .put("boxes", areas)
                .put("strength", strength)
        check(prefs.edit().putString("request", json.toString()).commit())
        return id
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
        return PhotoRequest(
            obj.getString("id"),
            obj.getString("uri").takeIf { it.isNotEmpty() }?.let(Uri::parse),
            boxes,
            obj.getInt("strength"),
        )
    }

    fun export(check: () -> Unit, progress: Progress): Uri {
        val spec = requireNotNull(request())
        check()
        progress(5, 100)
        val source =
            spec.uri?.let { Pictures.decode(context, it, false) } ?: Pictures.peopleSample(context)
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
