package jp.local.bokashi

import android.app.AlertDialog
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.net.Uri
import android.os.*
import android.view.WindowManager
import android.widget.*
import java.io.File
import java.util.concurrent.Executors
import kotlin.math.*

class VideoActivity : StudioActivity() {
    companion object {
        const val AUTO_FACES = "auto_detect_picked_faces"
    }

    private val store by lazy { VideoStore(this) }
    private val io = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private lateinit var project: Project
    private lateinit var info: ClipInfo
    private var plan: Plan? = null
    private var frame: Bitmap? = null
    private var index = 0
    private var selected = -1
    private var serial = 0
    private var loading = true
    private var phase = ""
    private var canvas: MaskCanvas? = null
    private var statusView: TextView? = null
    private var progressView: ProgressBar? = null
    private var runMode = ""
    private var outlineInterval = false
    private var showOriginal = false
    private var notice = ""
    private val tick =
        object : Runnable {
            override fun run() {
                val s = store.state()
                if (!loading && ::project.isInitialized && !::info.isInitialized && !s.running) {
                    openClip()
                } else if (!loading && ::info.isInitialized && phase != s.phase) {
                    phase = s.phase
                    if (s.phase == "ready" || s.phase == "done") loadPlan() else draw()
                } else {
                    if (s.running) statusView?.text = s.message
                    progressView?.progress = s.percent
                }
                handler.postDelayed(this, 400)
            }
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        page("動画の編集")
        add(text("動画を読み込んでいます…", 18), top = 20)
        index = state?.getInt("index") ?: 0
        runMode = state?.getString("runMode").orEmpty()
        try {
            store.recover()
            val old = store.project()
            val demo = intent.getBooleanExtra("demo", false)
            val next = intent.data
            project =
                when {
                    old != null &&
                        (MediaJob.videoActive || state != null || (!demo && next == null)) -> old
                    demo -> {
                        val file = File(filesDir, "sample-camera.mp4")
                        assets.open("sample/camera.mp4").use { input ->
                            file.outputStream().use { input.copyTo(it) }
                        }
                        val p =
                            store
                                .create(Uri.fromFile(file), true)
                                .copy(
                                    anchors =
                                        mapOf(
                                            0 to
                                                Anchor(
                                                    listOf(Box(.089f, .334f, .35f, .606f)),
                                                    false,
                                                )
                                        )
                                )
                        store.save(p)
                        p
                    }
                    next != null -> {
                        val imported = store.create(next, false).copy(faces = true)
                        store.save(imported)
                        if (intent.getBooleanExtra(AUTO_FACES, false)) MediaJob.start(this, "analysis")
                        imported
                    }
                    else -> error("動画を選んでください。")
                }
            if (project.sample) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
            val stateNow = store.state()
            if (stateNow.running) {
                // Opening the job notification does not need another hardware video decoder.
                loading = false
                page("動画の編集")
                add(text("動画を処理しています", 25, ink, true), top = 10)
                addJobProgress(stateNow)
            } else openClip()
        } catch (e: Exception) {
            fail(e, true)
        }
    }

    private fun openClip() {
        loading = true
        io.execute {
            val res = runCatching { Clips.inspect(this, project.uri) to store.plan(project) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                res.onSuccess { (clip, marks) ->
                        info = clip
                        plan = marks
                        if (
                            marks == null &&
                                store.state().phase in listOf("ready", "done")
                        ) {
                            store.state(
                                JobState(message = "以前の解析結果を更新します。保存済みの修正点から、もう一度解析してください。")
                            )
                        }
                        index = index.coerceIn(info.times.indices)
                        seek(index)
                    }
                    .onFailure { fail(it, true) }
            }
        }
    }

    private fun fail(e: Throwable, exit: Boolean = false) {
        if (isDestroyed || isFinishing) return
        AlertDialog.Builder(this)
            .setTitle("処理できませんでした")
            .setMessage(e.localizedMessage ?: "この素材を読み込めません。")
            .setPositiveButton("閉じる") { _, _ -> if (exit) finish() }
            .setOnCancelListener { if (exit) finish() }
            .show()
    }

