package jp.local.bokashi

import android.content.Context
import android.util.AtomicFile
import java.io.*

/** Bind user-approved corrections to this edit and to the analyzed source bytes. */
internal class IntervalStore(context: Context) {
    private val file = AtomicFile(File(context.filesDir, "video-intervals.bin"))

    fun clear() = file.delete()

    fun read(project: Project, source: String, size: Int): List<IntervalRepair> {
        if (!file.baseFile.exists() && !File(file.baseFile.path + ".bak").exists())
            return emptyList()
        return DataInputStream(BufferedInputStream(file.openRead())).use { input ->
            if (input.readUTF() != project.id) return emptyList()
            val signature = input.readUTF()
            val count = input.readInt()
            if (count == 0) return emptyList()
            require(signature == source) { "区間修正後に素材が変わりました。動画を選び直してください。" }
            require(count >= 0 && count <= file.baseFile.length() / 16)
            List(count) {
                val span = input.readInt()..input.readInt()
                require(!span.isEmpty() && span.first >= 0 && span.last < size)
                val revision = input.readInt()
                val baseline = input.readUTF()
                val confirmed = input.readBoolean()
                val boxes =
                    if (input.readBoolean()) emptyList()
                    else
                        List(span.count()) {
                            Box(
                                input.readFloat(),
                                input.readFloat(),
                                input.readFloat(),
                                input.readFloat(),
                            )
                        }
                IntervalRepair(span, boxes, revision, baseline, confirmed)
            }
        }
    }

    fun write(project: Project, signature: String, repairs: List<IntervalRepair>) {
        val stream = file.startWrite()
        try {
            val out = DataOutputStream(BufferedOutputStream(stream))
            out.writeUTF(project.id)
            out.writeUTF(signature)
            out.writeInt(repairs.size)
            for (edit in repairs) {
                out.writeInt(edit.span.first)
                out.writeInt(edit.span.last)
                out.writeInt(edit.revision)
                out.writeUTF(edit.baseline)
                out.writeBoolean(edit.confirmed)
                out.writeBoolean(edit.boxes.isEmpty())
                for (b in edit.boxes) {
                    out.writeFloat(b.left)
                    out.writeFloat(b.top)
                    out.writeFloat(b.right)
                    out.writeFloat(b.bottom)
                }
            }
            out.flush()
            file.finishWrite(stream)
        } catch (failure: Throwable) {
            file.failWrite(stream)
            throw failure
        }
    }
}
