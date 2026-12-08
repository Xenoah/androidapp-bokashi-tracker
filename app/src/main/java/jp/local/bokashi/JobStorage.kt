package jp.local.bokashi

import android.content.Context
import android.content.SharedPreferences
import android.net.Uri
import android.provider.MediaStore

data class JobState(
    val phase: String = "idle",
    val message: String = "",
    val percent: Int = 0,
    val output: String = "",
) {
    val running
        get() = phase in listOf("queued", "analysis", "export", "photo", "photo_detect")
}

open class JobStorage(val context: Context, private val name: String) {
    val prefs = context.getSharedPreferences(name, Context.MODE_PRIVATE)

    fun state(): JobState {
        val snapshot = prefs.all
        return JobState(
            snapshot["phase"] as? String ?: "idle",
            snapshot["message"] as? String ?: "",
            snapshot["percent"] as? Int ?: 0,
            snapshot["output"] as? String ?: "",
        )
    }

    private fun write(s: JobState): SharedPreferences.Editor =
        prefs
            .edit()
            .putString("phase", s.phase)
            .putString("message", s.message)
            .putInt("percent", s.percent)
            .putString("output", s.output)

    fun state(s: JobState) {
        write(s).apply()
    }

    // Keep the URI until the finished state is durable. A process can die
    // between MediaStore publication and the service's completion callback.
    fun pending(uri: Uri?) {
        if (uri != null) check(prefs.edit().putString("pending", uri.toString()).commit())
    }

    fun finish(s: JobState) {
        val edit = write(s)
        if (s.phase == "done") edit.remove("pending")
        check(edit.commit())
    }

    fun recover() {
        if (
            (name == "video" && MediaJob.videoActive) ||
                (name == "photo" && MediaJob.active && !MediaJob.videoActive)
        )
            return
        val uri = prefs.getString("pending", null)?.let(Uri::parse)
        if (uri != null) {
            val resolver = context.contentResolver
            val result = runCatching {
                requireNotNull(
                        resolver.query(
                            uri,
                            arrayOf(MediaStore.MediaColumns.IS_PENDING),
                            null,
                            null,
                            null,
                        )
                    )
                    .use { rows ->
                        when {
                            !rows.moveToFirst() -> false
                            rows.getInt(0) == 0 -> true
                            else -> {
                                resolver.delete(uri, null, null)
                                false
                            }
                        }
                    }
            }
            if (result.getOrNull() == true) {
                val message =
                    if (name == "photo") "「Pictures/Bokashi」に写真を保存しました。"
                    else "「Movies/Bokashi」に動画を保存しました。"
                finish(JobState("done", message, 100, uri.toString()))
                return
            }
            if (result.isSuccess) check(prefs.edit().remove("pending").commit())
        }
        if (state().running) finish(JobState("interrupted", "処理が中断されました。保存済みの枠から再実行できます。"))
    }
}
