package jp.local.bokashi

import android.content.Context
import android.net.Uri
import android.provider.MediaStore

data class JobState(
    val phase: String = "idle",
    val message: String = "",
    val percent: Int = 0,
    val output: String = "",
) {
    val running
        get() = phase in listOf("queued", "analysis", "export", "photo")
}

open class JobStorage(val context: Context, private val name: String) {
    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun state(): JobState =
        JobState(
            prefs.getString("phase", "idle")!!,
            prefs.getString("message", "")!!,
            prefs.getInt("percent", 0),
            prefs.getString("output", "")!!,
        )

    fun state(s: JobState) {
        prefs
            .edit()
            .putString("phase", s.phase)
            .putString("message", s.message)
            .putInt("percent", s.percent)
            .putString("output", s.output)
            .apply()
    }

    fun pending(uri: Uri?) {
        check(prefs.edit().putString("pending", uri?.toString()).commit())
    }

    fun recover() {
        if (
            (name == "video" && MediaJob.videoActive) ||
                (name == "photo" && MediaJob.active && !MediaJob.videoActive)
        )
            return
        prefs.getString("pending", null)?.let { raw ->
            val uri = Uri.parse(raw)
            val resolver = context.contentResolver
            resolver
                .query(uri, arrayOf(MediaStore.MediaColumns.IS_PENDING), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst() && c.getInt(0) == 1) resolver.delete(uri, null, null)
                }
            pending(null)
        }
        if (state().running) state(JobState("interrupted", "処理が中断されました。保存済みの枠から再実行できます。"))
    }
}