    private fun time(i: Int): String {
        val ms = (info.times[i] - info.times.first()) / 1000
        return "%d:%02d.%03d".format(ms / 60000, ms / 1000 % 60, ms % 1000)
    }

    private fun endTime(range: IntRange): String {
        val ms = ((info.times.getOrNull(range.last + 1) ?: info.durationUs) - info.times.first()) / 1000
        return "%d:%02d.%03d".format(ms / 60000, ms / 1000 % 60, ms % 1000)
    }

    private fun seek(next: Int) {
        outlineInterval = false
        val target = next.coerceIn(info.times.indices)
        val token = ++serial
        loading = true
        canvas?.editable = false
        statusView?.text = "フレームを読み込んでいます…"
        io.execute {
            val result = runCatching { Clips.preview(this, project.uri, info, target) }
            runOnUiThread {
                if (isDestroyed || serial != token) {
                    result.getOrNull()?.recycle()
                    return@runOnUiThread
                }
                loading = false
                result
                    .onSuccess {
                        index = target
                        selected = -1
                        frame = it
                        phase = store.state().phase
                        draw()
                    }
                    .onFailure { fail(it, frame == null) }
            }
        }
    }

    private fun loadPlan() {
        loading = true
        io.execute {
            val result = runCatching { store.plan(project) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                loading = false
                result
                    .onSuccess {
                        plan = it
                        draw()
                    }
                    .onFailure { fail(it) }
            }
        }
    }

    private fun areas() =
        plan?.frames?.getOrNull(index)?.boxes ?: project.anchors[index]?.boxes.orEmpty()

    private fun change(next: Project, reanalyze: Boolean = true) {
        if (MediaJob.videoActive || loading) return
        project =
            if (reanalyze) next.copy(revision = project.revision + 1, coverGaps = false) else next
        store.save(project)
        if (reanalyze) {
            plan = null
            store.state(JobState())
            phase = "idle"
            notice = "修正を保存しました。解析すると前後の動きが確認できます。"
        }
    }

    private fun anchor(boxes: List<Box>, auto: Boolean) {
        change(project.copy(anchors = project.anchors + (index to Anchor(boxes, auto, project.revision + 1))))
    }

