package jp.local.bokashi

import android.app.AlertDialog
import android.content.Intent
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
    private lateinit var original: Plan
    private var proposal: IntervalRepair? = null
    private var offered = IntRange.EMPTY
    private var displayedThrough = -1
    private val repairMode get() = intent.hasExtra("seed_box")
    private lateinit var accept: Button
    private lateinit var keepIssue: Button
    private lateinit var rangeStatus: TextView
    @Volatile private var closed = false
    private var saving = false
    private lateinit var image: ImageView
    private lateinit var caption: TextView
    private lateinit var play: Button
    private val upcoming = ArrayDeque<android.graphics.Bitmap>()
    private var nextBufferedIndex = -1
    private var index = 0
    private var playing = false
    private var inFlight = false
    private var visible = false
    private var initialized = false
    private val next = Runnable {
        if (playing && visible && index < offered.last) render(index + 1)
    }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        page(if (repairMode) "区間の修正" else "連続プレビュー")
        add(text(if (repairMode) "区間の枠を確認" else "追跡結果を再生", 25, ink, true), top = 12)
        add(text(if (repairMode) "囲んだ対象と、ほかに隠す対象を確認してください。枠が外れた場合は編集に戻って修正できます。"
            else "音声を消して各コマのモザイクを確認します。気になる位置で止めて修正できます。", 14, muted), top = 8)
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
                        render(if (index == offered.last) offered.first else index)
                    if (!playing) handler.removeCallbacks(next)
                    updateButton()
                }
            }
        add(play, 48, 10)
        if (repairMode) {
            rangeStatus = text("前後のコマを照合しています…", 15, muted, true)
            add(rangeStatus, top = 8)
            accept = button("この範囲の枠を確定", true) { applyProposal(true) }
            keepIssue = button("枠だけ追加して要確認を残す") { applyProposal(false) }
            accept.isEnabled = false
            keepIssue.isEnabled = false
            add(accept, 48, 8)
            add(keepIssue, 48, 6)
        } else add(
            button("このコマを修正する") {
                if (initialized) {
                    setResult(RESULT_OK, Intent().putExtra("index", index))
                    finish()
                }
            },
            48,
            8,
        )
        add(button("編集に戻る") { if (!saving) finish() }, 48, 8)
        index = if (repairMode) intent.getIntExtra("index", 0) else state?.getInt("index") ?: intent.getIntExtra("index", 0)
        work.execute {
            val result = runCatching {
                val store = VideoStore(this)
                project = requireNotNull(store.project())
                plan = requireNotNull(store.plan(project)) { "先に動画を解析してください。" }
                clip = Clips.inspect(this, project.uri)
                require(clip.times.size == plan.frames.size)
                original = plan
                offered = clip.times.indices
                if (repairMode) {
                    require(project.id == intent.getStringExtra("edit_id") &&
                        project.revision == intent.getIntExtra("revision", -1) &&
                        plan.sourceSignature == intent.getStringExtra("source") && !project.coverGaps) {
                        "素材または解析結果が変わりました。区間を選び直してください。"
                    }
                    val b = requireNotNull(intent.getFloatArrayExtra("seed_box"))
                    val repair = MovieCodec.proposeInterval(this, project, clip, plan, index, Box(b[0], b[1], b[2], b[3])) {
                        if (closed) throw java.util.concurrent.CancellationException()
                    }
                    val marks = plan.frames.toMutableList()
                    repair.apply(marks, project.revision, project.anchors)
                    plan = plan.copy(frames = marks)
                    proposal = repair
                    offered = repair.span
                    index = offered.first
                    displayedThrough = index - 1
                }
            }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                result.onFailure(::fail).onSuccess {
                    if (project.sample) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
                    if (repairMode) {
                        val total = original.ranges.single { intent.getIntExtra("index", 0) in it }.count()
                        val missing = total - offered.count()
                        rangeStatus.text = "${total}コマ中 ${offered.count()}コマに枠を追加します。" +
                            if (missing > 0) "追跡が途切れた${missing}コマは要確認のまま残ります。" else "区間の最後までプレビューして確定してください。"
                    }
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
                if (target != nextBufferedIndex || upcoming.isEmpty()) {
                    releaseBuffered()
                    // Show the first requested frame promptly. Reuse one codec for each small
                    // batch during continuous playback, even for rotated or trimmed input.
                    val end =
                        if (target == nextBufferedIndex) min(target + 3, offered.last)
                        else target
                    upcoming.addAll(
                        MovieCodec.reviewFrames(this, project, clip, plan, target..end, 640)
                    )
                }
                nextBufferedIndex = target + 1
                upcoming.removeFirst()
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
                    val time =
                        "%d:%02d.%03d".format(timeMs / 60000, timeMs / 1000 % 60, timeMs % 1000)
                    val position =
                        getString(R.string.frame_position, time, index + 1, clip.times.size)
                    caption.text =
                        if (mark.issue.isEmpty()) position
                        else getString(R.string.frame_issue, position, mark.issue)
                    if (repairMode && visible && index == displayedThrough + 1) displayedThrough = index
                    if (index == offered.last) playing = false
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
        play.text = if (playing) "一時停止" else if (index == offered.last) "最初から再生" else "再生"
        if (repairMode) {
            accept.isEnabled = displayedThrough == offered.last && !saving
            keepIssue.isEnabled = accept.isEnabled
        }
    }

    private fun applyProposal(confirmed: Boolean) {
        val edit = proposal ?: return
        if (displayedThrough != offered.last || saving) return
        saving = true
        playing = false
        handler.removeCallbacks(next)
        updateButton()
        work.execute {
            val result = runCatching { VideoStore(this).editInterval(project, original, edit.copy(confirmed = confirmed)) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                result.onSuccess {
                    setResult(RESULT_OK, Intent().putExtra("index", edit.span.first))
                    finish()
                }.onFailure { saving = false; fail(it) }
            }
        }
    }

    private fun fail(e: Throwable) {
        playing = false
        AlertDialog.Builder(this)
            .setTitle("プレビューできませんでした")
            .setMessage(e.localizedMessage)
            .setPositiveButton("編集に戻る") { _, _ -> finish() }
            .show()
    }

    @Deprecated("Activity back navigation")
    override fun onBackPressed() {
        if (!saving) super.onBackPressed()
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

    private fun releaseBuffered() {
        while (upcoming.isNotEmpty()) upcoming.removeFirst().recycle()
    }

    override fun onDestroy() {
        closed = true
        handler.removeCallbacks(next)
        work.execute { releaseBuffered() }
        work.shutdown()
        super.onDestroy()
    }
}
