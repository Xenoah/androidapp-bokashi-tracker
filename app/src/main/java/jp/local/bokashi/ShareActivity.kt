package jp.local.bokashi

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.WindowManager
import android.widget.ProgressBar
import java.util.UUID

/** The same ID follows a share across rotation, service completion and notification taps. */
internal class SharedTransfer(ctx: Context) : JobStorage(ctx, "shared-transfer") {
    val id
        get() = prefs.getString("id", null)

    val editor
        get() = prefs.getString("editor", null)

    fun begin(id: UUID) {
        check(
            prefs
                .edit()
                .clear()
                .putString("id", id.toString())
                .putString("phase", "queued")
                .putString("message", "共有された素材を読み込み中…")
                .commit()
        )
    }

    fun ready(video: Boolean) {
        check(prefs.edit().putString("editor", if (video) "video" else "photo").commit())
    }

    fun viewed() {
        prefs.edit().putBoolean("viewed", true).apply()
    }

    fun pending(): Boolean =
        id != null && !prefs.getBoolean("viewed", false) && (editor != null || state().running)

    fun launcherIntent() =
        Intent.makeMainActivity(android.content.ComponentName(context, MainActivity::class.java))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            .putExtra(EXTRA_ID, id)

    fun progressIntent() =
        Intent(context, ShareActivity::class.java)
            .setAction(SHOW)
            .putExtra("share_id", id)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP)

    companion object {
        const val EXTRA_ID = "jp.local.bokashi.SHARED_EDIT"
        const val SHOW = "jp.local.bokashi.SHOW_SHARED_EDIT"
    }
}

class ShareActivity : StudioActivity() {
    private val transfer by lazy { SharedTransfer(this) }
    private val handler = Handler(Looper.getMainLooper())
    private var id: UUID? = null
    private var submitted = false
    private var stopped = false
    private var error: String? = null
    private lateinit var progressText: android.widget.TextView
    private lateinit var progress: ProgressBar
    private val observe =
        object : Runnable {
            override fun run() {
                if (isFinishing || stopped || error != null) return
                inspect()
                if (!isFinishing && error == null) handler.postDelayed(this, 250)
            }
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        id = state?.getString("share_id")?.let(UUID::fromString)
        submitted = state?.getBoolean("submitted") ?: false
        error = state?.getString("error")
        if (error != null) showError(requireNotNull(error)) else waiting()
    }

    private fun waiting() {
        page("共有から取り込み")
        progressText = text("共有された素材を読み込んでいます…", 20, ink, true)
        add(progressText, top = 24)
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal)
        progress.isIndeterminate = true
        add(progress, 24, 16)
        add(
            button("取り込みをキャンセル") {
                if (id?.toString() == transfer.id && MediaJob.importing) MediaJob.interrupt()
                finish()
            },
            48,
            16,
        )
    }

    override fun onNewIntent(next: Intent) {
        super.onNewIntent(next)
        setIntent(next)
        id = null
        submitted = false
        error = null
        waiting()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("share_id", id?.toString())
        out.putBoolean("submitted", submitted)
        out.putString("error", error)
    }

    override fun onResume() {
        super.onResume()
        stopped = false
        handler.post(observe)
    }

    override fun onPause() {
        stopped = true
        handler.removeCallbacks(observe)
        super.onPause()
    }

    private fun inspect() {
        try {
            if (!submitted) {
                if (intent.action == SharedTransfer.SHOW) {
                    val wanted = intent.getStringExtra("share_id")
                    require(wanted != null && wanted == transfer.id) { "この共有の編集は終了しています。" }
                    id = UUID.fromString(wanted)
                } else {
                    val input = SharedMedia.input(intent)
                    val token = id ?: UUID.randomUUID().also { id = it }
                    if (token.toString() != transfer.id) MediaJob.startShare(this, input, token)
                    // The Sharesheet may give SEND its own document task. Move the progress
                    // screen into the launcher task while the receiver is still in front.
                    submitted = true
                    startActivity(transfer.launcherIntent())
                    finish()
                    return
                }
                submitted = true
            }
            require(id.toString() == transfer.id) { "この共有の編集は終了しています。" }
            val destination =
                when (transfer.editor) {
                    "photo" ->
                        Intent(this, MainActivity::class.java).putExtra("restore_photo", true)
                    "video" -> Intent(this, VideoActivity::class.java)
                    else -> null
                }
            if (destination != null) {
                val source =
                    if (transfer.editor == "photo") PhotoStore(this).request()?.uri
                    else VideoStore(this).project()?.uri
                if (!SharedMedia.matches(this, requireNotNull(id), source)) {
                    transfer.viewed()
                    showError("この共有の編集は終了しています。")
                    return
                }
                startActivity(
                    destination.addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK
                    )
                )
                transfer.viewed()
                finish()
            } else if (!MediaJob.active) {
                val s = transfer.state()
                SharedMedia.removeInterrupted(this, requireNotNull(id))
                transfer.viewed()
                showError(
                    if (s.running) "取り込みが中断されました。元のアプリからもう一度共有してください。"
                    else s.message.ifEmpty { "ファイルを読み込めませんでした。" }
                )
            } else {
                val state = transfer.state()
                progressText.text = state.message
                progress.isIndeterminate = state.phase != "share" || state.percent < 0
                if (!progress.isIndeterminate) progress.progress = state.percent
            }
        } catch (e: Exception) {
            showError(SharedMedia.errorMessage(e))
        }
    }

    private fun showError(message: String) {
        error = message
        page("共有から取り込み")
        add(text(message, 18), top = 24)
        add(button("閉じる", true) { finish() }, 48, 18)
    }
}