    private fun addJobProgress(s: JobState) {
        statusView = text(s.message, 16, ink, true)
        add(statusView!!, top = 14)
        progressView =
            ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
                max = 100
                progress = s.percent
            }
        add(progressView!!, 16, 8)
        add(text("ほかの画面に移っても処理を続けます。", 14, muted), top = 12)
        add(button("処理をキャンセル") { MediaJob.interrupt() }, 48, 10)
    }

    private fun addReviewNavigation(reviewed: Plan, scroll: ScrollView?) {
        val ranges = reviewed.ranges
        fun jump(frameIndex: Int) {
            scroll?.scrollTo(0, 0)
            seek(frameIndex)
        }
        val buttons = row()
        buttons.addView(
            button("要確認区間へ　${ranges.size}件") {
                jump((ranges.firstOrNull { it.first > index } ?: ranges.first()).first)
            },
            LinearLayout.LayoutParams(0, dp(48), 1.4f),
        )
        buttons.addView(
            button("区間の一覧") {
                val items = object : ArrayAdapter<IntRange>(this, android.R.layout.simple_list_item_1, ranges) {
                    override fun getView(position: Int, convertView: android.view.View?, parent: android.view.ViewGroup): android.view.View {
                        val label = super.getView(position, convertView, parent) as TextView
                        val range = ranges[position]
                        val frames = if (range.first == range.last) "${range.first + 1}コマ目"
                            else "${range.first + 1}〜${range.last + 1}コマ"
                        label.isSingleLine = false
                        label.text = "${time(range.first)}〜${endTime(range)}　$frames\n${reviewed.frames[range.first].issue}"
                        label.setPadding(dp(16), dp(8), dp(16), dp(8))
                        return label
                    }
                }
                AlertDialog.Builder(this)
                    .setTitle("確認する区間を選ぶ")
                    .setAdapter(items) { _, position -> jump(ranges[position].first) }
                    .setNegativeButton("閉じる", null)
                    .show()
            },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(6) },
        )
        add(buttons, top = 8)
    }

    private fun draw() {
        if (!::info.isInitialized || frame == null) return
        val previousScroll = (column.parent as? ScrollView)?.scrollY ?: 0
        canvas?.dispose()
        val s = store.state()
        val busy = s.running || MediaJob.videoActive
        page("動画の編集")
        val scroll = column.parent as? ScrollView
        add(
            text(
                if (busy) "動画を処理しています" else if (plan == null) "追跡する場所を選ぶ" else "追跡結果を確認",
                25,
                ink,
                true,
            ),
            top = 10,
        )
        val mark = plan?.frames?.getOrNull(index)
        val unsafe = mark?.issue?.isNotEmpty() == true
        if (!busy) plan?.takeIf { it.ranges.isNotEmpty() }?.let { addReviewNavigation(it, scroll) }
        val interval = plan?.ranges?.firstOrNull { index in it }
        if (outlineInterval && interval != null)
            add(text("このコマの対象を一度囲んでください。前後の候補をプレビューします。", 15, rust, true), top = 8)
        val shown = if (unsafe && project.coverGaps) listOf(Box(0f, 0f, 1f, 1f)) else areas()
        canvas =
            MaskCanvas(this).also { view ->
                view.contentDescription = "動画のモザイク範囲"
                view.background = backdrop(ink, 14)
                view.clipToOutline = true
                view.source = frame
                view.showOriginal = showOriginal && !busy
                view.strength = project.strength
                view.boxes = shown
                view.selected = selected
                view.newBoxOnly = outlineInterval
                view.editable = !busy
                view.onEdit = { boxes, ix ->
                    if (!loading && !busy) {
                        if (outlineInterval && interval != null && boxes.size == shown.size + 1) {
                            val b = boxes.last()
                            outlineInterval = false
                            startActivityForResult(Intent(this, ReviewActivity::class.java)
                                .putExtra("index", index).putExtra("edit_id", project.id)
                                .putExtra("revision", project.revision)
                                .putExtra("source", plan?.sourceSignature)
                                .putExtra("seed_box", floatArrayOf(b.left, b.top, b.right, b.bottom)), 52)
                        } else if (!outlineInterval && boxes != shown)
                            anchor(
                                boxes,
                                project.anchors[index]?.auto ?: (project.faces || project.people),
                            )
                        selected = ix
                        draw()
                    }
                }
            }
        add(canvas!!, 210, 10)
        val here = project.anchors[index] != null
        val sub =
            text(
                "${time(index)}　${index+1} / ${info.times.size} コマ" + if (here) "　修正点" else "",
                14,
                ink,
                true,
            )
        add(sub, top = 8)
        val seek =
            SeekBar(this).apply {
                max = info.times.lastIndex
                progress = index
                isEnabled = !busy
                contentDescription = "フレーム位置"
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onStartTrackingTouch(s: SeekBar) {}

                        override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                            if (user)
                                sub.text =
                                    getString(
                                        R.string.frame_position,
                                        time(p),
                                        p + 1,
                                        info.times.size,
                                    )
                        }

                        override fun onStopTrackingTouch(s: SeekBar) {
                            seek(s.progress)
                        }
                    }
                )
            }
        add(seek, 38)
        if (!busy && plan?.ranges?.isNotEmpty() == true) {
            add(text("要確認の時間帯（タップで移動）", 14, rust), top = 2)
            add(ReviewTimeline(this, info, requireNotNull(plan).ranges, index) { seek(it) }, 42)
        }
        fun pair(
            a: String,
            b: String,
            aEnabled: Boolean,
            bEnabled: Boolean,
            left: () -> Unit,
            right: () -> Unit,
        ) {
            val buttons = row()
            buttons.addView(
                button(a, action = left).apply {
                    isEnabled = aEnabled
                    alpha = if (isEnabled) 1f else .45f
                },
                LinearLayout.LayoutParams(0, dp(44), 1f),
            )
            buttons.addView(
                button(b, action = right).apply {
                    isEnabled = bEnabled
                    alpha = if (isEnabled) 1f else .45f
                },
                LinearLayout.LayoutParams(0, dp(44), 1f).also { it.leftMargin = dp(6) },
            )
            add(buttons, top = 6)
        }
        fun checkbox(label: String, value: Boolean, onChange: (Boolean) -> Unit) =
            CheckBox(this).apply {
                text = label
                isChecked = value
                setTextColor(ink)
                minHeight = dp(44)
                setOnCheckedChangeListener { _, checked ->
                    if (!busy && !loading) onChange(checked)
                }
            }
        if (busy) {
            addJobProgress(s)
            return
        }
        progressView = null
        pair(
            "‹ 前のコマ",
            "次のコマ ›",
            index > 0,
            index < info.times.lastIndex,
            { seek(index - 1) },
            { seek(index + 1) },
        )
        if (unsafe) {
            add(text("要確認　${mark?.issue}", 15, rust, true), top = 10)
            if (interval != null && !project.coverGaps) {
                add(button(if (outlineInterval) "枠の指定をやめる" else "この区間の対象を囲む", !outlineInterval) {
                    outlineInterval = !outlineInterval
                    draw()
                    if (outlineInterval) canvas?.post { (column.parent as? ScrollView)?.smoothScrollTo(0, (canvas?.top ?: 0) - dp(55)) }
                }, 48, 6)
                add(button("この区間だけ全面モザイク") {
                    AlertDialog.Builder(this).setTitle("この区間を全面モザイクにしますか？")
                        .setMessage("${time(interval.first)}〜${endTime(interval)} の${interval.count()}コマをすべて隠します。")
                        .setNegativeButton("戻る", null)
                        .setPositiveButton("区間全体を隠す") { _, _ ->
                            val reviewed = requireNotNull(plan)
                            commitInterval(IntervalRepair(interval, emptyList(), project.revision,
                                IntervalRepair.fingerprint(reviewed.frames, interval)))
                        }.show()
                }, 46, 6)
            }
            if (areas().isNotEmpty())
                add(
                    button("この枠で追跡を再開") {
                        anchor(areas(), project.faces || project.people)
                        selected = -1
                        draw()
                    },
                    46,
                    6,
                )
        }
        if (DetectionReview.needsEarlierReview(mark)) {
            add(
                button("後の検出コマを見る") {
                    val frames = requireNotNull(plan).frames
                    val next =
                        (index + 1..frames.lastIndex).firstOrNull {
                            !DetectionReview.needsEarlierReview(frames[it])
                        }
                    if (next != null) seek(next)
                },
                46,
                6,
            )
        }
        val entries =
            if (plan == null || project.entrySource == plan?.sourceSignature)
                project.confirmedEntries
            else emptySet()
        if (index in entries) {
            add(
                button("登場位置の指定を取り消す") {
                    change(project.copy(confirmedEntries = entries - index))
                    draw()
                },
                46,
                6,
            )
        } else if (
            index > 0 && DetectionReview.needsEarlierReview(plan?.frames?.getOrNull(index - 1))
        ) {
            add(
                button("このコマから対象が登場") {
                    AlertDialog.Builder(this)
                        .setTitle("このコマが登場位置ですか？")
                        .setMessage(
                            "直前の区間に新しい対象が写っていないことを確認してください。再解析では、このコマを境に顔・全身の候補数を比較します。すでに写っていた場合は、その区間に枠を追加してください。"
                        )
                        .setNegativeButton("戻る", null)
                        .setPositiveButton("登場位置に指定") { _, _ ->
                            change(
                                project.copy(
                                    confirmedEntries = entries + index,
                                    entrySource = requireNotNull(plan?.sourceSignature),
                                )
                            )
                            draw()
                        }
                        .show()
                },
                46,
                6,
            )
        }
        if (plan != null && plan!!.ranges.isNotEmpty()) {
            add(
                checkbox("要確認区間の全コマを全面モザイク", project.coverGaps) {
                    change(project.copy(coverGaps = it), false)
                    draw()
                }
            )
        }
        if (plan != null) {
            if (plan!!.editedSpans.isNotEmpty()) add(button("直前の区間修正を取り消す") {
                commitInterval(null)
            }, 46, 6)
            add(
                button("連続プレビューで確認") {
                    startActivityForResult(
                        Intent(this, ReviewActivity::class.java).putExtra("index", index),
                        51,
                    )
                },
                46,
                8,
            )
            val reviewed = requireNotNull(plan)
            val unchecked = project.uncheckedAutomaticStart(reviewed)
            if (unchecked != null) {
                if (index != unchecked) {
                    add(button("自動検出の先頭コマへ") { seek(unchecked) }, 46, 6)
                } else {
                    add(
                        text("冒頭から見つかっていない対象は自動では数えられません。このコマの対象がすべて枠に入っているか確認してください。", 14, rust),
                        top = 8,
                    )
                    add(
                        button("このコマの検出範囲を確認") {
                            AlertDialog.Builder(this)
                                .setTitle("自動検出の先頭コマを確認")
                                .setMessage(
                                    "写っている対象と枠を見比べてください。漏れがあれば枠を追加し、人数が分かる場合は最低人数を指定して再解析できます。"
                                )
                                .setNeutralButton("最低人数を指定") { _, _ -> editMinimum() }
                                .setNegativeButton("編集に戻る", null)
                                .setPositiveButton("範囲を確認した") { _, _ ->
                                    change(
                                        project.copy(
                                            checkedRevision = project.revision,
                                            checkedSource = requireNotNull(reviewed.sourceSignature),
                                        ),
                                        false,
                                    )
                                    draw()
                                }
                                .show()
                        },
                        46,
                        6,
                    )
                }
            }
            val ready = (reviewed.ranges.isEmpty() || project.coverGaps) && unchecked == null
            add(
                button("動画を書き出す", true) { confirmExport() }
                    .apply {
                        isEnabled = ready
                        alpha = if (ready) 1f else .45f
                    },
                50,
                8,
            )
        }
        if (s.output.isNotEmpty())
            add(
                button("保存した動画を再生") {
                    runCatching {
                            startActivity(
                                Intent(this, ResultActivity::class.java)
                                    .setDataAndType(Uri.parse(s.output), "video/mp4")
                                    .putExtra("sample", project.sample)
                            )
                        }
                        .onFailure { fail(it) }
                },
                48,
                6,
            )
        add(text("対象を囲むと、このコマから追跡します。重なる枠はタップで切り替え、ドラッグで移動、右下の点で大きさを調整できます。", 14, muted), top = 12)
        val options = row()
        options.addView(
            checkbox("顔を検出", project.faces) {
                change(project.copy(faces = it))
                draw()
            }
        )
        options.addView(
            checkbox("全身を検出", project.people) {
                change(project.copy(people = it))
                draw()
            }
        )
        options.addView(
            checkbox("原画を表示", showOriginal) {
                showOriginal = it
                canvas?.showOriginal = it
            }
        )
        add(options)
        if (project.faces) {
            add(checkbox("後ろ向きの頭も追跡", project.turnHeads) {
                change(project.copy(turnHeads = it))
                draw()
            })
            if (project.turnHeads) add(text("顔が見えるコマから前後に体の動きをたどり、後頭部まで広く隠します。重なりや見失いは要確認になります。", 14, muted))
        }
        if (project.faces || project.people) {
            val limits = buildList {
                if (project.faces && project.minimumFaces > 0) add("顔 ${project.minimumFaces}件")
                if (project.people && project.minimumPeople > 0) add("全身 ${project.minimumPeople}件")
            }
            val label = if (limits.isEmpty()) "検出する最低人数を指定" else "最低人数　" + limits.joinToString("・")
            add(button(label) { editMinimum() }, 46, 4)
        }
        add(
            checkbox("小さい顔・人物も探す（時間がかかります）", project.detail) {
                change(project.copy(detail = it))
                draw()
            }
        )
        if (ObjectTracks.supportsVit(this)) {
            add(
                checkbox("手動枠の追跡にAIを使う", project.smart) {
                    change(project.copy(smart = it))
                    draw()
                }
            )
        } else {
            add(text("このエミュレータでは手動枠に軽量追跡を使います。", 14, muted), top = 4)
        }
        add(
            button(if (plan == null) "動画を解析する" else "再解析する", plan == null) {
                if (project.anchors.isEmpty() && !project.faces && !project.people) {
                    notice = "対象を囲むか、顔・全身の検出を選んでください。"
                    draw()
                } else start("analysis")
            },
            48,
            4,
        )
        statusView = text(if (s.message.isNotBlank()) s.message else notice, 14, muted)
        if (statusView!!.text.isNotEmpty()) add(statusView!!, top = 8)
        val level = text(getString(R.string.strength_value, project.strength), 15, ink, true)
        add(level, top = 14)
        add(
            SeekBar(this).apply {
                min = 1
                max = 10
                progress = project.strength
                contentDescription = "動画のモザイクの強さ"
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onStartTrackingTouch(s: SeekBar) {}

                        override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                            if (user) {
                                canvas?.strength = p
                                level.text = getString(R.string.strength_value, p)
                            }
                        }

                        override fun onStopTrackingTouch(s: SeekBar) {
                            change(project.copy(strength = s.progress), false)
                        }
                    }
                )
            },
            42,
        )
        pair(
            "選んだ枠を削除",
            "修正点を取り消す",
            selected in shown.indices,
            here,
            {
                anchor(
                    shown.filterIndexed { i, _ -> i != selected },
                    project.anchors[index]?.auto ?: true,
                )
                selected = -1
                draw()
            },
            {
                change(project.copy(anchors = project.anchors - index))
                selected = -1
                draw()
            },
        )
        if (here && (project.faces || project.people))
            add(
                checkbox("この修正点から自動検出も続ける", project.anchors.getValue(index).auto) {
                    anchor(areas(), it)
                    draw()
                }
            )
        add(
            button("ここから対象なし") {
                AlertDialog.Builder(this)
                    .setTitle("ここから対象なしにしますか？")
                    .setMessage("次の修正点まで枠を消し、自動検出も止めます。")
                    .setNegativeButton("戻る", null)
                    .setPositiveButton("対象なしにする") { _, _ ->
                        anchor(emptyList(), false)
                        selected = -1
                        draw()
                    }
                    .show()
            },
            46,
            6,
        )
        add(button("素材選択に戻る") { finish() }, 46, 10)
        if (previousScroll > 0) scroll?.post { scroll.scrollTo(0, previousScroll) }
        scroll?.isSmoothScrollingEnabled = true
    }

    @Deprecated("Platform review result")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 52) {
            (column.parent as? ScrollView)?.scrollTo(0, 0)
            project = requireNotNull(store.project())
            if (resultCode == RESULT_OK) index = data?.getIntExtra("index", index) ?: index
            openClip()
            return
        }
        if (requestCode == 51 && resultCode == RESULT_OK && ::info.isInitialized)
            seek(data?.getIntExtra("index", index) ?: index)
    }

    private fun commitInterval(repair: IntervalRepair?) {
        if (loading || MediaJob.active) return
        val reviewed = plan ?: return
        val owner = project
        loading = true
        page("動画の編集")
        add(text("区間の修正を保存しています…", 18), top = 14)
        canvas?.editable = false
        io.execute {
            val result = runCatching { store.editInterval(owner, reviewed, repair) }
            runOnUiThread {
                if (isDestroyed) return@runOnUiThread
                loading = false
                result.onSuccess {
                    project = requireNotNull(store.project())
                    openClip()
                }.onFailure { draw(); fail(it) }
            }
        }
    }

    private fun editMinimum() {
        val form =
            LinearLayout(this).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(24), dp(12), dp(24), 0)
            }
        fun field(label: String, value: Int): EditText {
            form.addView(text(label, 15, ink, true))
            return EditText(this).apply {
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                contentDescription = label
                hint = "指定しない"
                if (value > 0) setText(value.toString())
                form.addView(this)
            }
        }
        val faces = if (project.faces) field("顔の最低人数", project.minimumFaces) else null
        val people = if (project.people) field("全身の最低人数", project.minimumPeople) else null
        val dialog =
            AlertDialog.Builder(this)
                .setTitle("検出する最低人数")
                .setMessage(
                    "自動検出する区間で、この数より候補が少ないコマを要確認にします。最初から見つからない対象の確認に使えます。手動枠は件数に含めません。空欄または0で指定を外します。"
                )
                .setView(form)
                .setNegativeButton("戻る", null)
                .setPositiveButton("適用", null)
                .show()
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener {
            fun value(field: EditText?, previous: Int): Int? {
                if (field == null) return previous
                val raw = field.text.toString().trim()
                if (raw.isEmpty()) return 0
                return raw.toIntOrNull()
                    ?.takeIf { it >= 0 }
                    .also { if (it == null) field.error = "0以上の整数を入力してください" }
            }
            val faceCount = value(faces, project.minimumFaces) ?: return@setOnClickListener
            val personCount = value(people, project.minimumPeople) ?: return@setOnClickListener
            if (faceCount != project.minimumFaces || personCount != project.minimumPeople) {
                change(project.copy(minimumFaces = faceCount, minimumPeople = personCount))
                draw()
            }
            dialog.dismiss()
        }
    }

    private fun confirmExport() {
        val marks = plan ?: return
        val clear = marks.frames.count { it.boxes.isEmpty() && it.issue.isEmpty() }
        val minimumNotice =
            if (project.faces || project.people) "\n小さい対象が最初から検出されないことがあります。冒頭と人数が変わるコマの枠を確認してください。"
            else ""
        AlertDialog.Builder(this)
            .setTitle("この内容で保存しますか？")
            .setMessage(
                "全${marks.frames.size}コマのうち、全面モザイク ${marks.frames.count { fullFrame in it.boxes || (project.coverGaps && it.issue.isNotEmpty()) }}コマ、対象なし ${clear}コマです。音声を引き継ぎ、新しいMP4に保存します。$minimumNotice"
            )
            .setNegativeButton("プレビューに戻る", null)
            .setPositiveButton("書き出す") { _, _ -> start("export") }
            .show()
    }

    private fun start(mode: String) {
        // A seek refreshes the preview only. Export reads the already confirmed plan from storage.
        if (MediaJob.active) {
            fail(IllegalStateException("ほかの素材を処理しています。完了後に実行してください。"))
            return
        }
        if (
            Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                    PackageManager.PERMISSION_GRANTED &&
                !getPreferences(MODE_PRIVATE).getBoolean("asked", false)
        ) {
            runMode = mode
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 42)
            return
        }
        runCatching {
                MediaJob.start(this, mode)
                phase = "queued"
                draw()
            }
            .onFailure { fail(it) }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        perms: Array<out String>,
        results: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, perms, results)
        if (requestCode == 42 && runMode.isNotEmpty()) {
            val m = runMode
            runMode = ""
            start(m)
        }
    }

    override fun onResume() {
        super.onResume()
        handler.post(tick)
    }

    override fun onPause() {
        handler.removeCallbacks(tick)
        super.onPause()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("index", index)
        out.putString("runMode", runMode)
    }

    override fun onDestroy() {
        serial++
        canvas?.dispose()
        io.shutdown()
        super.onDestroy()
    }
}
