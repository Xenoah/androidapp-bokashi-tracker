package jp.local.bokashi

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.AtomicFile
import java.io.*
import java.util.UUID
import org.json.JSONArray
import org.json.JSONObject

data class Project(
    val id: String,
    val uri: Uri,
    val sample: Boolean,
    val revision: Int = 0,
    val anchors: Map<Int, Anchor> = emptyMap(),
    val faces: Boolean = false,
    val people: Boolean = false,
    val strength: Int = 5,
    val coverGaps: Boolean = false,
    val smart: Boolean = true,
    val detail: Boolean = false,
    val confirmedEntries: Set<Int> = emptySet(),
    val minimumFaces: Int = 0,
    val minimumPeople: Int = 0,
    val checkedRevision: Int = -1,
    val checkedSource: String = "",
    val entrySource: String = "",
) {
    fun uncheckedAutomaticStart(plan: Plan): Int? {
        if (!faces && !people) return null
        if (checkedRevision == revision && checkedSource == plan.sourceSignature) return null
        if (coverGaps && plan.frames.all { it.issue.isNotEmpty() }) return null
        if (anchors[0]?.auto != false) return 0
        return anchors.entries
            .filter { it.value.auto && it.key in plan.frames.indices }
            .minOfOrNull { it.key }
    }
}

class VideoStore(context: Context) : JobStorage(context, "video") {
    override fun currentEditId(): String? = project()?.id

    private companion object {
        const val REVIEW_VERSION = 4
    }

    private val planFile = AtomicFile(File(context.filesDir, "video-plan.bin"))

    fun project(): Project? {
        val o = prefs.getString("project", null)?.let(::JSONObject) ?: return null
        val a = o.getJSONArray("anchors")
        val anchors = buildMap {
            for (i in 0 until a.length()) {
                val row = a.getJSONObject(i)
                val b = row.getJSONArray("boxes")
                val boxes =
                    (0 until b.length()).map {
                        val v = b.getJSONArray(it)
                        Box(
                            v.getDouble(0).toFloat(),
                            v.getDouble(1).toFloat(),
                            v.getDouble(2).toFloat(),
                            v.getDouble(3).toFloat(),
                        )
                    }
                put(row.getInt("frame"), Anchor(boxes, row.getBoolean("auto")))
            }
        }
        val currentApproval = o.optBoolean("poseBounds") && (!o.getBoolean("people") || o.optBoolean("widePoseBounds"))
        return Project(
            o.getString("id"),
            Uri.parse(o.getString("uri")),
            o.getBoolean("sample"),
            o.getInt("rev"),
            anchors,
            o.getBoolean("faces"),
            o.getBoolean("people"),
            o.getInt("strength"),
            o.getBoolean("cover"),
            o.optBoolean("smart", true),
            o.optBoolean("detail", false),
            o.optJSONArray("entries")
                ?.let { rows -> (0 until rows.length()).map(rows::getInt).toSet() }
                .orEmpty(),
            o.optInt("minimumFaces", 0),
            o.optInt("minimumPeople", 0),
            if (currentApproval) o.optInt("checkedRevision", -1) else -1,
            if (currentApproval) o.optString("checkedSource", "") else "",
            o.optString("entrySource", ""),
        )
    }

    fun save(p: Project) {
        val a = JSONArray()
        for ((i, anchor) in p.anchors) {
            val boxes = JSONArray()
            for (b in anchor.boxes) boxes.put(JSONArray(listOf(b.left, b.top, b.right, b.bottom)))
            a.put(JSONObject().put("frame", i).put("auto", anchor.auto).put("boxes", boxes))
        }
        val json =
            JSONObject()
                .put("id", p.id)
                .put("uri", p.uri.toString())
                .put("sample", p.sample)
                .put("rev", p.revision)
                .put("anchors", a)
                .put("faces", p.faces)
                .put("people", p.people)
                .put("strength", p.strength)
                .put("cover", p.coverGaps)
                .put("smart", p.smart)
                .put("detail", p.detail)
                .put("entries", JSONArray(p.confirmedEntries.sorted()))
                .put("minimumFaces", p.minimumFaces)
                .put("minimumPeople", p.minimumPeople)
                .put("poseBounds", true)
                .put("widePoseBounds", true)
                .put("checkedRevision", p.checkedRevision)
                .put("checkedSource", p.checkedSource)
                .put("entrySource", p.entrySource)
        check(prefs.edit().putString("project", json.toString()).commit()) { "編集内容を保存できませんでした。" }
    }

    fun create(uri: Uri, sample: Boolean): Project {
        val old = project()
        val p = Project(UUID.randomUUID().toString(), uri, sample)
        save(p)
        planFile.delete()
        state(JobState())
        if (old != null && old.uri != uri && !old.sample)
            runCatching {
                context.contentResolver.releasePersistableUriPermission(
                    old.uri,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        if (old?.uri != uri) SharedMedia.removeIfUnused(context, old?.uri)
        return p
    }

    fun writePlan(p: Project, plan: Plan) {
        val stream = planFile.startWrite()
        try {
            val out = DataOutputStream(BufferedOutputStream(stream))
            out.writeUTF(p.id)
            out.writeInt(p.revision)
            out.writeInt(plan.frames.size)
            for (f in plan.frames) {
                out.writeLong(f.pts)
                out.writeUTF(f.issue)
                out.writeInt(f.boxes.size)
                for (b in f.boxes) {
                    out.writeFloat(b.left)
                    out.writeFloat(b.top)
                    out.writeFloat(b.right)
                    out.writeFloat(b.bottom)
                }
            }
            out.writeUTF(requireNotNull(plan.sourceSignature))
            out.writeInt(REVIEW_VERSION)
            out.flush()
            planFile.finishWrite(stream)
        } catch (e: Throwable) {
            planFile.failWrite(stream)
            throw e
        }
    }

    fun plan(p: Project): Plan? {
        if (!planFile.baseFile.exists()) return null
        return DataInputStream(BufferedInputStream(planFile.openRead())).use { input ->
            if (input.readUTF() != p.id || input.readInt() != p.revision) return null
            val size = input.readInt()
            val frames =
                List(size) {
                    val time = input.readLong()
                    val issue = input.readUTF()
                    FrameMark(
                        time,
                        List(input.readInt()) {
                            Box(
                                input.readFloat(),
                                input.readFloat(),
                                input.readFloat(),
                                input.readFloat(),
                            )
                        },
                        issue,
                    )
                }
            // Older plans have no source signature. Keep their keyframes and require a new
            // analysis.
            val signature =
                try {
                    input.readUTF()
                } catch (_: EOFException) {
                    return null
                }
            if (!signature.matches(Regex("[0-9a-f]{64}"))) return null
            val version =
                try {
                    input.readInt()
                } catch (_: EOFException) {
                    0
                }
            if (version !in 0..REVIEW_VERSION) return null
            if ((version < 3 && p.faces) || (version < 4 && p.people)) return null
            if (version < 2 && p.smart && p.anchors.values.any { it.boxes.isNotEmpty() }) return null
            Plan(frames, signature)
        }
    }
}
