package jp.local.bokashi

import android.app.AlertDialog
import android.content.Intent
import android.graphics.Bitmap
import android.net.Uri
import android.os.Bundle
import android.view.WindowManager
import android.widget.*
import java.util.concurrent.Executors

class MainActivity : StudioActivity() {
    private companion object {
        const val PICK_MANUAL = 10
        const val PICK_FACES = 11
    }

    private var detectPickedPhoto = false
    private var resumed = false
    private val work = Executors.newSingleThreadExecutor()
    private var canvas: MaskCanvas? = null
    private var subtitle: TextView? = null
    private var save: Button? = null
    private var remove: Button? = null
    private var uri: Uri? = null
    private var sample = false
    private var sourceSignature: String? = null
    private var photo: Bitmap? = null
    private var originalPhotoSize: PhotoSize? = null
    private var lastOutput: Uri? = null
    private var boxes = listOf<Box>()
    private var kinds = emptyList<String>()
    private var wantFaces = true
    private var wantPeople = false
    private var detail = false
    private var selection = -1
    private var strength = 5
    private var busy = false
    private var status = ""
    private val jobs by lazy { PhotoStore(this) }
    private val handler = android.os.Handler(android.os.Looper.getMainLooper())
    private var photoJobId: String? = null
    private var pendingPhotoAction: String? = null
    private val observeJob =
        object : Runnable {
            override fun run() {
                if (photoJobId != null && photo != null) {
                    val state = jobs.state()
                    status = state.message
                    if (state.running) {
                        busy = true
                        updateActions()
                    } else {
                        busy = false
                        if (state.phase == "detected")
                            jobs.request()?.takeIf { it.id == photoJobId }?.let(::applyRequest)
                        photoJobId = null
                        if (state.output.isNotEmpty()) lastOutput = Uri.parse(state.output)
                        editor()
                    }
                }
                handler.postDelayed(this, 400)
            }
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        if (state == null && openSharedProgress(intent)) {
            home()
            return
        }
        val previous = jobs.state()
        jobs.recover()
        if (state != null) {
            photoJobId = state.getString("photoJobId")
            detectPickedPhoto = state.getBoolean("detectPickedPhoto")
            pendingPhotoAction =
                state.getString("pendingPhotoAction")
                    ?: if (state.getBoolean("permissionExport")) "photo" else null
            uri = state.getString("uri")?.let(Uri::parse)
            sample = state.getBoolean("sample")
            sourceSignature = state.getString("sourceSignature")
            boxes =
                state.getFloatArray("boxes").orEmptyList().chunked(4).map {
                    Box(it[0], it[1], it[2], it[3])
                }
            kinds = state.getStringArrayList("kinds") ?: boxes.map { "manual" }
            boxes = restorePhotoBoxes(boxes, kinds, state.getInt("boundsVersion", if (state.getBoolean("poseBounds")) 1 else 0))
            wantFaces = state.getBoolean("faces", true)
            wantPeople = state.getBoolean("people", false)
            detail = state.getBoolean("detail", false)
            strength = state.getInt("strength", 5)
            lastOutput = state.getString("output")?.let(Uri::parse)
        }
        if (state == null && (intent.getBooleanExtra("restore_photo", false) || previous.running))
            restoreRequest()
        home()
        if (uri != null || sample) load()
    }

    private fun openSharedProgress(next: Intent): Boolean {
        if (next.action != Intent.ACTION_MAIN) return false
        val transfer = SharedTransfer(this)
        val requested = next.getStringExtra(SharedTransfer.EXTRA_ID)
        if (requested != null && requested != transfer.id) return false
        if (requested == null && !transfer.pending()) return false
        startActivity(transfer.progressIntent())
        return true
    }

    private fun restoreRequest() {
        val r = jobs.request() ?: return
        applyRequest(r)
        photoJobId = r.id
    }

    private fun applyRequest(r: PhotoRequest) {
        uri = r.uri
        sourceSignature = r.signature
        sample = r.uri == null
        boxes = r.boxes
        kinds = r.kinds
        strength = r.strength
        wantFaces = r.faces
        wantPeople = r.people
        detail = r.detail
        selection = -1
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        if (openSharedProgress(intent)) return
        if (intent.getBooleanExtra("restore_photo", false) && !busy) {
            restoreRequest()
            load()
        }
    }

