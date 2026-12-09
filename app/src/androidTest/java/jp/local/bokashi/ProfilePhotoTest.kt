package jp.local.bokashi

import android.media.ExifInterface
import android.net.Uri
import androidx.test.platform.app.InstrumentationRegistry
import java.io.File
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.*
import org.junit.Test

class ProfilePhotoTest {
    @Test
    fun restoredPhotoKeepsManualEditsAndDoesNotExpandItsAutomaticBoxesTwice() {
        val ctx = InstrumentationRegistry.getInstrumentation().targetContext
        val store = PhotoStore(ctx)
        val face = Box(.05f, .2f, .35f, .6f)
        val body = Box(.56f, .1f, .99f, .85f)
        val hand = Box(.15f, .25f, .35f, .45f)
        val kinds = listOf("face", "person", "manual")
        val old = store.prepare(null, listOf(face, body, hand), 6, kinds)
        val json = JSONObject(store.prefs.getString("request", null)!!)
        json.remove("boundsVersion")
        json.remove("poseBounds")
        assertTrue(store.prefs.edit().putString("request", json.toString()).commit())
        val restored = requireNotNull(store.request())
        assertEquals(old, restored.id)
        assertEquals(hand, restored.boxes[2])
        assertEquals(0f, restored.boxes[0].left, 0f)
        assertEquals(1f, restored.boxes[1].right, 0f)
        assertEquals(restored.boxes, store.request()!!.boxes)
        store.prepare(null, restored.boxes, restored.strength, kinds)
        assertEquals(restored.boxes, store.request()!!.boxes)
        json.put("poseBounds", true)
        assertTrue(store.prefs.edit().putString("request", json.toString()).commit())
        val lastVersion = requireNotNull(store.request())
        assertEquals(face, lastVersion.boxes[0])
        assertTrue(lastVersion.boxes[1].left < body.left)
        assertEquals(hand, lastVersion.boxes[2])
    }

    @Test
    fun renderedFaceAndPersonCoverThePredeclaredProfileAndWidePose() = exportAnnotatedPhoto(false)

    @Test
    fun exifMirroredPortraitCoversTheOppositeSideOfTheProfileAndWidePose() = exportAnnotatedPhoto(true)

    private fun exportAnnotatedPhoto(mirrored: Boolean) {
        val inst = InstrumentationRegistry.getInstrumentation()
        val ctx = inst.targetContext
        val input = File(ctx.cacheDir, "generated-profile-holdout.jpg")
        inst.context.assets.open("platform-holdout.jpg").use { src -> input.outputStream().use(src::copyTo) }
        if (mirrored) ExifInterface(input).apply {
            setAttribute(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_FLIP_HORIZONTAL.toString())
            saveAttributes()
        }
        val prefix = if (mirrored) "mirror-profile" else "profile"
        val reference = JSONObject(inst.context.assets.open("platform-reference.json").bufferedReader().use { it.readText() })
        val subjects = reference.getJSONArray("subjects")
        val size = reference.getJSONArray("size")
        val report = JSONObject()
        val baseline = InstrumentationRegistry.getArguments().getString("measurePreviousBounds") == "true"
        val store = PhotoStore(ctx)
        store.recover()
        try {
            for (kind in listOf("face", "person")) {
                store.prepare(Uri.fromFile(input), emptyList(), 9, faces = kind == "face", people = kind == "person")
                store.detect({}, { _, _ -> })
                val boxes = requireNotNull(store.request()).boxes
                val refs = JSONArray()
                for (i in 0 until subjects.length()) {
                    val subject = subjects.getJSONObject(i)
                    val original = subject.optJSONArray(kind) ?: continue
                    val raw = if (mirrored) JSONArray(listOf(size.getInt(0) - original.getInt(2), original.getInt(1),
                        size.getInt(0) - original.getInt(0), original.getInt(3))) else original
                    val ref = Box(raw.getInt(0).toFloat() / size.getInt(0), raw.getInt(1).toFloat() / size.getInt(1),
                        raw.getInt(2).toFloat() / size.getInt(0), raw.getInt(3).toFloat() / size.getInt(1))
                    val best = boxes.maxBy { it.overlap(ref) }
                    refs.put(JSONObject().put("subject", subject.getString("label")).put("reference", raw)
                        .put("mask", JSONArray(listOf(best.left,best.top,best.right,best.bottom)))
                        .put("covered", best.contains(ref.left, ref.top) && best.contains(ref.right, ref.bottom)))
                }
                report.put(kind, refs)
                store.requireOutputSlot()
                val output = store.export({}, { _, _ -> })
                store.finish(JobState("done", "保存しました", 100, output.toString()))
                try {
                    TestEvidence.write(ctx, "$prefix-$kind.png", "image/png") { dst ->
                        ctx.contentResolver.openInputStream(output)!!.use { it.copyTo(dst) }
                    }
                } finally { ctx.contentResolver.delete(output,null,null) }
            }
        } finally {
            input.delete()
            TestEvidence.write(ctx,"$prefix-photo.json","application/json") { it.write(report.toString(2).toByteArray()) }
        }
        if (!baseline) for (kind in listOf("face", "person")) {
            val refs = report.getJSONArray(kind)
            for (i in 0 until refs.length()) assertTrue(refs.getJSONObject(i).toString(), refs.getJSONObject(i).getBoolean("covered"))
        }
    }
}
