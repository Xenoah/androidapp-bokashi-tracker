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
    private companion object {
        const val UNSETTLED_OUTPUT = "前回の保存先を確認できません。共有ストレージを利用できる状態にして、もう一度お試しください。"
    }

    protected open fun currentEditId(): String? = null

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
        if (uri == null) return
        val prior = prefs.getString("pending", null)
        check(prior == null || prior == uri.toString()) { UNSETTLED_OUTPUT }
        check(
            prefs
                .edit()
                .putString("pending", uri.toString())
                .putString("pendingEdit", currentEditId())
                .commit()
        )
    }

    fun requireOutputSlot() {
        check(!prefs.contains("pending")) { UNSETTLED_OUTPUT }
    }

    fun finish(s: JobState) {
        val edit = write(s)
        if (s.phase == "done") edit.remove("pending").remove("pendingEdit")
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
                                check(resolver.delete(uri, null, null) == 1) { UNSETTLED_OUTPUT }
                                false
                            }
                        }
                    }
            }
            if (result.isFailure) {
                finish(JobState("interrupted", UNSETTLED_OUTPUT))
                return
            }
            val editId = prefs.getString("pendingEdit", null)
            if (result.getOrThrow()) {
                val folder = if (name == "photo") "Pictures/Bokashi" else "Movies/Bokashi"
                if (editId != null && editId == currentEditId()) {
                    val item = if (name == "photo") "写真" else "動画"
                    finish(JobState("done", "「${folder}」に${item}を保存しました。", 100, uri.toString()))
                } else {
                    // Older versions did not record the editing session that owned the URI.
                    val kept = JobState("interrupted", "前回の出力は「${folder}」にあります。現在の編集を続けられます。")
                    check(write(kept).remove("pending").remove("pendingEdit").commit())
                }
                return
            }
            check(prefs.edit().remove("pending").remove("pendingEdit").commit())
        }
        if (state().running) finish(JobState("interrupted", "処理が中断されました。保存済みの枠から再実行できます。"))
    }
}