    private fun FloatArray?.orEmptyList() = this?.asList() ?: emptyList()

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putString("photoJobId", photoJobId)
        out.putBoolean("detectPickedPhoto", detectPickedPhoto)
        out.putString("pendingPhotoAction", pendingPhotoAction)
        out.putString("uri", uri?.toString())
        out.putBoolean("sample", sample)
        out.putString("sourceSignature", sourceSignature)
        out.putFloatArray(
            "boxes",
            boxes.flatMap { listOf(it.left, it.top, it.right, it.bottom) }.toFloatArray(),
        )
        out.putInt("boundsVersion", 2)
        out.putStringArrayList("kinds", ArrayList(kinds))
        out.putBoolean("faces", wantFaces)
        out.putBoolean("people", wantPeople)
        out.putBoolean("detail", detail)
        out.putInt("strength", strength)
        out.putString("output", lastOutput?.toString())
    }

    private fun base(title: String) {
        canvas?.dispose()
        canvas = null
        save = null
        remove = null
        subtitle = null
        page(title)
    }

    private fun home() {
        window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        base("素材選択")
        add(text("写真と動画にモザイクを", 30, ink, true), top = 26)
        add(text("写真・動画を選ぶと、端末内のAIが顔を探してモザイクをかけます。", 15, muted), top = 8)
        val artwork =
            ImageView(this).apply {
                setImageBitmap(Pictures.sample())
                scaleType = ImageView.ScaleType.CENTER_CROP
                background = backdrop(ink, 18)
                clipToOutline = true
                contentDescription = "サンプル画像のカメラ"
                setOnClickListener { if (!busy) openSample() }
            }
        add(artwork, 208, 22)
        add(button("写真・動画を選ぶ", true) { pick(PICK_FACES) }, 52, 22)
        add(button("手動で範囲を指定") { pick(PICK_MANUAL) }, 48, 8)
        val examples = row()
        examples.addView(
            button("写真サンプル") { openSample() },
            LinearLayout.LayoutParams(0, dp(48), 1f),
        )
        examples.addView(
            button("動画サンプル") { openVideo(null, true) },
            LinearLayout.LayoutParams(0, dp(48), 1f).apply { leftMargin = dp(8) },
        )
        add(examples, top = 10)
        if (jobs.request() != null)
            add(
                button("前回の写真編集を開く") {
                    if (!busy) {
                        restoreRequest()
                        load()
                    }
                },
                48,
                10,
            )
        if (VideoStore(this).project() != null)
            add(button("前回の動画編集を開く") { openVideo(null, false) }, 48, 10)
        subtitle = text(status.ifEmpty { "素材と編集内容は端末内で処理します。" }, 14, muted)
        add(subtitle!!, top = 20)
    }

    private fun pick(request: Int) {
        if (busy) return
        val i =
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("image/*", "video/*"))
                putExtra(Intent.EXTRA_LOCAL_ONLY, true)
            }
        startActivityForResult(i, request)
    }

    private fun openVideo(input: Uri?, demo: Boolean, detectFaces: Boolean = false) {
        if (busy) return
        startActivity(
            Intent(this, VideoActivity::class.java).apply {
                data = input
                putExtra("demo", demo)
                putExtra(VideoActivity.AUTO_FACES, detectFaces)
            }
        )
    }

    override fun onResume() {
        super.onResume()
        resumed = true
        if (photo == null && !busy) home()
        detectNewPhotoIfReady()
        handler.post(observeJob)
    }

    override fun onPause() {
        resumed = false
        handler.removeCallbacks(observeJob)
        super.onPause()
    }

    private fun openSample() {
        if (busy) return
        sample = true
        uri = null
        sourceSignature = null
        boxes = emptyList()
        kinds = emptyList()
        selection = -1
        lastOutput = null
        status = ""
        load()
    }

    @Deprecated("Platform document picker")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode !in setOf(PICK_FACES, PICK_MANUAL) || resultCode != RESULT_OK) return
        if (MediaJob.active) {
            report(IllegalStateException("ほかの素材を処理しています。完了後にもう一度選んでください。"))
            return
        }
        val automatic = requestCode == PICK_FACES
        val next = data?.data ?: return
        runCatching {
            contentResolver.takePersistableUriPermission(
                next,
                Intent.FLAG_GRANT_READ_URI_PERMISSION,
            )
        }
        if (contentResolver.getType(next)?.startsWith("video/") == true) {
            openVideo(next, false, automatic)
            return
        }
        detectPickedPhoto = automatic
        if (automatic) {
            wantFaces = true
            wantPeople = false
        }
        uri = next
        sourceSignature = null
        sample = false
        boxes = emptyList()
        kinds = emptyList()
        selection = -1
        lastOutput = null
        status = ""
        load()
    }

    private fun load() {
        busy = true
        subtitle?.text = "写真を読み込んでいます…"
        val input = uri
        val expected = sourceSignature
        work.execute {
            var size: PhotoSize? = null
            val result = runCatching {
                if (input == null) Pictures.peopleSample(this) to null
                else
                    Pictures.checkedDecode(
                        this,
                        input,
                        true,
                        expected,
                        onSourceSize = { size = it },
                    )
            }
            runOnUiThread {
                if (isDestroyed || isFinishing || input != uri) {
                    result.getOrNull()?.first?.recycle()
                    return@runOnUiThread
                }
                busy = false
                result
                    .onSuccess {
                        photo = it.first
                        originalPhotoSize = size ?: PhotoSize(it.first.width, it.first.height)
                        sourceSignature = it.second
                        busy = photoJobId != null && jobs.state().running
                        editor()
                        detectNewPhotoIfReady()
                    }
                    .onFailure {
                        clear()
                        report(it)
                    }
            }
        }
    }

    private fun detectNewPhotoIfReady() {
        if (!detectPickedPhoto || !resumed || busy || photo == null) return
        detectPickedPhoto = false
        startPhoto("photo_detect", askForNotifications = false)
    }

    private fun editor() {
        if (sample) window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        base("写真の編集")
        add(text("隠す場所を選ぶ", 25, ink, true), top = 14)
        add(text("ドラッグで枠を追加。重なる枠はタップで切り替えます。選んだ枠は移動でき、右下の点で大きさを変えられます。", 14, muted), top = 7)
        canvas =
            MaskCanvas(this).also { view ->
                view.contentDescription = "モザイク範囲の編集"
                view.background = backdrop(ink, 14)
                view.clipToOutline = true
                view.source = photo
                view.strength = strength
                view.boxes = boxes
                view.selected = selection
                view.editable = !busy
                view.onEdit = { next, index ->
                    kinds =
                        next.mapIndexed { i, b ->
                            if (boxes.getOrNull(i) == b) kinds.getOrElse(i) { "manual" }
                            else "manual"
                        }
                    boxes = next
                    selection = index
                    if (view.boxes != next) view.boxes = next
                    view.selected = index
                    status = ""
                    updateActions()
                }
            }
        add(canvas!!, 250, 12)
        val detection = row()
        fun option(label: String, initial: Boolean, onChange: (Boolean) -> Unit) =
            CheckBox(this).apply {
                text = label
                isChecked = initial
                isEnabled = !busy
                setTextColor(ink)
                minHeight = dp(48)
                setOnCheckedChangeListener { _, checked -> onChange(checked) }
            }
        detection.addView(option("顔", wantFaces) { wantFaces = it })
        detection.addView(option("全身", wantPeople) { wantPeople = it })
        detection.addView(
            button("自動検出") { startPhoto("photo_detect") }.apply { isEnabled = !busy },
            LinearLayout.LayoutParams(0, dp(48), 1f),
        )
        add(detection, top = 8)
        add(option("小さい顔・人物も探す（時間がかかります）", detail) { detail = it })
        val controls = row()
        val label = text(getString(R.string.strength_value, strength), 15, ink, true)
        controls.addView(label, LinearLayout.LayoutParams(0, -2, 1f))
        remove =
            button("枠を削除") {
                if (selection in boxes.indices) {
                    kinds = kinds.filterIndexed { i, _ -> i != selection }
                    boxes = boxes.filterIndexed { i, _ -> i != selection }
                    selection = -1
                    canvas?.boxes = boxes
                    canvas?.selected = -1
                    updateActions()
                }
            }
        controls.addView(remove, LinearLayout.LayoutParams(dp(92), dp(48)))
        add(controls, top = 10)
        val slider =
            SeekBar(this).apply {
                min = 1
                max = 10
                progress = strength
                contentDescription = "モザイクの強さ"
                isEnabled = !busy
                setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onStartTrackingTouch(s: SeekBar) {}

                        override fun onStopTrackingTouch(s: SeekBar) {}

                        override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                            strength = p
                            label.text = getString(R.string.strength_value, p)
                            canvas?.strength = p
                        }
                    }
                )
            }
        add(slider, 44)
        subtitle = text("", 14, muted)
        add(subtitle!!, top = 2)
        save = button("加工した写真を保存", true) { startPhoto("photo") }
        add(save!!, 50, 12)
        if (photoJobId != null && jobs.state().running) {
            add(button("処理をキャンセル") { MediaJob.interrupt() }, 48, 8)
        }
        lastOutput?.let { saved ->
            add(
                button("保存した結果を開く") {
                    runCatching {
                            startActivity(
                                Intent(this, ResultActivity::class.java)
                                    .setDataAndType(saved, "image/png")
                                    .putExtra("sample", sample)
                            )
                        }
                        .onFailure { report(it) }
                },
                48,
                8,
            )
        }
        add(button("別の素材を選ぶ") { leave() }, 48, 8)
        updateActions()
    }

    private fun updateActions() {
        canvas?.editable = !busy
        save?.isEnabled = !busy && boxes.isNotEmpty()
        save?.alpha = if (save?.isEnabled == true) 1f else .48f
        remove?.isEnabled = selection in boxes.indices && !busy
        remove?.alpha = if (remove?.isEnabled == true) 1f else .48f
        subtitle?.text =
            status.ifEmpty {
                if (boxes.isEmpty()) "プレビューをタップするか、対象を囲んでください。" else "モザイク ${boxes.size}か所"
            }
    }

    private fun startPhoto(mode: String, askForNotifications: Boolean = true) {
        val resized = mode == "photo_reduced"
        val action = if (resized) "photo" else mode
        if (busy || photo == null || (action == "photo" && boxes.isEmpty())) return
        if (mode == "photo_detect" && !wantFaces && !wantPeople) {
            status = "顔か全身を選んでください。"
            updateActions()
            return
        }
        if (MediaJob.active) {
            status = "ほかの素材を処理しています。完了後に実行してください。"
            updateActions()
            return
        }
        val original = originalPhotoSize ?: return
        val target = original.fit(Pictures.outputPixelBudget)
        if (action == "photo" && target != original && !resized) {
            AlertDialog.Builder(this)
                .setTitle("写真の保存サイズ")
                .setMessage(
                    "元の写真は ${original.width} × ${original.height} ピクセルです。この端末で処理できる ${target.width} × ${target.height} ピクセルに縮小して保存しますか？"
                )
                .setNegativeButton("編集に戻る", null)
                .setPositiveButton("縮小して保存") { _, _ -> startPhoto("photo_reduced") }
                .show()
            return
        }
        if (
            askForNotifications && android.os.Build.VERSION.SDK_INT >= 33 &&
                checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) !=
                    android.content.pm.PackageManager.PERMISSION_GRANTED &&
                !getPreferences(MODE_PRIVATE).getBoolean("asked", false)
        ) {
            getPreferences(MODE_PRIVATE).edit().putBoolean("asked", true).apply()
            pendingPhotoAction = mode
            requestPermissions(arrayOf(android.Manifest.permission.POST_NOTIFICATIONS), 43)
            return
        }
        runCatching {
                photoJobId =
                    jobs.prepare(
                        uri,
                        boxes,
                        strength,
                        kinds,
                        wantFaces,
                        wantPeople,
                        sourceSignature,
                        detail,
                        if (resized) target else null,
                    )
                MediaJob.start(this, action)
                busy = true
                status = if (mode == "photo_detect") "端末内で検出しています…" else "書き出し中…"
                editor()
            }
            .onFailure {
                photoJobId = null
                busy = false
                updateActions()
                report(it)
            }
    }

    override fun onRequestPermissionsResult(
        requestCode: Int,
        perms: Array<out String>,
        results: IntArray,
    ) {
        super.onRequestPermissionsResult(requestCode, perms, results)
        if (requestCode == 43)
            pendingPhotoAction?.let { mode ->
                pendingPhotoAction = null
                startPhoto(mode)
            }
    }

    private fun report(error: Throwable) {
        AlertDialog.Builder(this)
            .setTitle("処理できませんでした")
            .setMessage(error.localizedMessage ?: "素材を確認して、もう一度お試しください。")
            .setPositiveButton("閉じる", null)
            .show()
    }

    private fun clear() {
        detectPickedPhoto = false
        uri?.let {
            runCatching {
                contentResolver.releasePersistableUriPermission(
                    it,
                    Intent.FLAG_GRANT_READ_URI_PERMISSION,
                )
            }
        }
        val previous = jobs.request()?.uri
        jobs.prefs.edit().remove("request").apply()
        SharedMedia.removeIfUnused(this, previous)
        uri = null
        sourceSignature = null
        sample = false
        boxes = emptyList()
        kinds = emptyList()
        selection = -1
        photo = null
        originalPhotoSize = null
        lastOutput = null
        status = ""
        home()
    }

    private fun leave() {
        if (busy) return
        if (boxes.isEmpty()) clear()
        else
            AlertDialog.Builder(this)
                .setTitle("編集を閉じますか？")
                .setMessage("この素材の編集枠を消して、素材選択に戻ります。")
                .setNegativeButton("編集に戻る", null)
                .setPositiveButton("閉じる") { _, _ -> clear() }
                .show()
    }

    @Deprecated("Platform back")
    override fun onBackPressed() {
        if (photo != null) leave() else super.onBackPressed()
    }

    override fun onDestroy() {
        canvas?.dispose()
        work.shutdown()
        super.onDestroy()
    }
}
