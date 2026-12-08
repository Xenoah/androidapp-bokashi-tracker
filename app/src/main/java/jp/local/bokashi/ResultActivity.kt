package jp.local.bokashi

import android.net.Uri
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.WindowManager
import android.widget.*
import java.util.concurrent.Executors

/** Opens the published MediaStore item in this app, including its encoded audio. */
class ResultActivity : StudioActivity() {
    private val work = Executors.newSingleThreadExecutor()
    private val handler = Handler(Looper.getMainLooper())
    private var video: VideoView? = null
    private lateinit var status: TextView
    private var play: Button? = null
    private var timeline: SeekBar? = null
    private var position = 0
    private var duration = 0
    private var ready = false
    private var visible = false
    private var wantsPlayback = true
    private var ended = false
    private val tick =
        object : Runnable {
            override fun run() {
                if (ready && !ended) position = video?.currentPosition ?: position
                updateTime()
                handler.postDelayed(this, 200)
            }
        }

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        if (!intent.getBooleanExtra("sample", false))
            window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val uri =
            intent.data
                ?: run {
                    finish()
                    return
                }
        val isVideo = intent.type == "video/mp4"
        page("書き出し結果")
        add(text(if (isVideo) "保存した動画" else "保存した写真", 25, ink, true), top = 14)
        status = text("読み込んでいます…", 15, muted)
        if (isVideo) {
            position = state?.getInt("position") ?: 0
            wantsPlayback = state?.getBoolean("play", true) ?: true
            ended = state?.getBoolean("ended", false) ?: false
            showVideo(uri)
        } else {
            val photo =
                ImageView(this).apply {
                    scaleType = ImageView.ScaleType.FIT_CENTER
                    background = backdrop(ink, 12)
                    contentDescription = "保存した写真のプレビュー"
                }
            add(photo, 330, 12)
            add(status, top = 10)
            val dimensions = text("", 14, muted).apply { visibility = android.view.View.GONE }
            add(dimensions, top = 4)
            work.execute {
                var size: PhotoSize? = null
                val decoded = runCatching {
                    Pictures.decode(this, uri, true, onSourceSize = { size = it })
                }
                runOnUiThread {
                    if (isDestroyed) {
                        decoded.getOrNull()?.recycle()
                        return@runOnUiThread
                    }
                    decoded
                        .onSuccess {
                            photo.setImageBitmap(it)
                            status.setText(R.string.saved_photo_folder)
                            size?.let { measured ->
                                dimensions.text =
                                    getString(
                                        R.string.saved_photo_size,
                                        measured.width,
                                        measured.height,
                                    )
                                dimensions.visibility = android.view.View.VISIBLE
                            }
                        }
                        .onFailure { status.text = "写真を開けませんでした。保存先を確認してください。" }
                }
            }
        }
        add(button("編集に戻る") { finish() }, 48, 12)
    }

    private fun showVideo(uri: Uri) {
        val view = VideoView(this)
        video = view
        view.contentDescription = "書き出した動画のプレーヤー"
        val panel =
            FrameLayout(this).apply {
                background = backdrop(ink, 12)
                clipToOutline = true
                addView(view, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            }
        add(panel, 270, 12)
        add(status, top = 10)
        timeline =
            SeekBar(this).also { seek ->
                seek.contentDescription = "保存した動画の再生位置"
                seek.isEnabled = false
                seek.setOnSeekBarChangeListener(
                    object : SeekBar.OnSeekBarChangeListener {
                        override fun onStartTrackingTouch(s: SeekBar) {}

                        override fun onProgressChanged(s: SeekBar, p: Int, user: Boolean) {
                            if (user && ready) {
                                ended = false
                                position = p
                                view.seekTo(p)
                            }
                        }

                        override fun onStopTrackingTouch(s: SeekBar) {}
                    }
                )
                add(seek, 44, 6)
            }
        play =
            button("再生", true) {
                    if (ready) {
                        if (wantsPlayback) view.pause()
                        else {
                            if (ended) {
                                position = 0
                                view.seekTo(0)
                            }
                            view.start()
                        }
                        ended = false
                        wantsPlayback = !wantsPlayback
                        updateTime()
                    }
                }
                .also {
                    it.isEnabled = false
                    add(it, 48, 8)
                }
        add(text("保存先　Movies/Bokashi", 14, muted), top = 8)
        view.setOnPreparedListener { player ->
            ready = true
            duration = player.duration.coerceAtLeast(1)
            timeline?.max = duration
            timeline?.isEnabled = true
            play?.isEnabled = true
            view.seekTo(if (ended) duration - 1 else position.coerceIn(0, duration - 1))
            if (visible && wantsPlayback && !ended) view.start()
            updateTime()
        }
        view.setOnCompletionListener {
            ended = true
            position = duration
            wantsPlayback = false
            updateTime()
        }
        view.setOnErrorListener { _, _, _ ->
            ready = false
            wantsPlayback = false
            timeline?.isEnabled = false
            play?.isEnabled = false
            status.text = "この動画を再生できませんでした。保存先を確認してください。"
            true
        }
        view.setVideoURI(uri)
    }

    private fun updateTime() {
        if (!ready) return
        fun time(ms: Int) = "%d:%02d".format(ms / 60_000, ms / 1_000 % 60)
        status.text = getString(R.string.player_time, time(position), time(duration))
        play?.text =
            when {
                ended -> "最初から再生"
                wantsPlayback -> "一時停止"
                else -> "再生"
            }
        timeline?.let { if (!it.isPressed) it.progress = position }
    }

    override fun onResume() {
        super.onResume()
        visible = true
        if (video != null) {
            if (ready && wantsPlayback && !ended) video?.start()
            handler.post(tick)
        }
    }

    override fun onPause() {
        visible = false
        handler.removeCallbacks(tick)
        if (ready && !ended) {
            position = video?.currentPosition ?: position
            video?.pause()
        }
        super.onPause()
    }

    override fun onSaveInstanceState(out: Bundle) {
        super.onSaveInstanceState(out)
        out.putInt("position", position)
        out.putBoolean("play", wantsPlayback)
        out.putBoolean("ended", ended)
    }

    override fun onDestroy() {
        handler.removeCallbacks(tick)
        video?.stopPlayback()
        work.shutdown()
        super.onDestroy()
    }
}
