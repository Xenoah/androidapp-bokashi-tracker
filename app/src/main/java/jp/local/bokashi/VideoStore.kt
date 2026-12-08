package jp.local.bokashi

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.MediaStore
import android.util.AtomicFile
import org.json.JSONArray
import org.json.JSONObject
import java.io.*
import java.util.UUID

data class Project(val id:String,val uri:Uri,val sample:Boolean,val revision:Int=0,
                   val anchors:Map<Int,Anchor> = emptyMap(),val faces:Boolean=false,val people:Boolean=false,
                   val strength:Int=5,val coverGaps:Boolean=false)
data class JobState(val phase:String="idle",val message:String="",val percent:Int=0,val output:String="") {
    val running get() = phase in listOf("queued","analysis","export")
}
class VideoStore(val context:Context) {
    val prefs=context.getSharedPreferences("video",Context.MODE_PRIVATE)
    private val planFile=AtomicFile(File(context.filesDir,"video-plan.bin"))
    fun project():Project? {
        val o=prefs.getString("project",null)?.let(::JSONObject) ?: return null
        val a=o.getJSONArray("anchors")
        val anchors=buildMap {
            for(i in 0 until a.length()) {
                val row=a.getJSONObject(i);val b=row.getJSONArray("boxes")
                val boxes=(0 until b.length()).map {
                    val v=b.getJSONArray(it)
                    Box(v.getDouble(0).toFloat(),v.getDouble(1).toFloat(),v.getDouble(2).toFloat(),v.getDouble(3).toFloat())
                }
                put(row.getInt("frame"),Anchor(boxes,row.getBoolean("auto")))
            }
        }
        return Project(o.getString("id"),Uri.parse(o.getString("uri")),o.getBoolean("sample"),o.getInt("rev"),
            anchors,o.getBoolean("faces"),o.getBoolean("people"),o.getInt("strength"),o.getBoolean("cover"))
    }
    fun save(p:Project) {
        val a=JSONArray()
        for((i,anchor) in p.anchors) {
            val boxes=JSONArray()
            for(b in anchor.boxes) boxes.put(JSONArray(listOf(b.left,b.top,b.right,b.bottom)))
            a.put(JSONObject().put("frame",i).put("auto",anchor.auto).put("boxes",boxes))
        }
        val json=JSONObject().put("id",p.id).put("uri",p.uri.toString()).put("sample",p.sample)
            .put("rev",p.revision).put("anchors",a).put("faces",p.faces).put("people",p.people)
            .put("strength",p.strength).put("cover",p.coverGaps)
        check(prefs.edit().putString("project",json.toString()).commit()) { "編集内容を保存できませんでした。" }
    }
    fun create(uri:Uri,sample:Boolean):Project {
        val old=project()
        val p=Project(UUID.randomUUID().toString(),uri,sample)
        save(p);planFile.delete();state(JobState())
        if(old!=null && old.uri!=uri && !old.sample) runCatching {
            context.contentResolver.releasePersistableUriPermission(old.uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return p
    }
    fun state():JobState = JobState(prefs.getString("phase","idle")!!,prefs.getString("message","")!!,
        prefs.getInt("percent",0),prefs.getString("output","")!!)
    fun state(s:JobState) { prefs.edit().putString("phase",s.phase).putString("message",s.message)
        .putInt("percent",s.percent).putString("output",s.output).apply() }
    fun pending(uri:Uri?) { check(prefs.edit().putString("pending",uri?.toString()).commit()) }
    fun recover() {
        if(VideoJob.active) return
        prefs.getString("pending",null)?.let { raw ->
            val uri=Uri.parse(raw);val resolver=context.contentResolver
            resolver.query(uri,arrayOf(MediaStore.MediaColumns.IS_PENDING),null,null,null)?.use { c ->
                if(c.moveToFirst() && c.getInt(0)==1) resolver.delete(uri,null,null)
            }
            pending(null)
        }
        if(state().running) state(JobState("interrupted","処理が中断されました。保存済みの枠から再実行できます。"))
    }
    fun writePlan(p:Project,plan:Plan) {
        val stream=planFile.startWrite()
        try {
            val out=DataOutputStream(BufferedOutputStream(stream))
            out.writeUTF(p.id);out.writeInt(p.revision);out.writeInt(plan.frames.size)
            for(f in plan.frames) {
                out.writeLong(f.pts);out.writeUTF(f.issue);out.writeInt(f.boxes.size)
                for(b in f.boxes) { out.writeFloat(b.left);out.writeFloat(b.top);out.writeFloat(b.right);out.writeFloat(b.bottom) }
            }
            out.flush();planFile.finishWrite(stream)
        } catch(e:Throwable) { planFile.failWrite(stream);throw e }
    }
    fun plan(p:Project):Plan? {
        if(!planFile.baseFile.exists()) return null
        return DataInputStream(BufferedInputStream(planFile.openRead())).use { input ->
            if(input.readUTF()!=p.id || input.readInt()!=p.revision) return null
            val size=input.readInt()
            val frames=List(size) {
                val time=input.readLong();val issue=input.readUTF()
                FrameMark(time,List(input.readInt()) { Box(input.readFloat(),input.readFloat(),input.readFloat(),input.readFloat()) },issue)
            }
            Plan(frames)
        }
    }
}
