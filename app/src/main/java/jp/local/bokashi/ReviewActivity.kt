package jp.local.bokashi

import android.app.AlertDialog
import android.content.Intent
import android.media.MediaMetadataRetriever
import android.os.*
import android.view.WindowManager
import android.widget.*
import java.util.concurrent.Executors
import kotlin.math.*

/** Silent frame-by-frame review uses the source PTS and the plan that export reads. */
class ReviewActivity : StudioActivity() {
    private val work = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var project: Project
    private lateinit var clip: ClipInfo
    private lateinit var plan: Plan
    private lateinit var image: ImageView
    private lateinit var caption: TextView
    private lateinit var play: Button
    private var decoder: MediaMetadataRetriever? = null
    private var index = 0
    private var playing = false
    private var inFlight = false
    private var visible = false
    private var initialized = false
    private val next = Runnable {
        if (playing && visible && index < clip.times.lastIndex) render(index + 1)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        page("連続プレビュー")
        add(text("追跡結果を再生", 25, ink, true), top = 12)
        add(text("音声を消して各コマのモザイクを確認します。気になる位置で止めて修正できます。", 14, muted), top = 8)
        image =
            ImageView(this).apply {
                setBackgroundColor(ink)
                scaleType = ImageView.ScaleType.FIT_CENTER
                contentDescription = "追跡結果の連続プレビュー"
            }
        add(image, 260, 12)
        caption = text("準備しています…", 15)
        add(caption, top = 10)
        play =
            button("再生", true) {
                if (initialized) {
                    playing = !playing
                    if (playing && !inFlight)
                        render(if (index == clip.times.lastIndex) 0 else index)
                    if (!playing) handler.removeCallbacks(next)
                    updateButton()
                }
            }
        add(play, 48, 10)
        add(
            button("このコマを修正する") {
                if (initialized) {
                    setResult(RESULT_OK, Intent().putExtra("index", index))
                    finish()
                }
            },
            48,
            8,
        )
        add(button("編集に戻る") { finish() }, 48, 8)
        index = state?.getInt("index") ?: intent.getIntExtra("index", 0)
        work.execute {
            val result = runCatching {
                val store = VideoStore(this)
                project = requireNotNull(store.project())
                plan = requireNotNull(store.plan(project)) { "先に動画を解析してください。" }
                clip = Clips.inspect(this, project.uri)
                require(clip.times.size == plan.frames.size)
                decoder =
                    MediaMetadataRetriever().apply {
                        setDataSource(this@ReviewActivity, project.uri)
                    }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                result.onFailure(::fail).onSuccess {
                    if (project.sample) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    initialized = true
                    playing = visible
                    render(index.coerceIn(clip.times.indices))
                }
            }
        }
    }

    private fun render(target: Int) {
        if (inFlight || !initialized) return
        inFlight = true
        val start = SystemClock.elapsedRealtime()
        work.execute {
            val result = runCatching {
                val scale = min(1.0, 640.0 / max(clip.displayWidth, clip.displayHeight))
                val src =
                    requireNotNull(
                        decoder?.getScaledFrameAtTime(
                            clip.times[target],
                            MediaMetadataRetriever.OPTION_CLOSEST,
                            max(1, (clip.displayWidth * scale).roundToInt()),
                            max(1, (clip.displayHeight * scale).roundToInt()),
                        )
                    )
                val mark = plan.frames[target]
                val areas =
                    if (mark.issue.isNotEmpty() && project.coverGaps) listOf(Box(0f, 0f, 1f, 1f))
                    else mark.boxes
                if (areas.isEmpty()) src
                else
                    try {
                        Pictures.render(src, areas, project.strength)
                    } finally {
                        src.recycle()
                    }
            }
            runOnUiThread {
                inFlight = false
                if (isDestroyed || isFinishing) {
                    result.getOrNull()?.recycle()
                    return@runOnUiThread
                }
                result.onFailure(::fail).onSuccess { bitmap ->
                    index = target
                    image.setImageBitmap(bitmap)
                    val mark = plan.frames[index]
                    val timeMs = (mark.pts - clip.times.first()) / 1000
                    caption.text =
                        "%d:%02d.%03d　%d / %d コマ"
                            .format(
                                timeMs / 60000,
                                timeMs / 1000 % 60,
                                timeMs % 1000,
                                index + 1,
                                clip.times.size,
                            ) + if (mark.issue.isEmpty()) "" else "\n要確認　${mark.issue}"
                    if (index == clip.times.lastIndex) playing = false
                    updateButton()
                    if (playing && visible) {
                        val delay =
                            (clip.times[index + 1] - clip.times[index]) / 1000 -
                                (SystemClock.elapsedRealtime() - start)
                        handler.postDelayed(next, max(0, delay))
                    }
                }
            }
        }
    }

    private fun updateButton() {
        play.text = if (playing) "一時停止" else if (index == clip.times.lastIndex) "最初から再生" else "再生"
    }

    private fun fail(e: Throwable) {
        playing = false
        AlertDialog.Builder(this)
            .setTitle("プレビューできませんでした")
            .setMessage(e.localizedMessage)
            .setPositiveButton("編集に戻る") { _, _ -> finish() }
            .show()
    }

    override fun onResume() {
        super.onResume()
        visible = true
    }

    override fun onPause() {
        visible = false
        playing = false
        handler.removeCallbacks(next)
        if (initialized) updateButton()
        super.onPause()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("index", index)
    }

    override fun onDestroy() {
        handler.removeCallbacks(next)
        work.execute { decoder?.release() }
        work.shutdown()
        super.onDestroy()
    }
}
