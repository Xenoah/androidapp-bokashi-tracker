package jp.local.bokashi

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.os.SystemClock
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class MediaJob : Service() {
    companion object {
        private const val CHANNEL = "local_processing"
        private const val ID = 71
        // Renew only while the worker is making progress or checking cancellation.
        private const val CPU_LEASE_MS = 20 * 60 * 1000L
        @Volatile private var activePhase: String? = null
        val active
            get() = activePhase != null

        val videoActive
            get() = activePhase == "analysis" || activePhase == "export"

        private val cancel = AtomicBoolean()

        @Synchronized
        fun start(ctx: Context, phase: String) {
            check(!active) { "ほかの素材を処理しています。処理が終わってから実行してください。" }
            require(phase in listOf("analysis", "export", "photo", "photo_detect"))
            val store =
                if (phase == "photo" || phase == "photo_detect") PhotoStore(ctx)
                else VideoStore(ctx)
            store.recover()
            if (phase == "export" || phase == "photo") store.requireOutputSlot()
            activePhase = phase
            cancel.set(false)
            store.state(JobState("queued", "開始しています…"))
            try {
                ctx.startForegroundService(Intent(ctx, MediaJob::class.java).setAction(phase))
            } catch (e: Exception) {
                activePhase = null
                store.state(JobState("error", "処理を開始できませんでした。"))
                throw e
            }
        }

        fun interrupt() {
            cancel.set(true)
        }
    }

    private val worker = Executors.newSingleThreadExecutor()
    private lateinit var store: JobStorage
    private var isPhoto = false
    private var timedOut = false
    private var working = false
    private var wakeLock: PowerManager.WakeLock? = null
    private var renewAt = 0L

    @Synchronized
    private fun keepCpuAwake() {
        val lock = wakeLock ?: return
        val now = SystemClock.elapsedRealtime()
        if (now >= renewAt) {
            lock.acquire(CPU_LEASE_MS)
            renewAt = now + CPU_LEASE_MS / 2
        }
    }

    @Synchronized
    private fun releaseCpu() {
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
    }

    private val manager by lazy { getSystemService(NotificationManager::class.java) }

    private fun notification(s: JobState, ongoing: Boolean): Notification {
        val open =
            PendingIntent.getActivity(
                this,
                0,
                Intent(this, if (isPhoto) MainActivity::class.java else VideoActivity::class.java)
                    .putExtra("restore_photo", isPhoto)
                    .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_app)
            .setContentTitle("ぼかし手帖")
            .setContentIntent(open)
            .setContentText(s.message)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .apply {
                if (ongoing) {
                    setProgress(100, s.percent, s.phase == "queued")
                    val stop =
                        PendingIntent.getService(
                            this@MediaJob,
                            1,
                            Intent(this@MediaJob, MediaJob::class.java).setAction("cancel"),
                            PendingIntent.FLAG_IMMUTABLE,
                        )
                    addAction(Notification.Action.Builder(null, "キャンセル", stop).build())
                } else setAutoCancel(true)
            }
            .build()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val mode = intent?.action
        if (mode == "cancel") {
            interrupt()
            if (!working) stopSelf()
            return START_NOT_STICKY
        }
        if (working) return START_NOT_STICKY
        if (mode != "analysis" && mode != "export" && mode != "photo" && mode != "photo_detect") {
            stopSelf()
            return START_NOT_STICKY
        }
        isPhoto = mode == "photo" || mode == "photo_detect"
        store = if (isPhoto) PhotoStore(this) else VideoStore(this)
        manager.createNotificationChannel(
            NotificationChannel(CHANNEL, "解析と書き出し", NotificationManager.IMPORTANCE_LOW)
        )
        try {
            val type =
                if (Build.VERSION.SDK_INT >= 35)
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING
                else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            startForeground(ID, notification(store.state(), true), type)
            wakeLock =
                getSystemService(PowerManager::class.java)
                    .newWakeLock(
                        PowerManager.PARTIAL_WAKE_LOCK,
                        "jp.local.bokashi:media_processing",
                    )
                    .apply { setReferenceCounted(false) }
            renewAt = 0L
            keepCpuAwake()
        } catch (e: Exception) {
            releaseCpu()
            activePhase = null
            store.state(JobState("error", "バックグラウンド処理を開始できませんでした。画面を開いて再実行してください。"))
            stopSelf()
            return START_NOT_STICKY
        }
        activePhase = mode
        working = true
        worker.execute {
            val result =
                try {
                    val label =
                        when (mode) {
                            "photo" -> "写真を書き出し中"
                            "photo_detect" -> "顔・全身を検出中"
                            "analysis" -> "動画を解析中"
                            else -> "動画を書き出し中"
                        }
                    store.state(JobState(mode, label))
                    var last = 0L
                    val check = {
                        if (cancel.get()) throw CancellationException()
                        keepCpuAwake()
                    }
                    val progress: Progress = { n, total ->
                        check()
                        val now = SystemClock.elapsedRealtime()
                        if (now - last > 400 || n == total) {
                            last = now
                            val s =
                                JobState(
                                    mode,
                                    if (isPhoto) "$label　${n*100/total}%"
                                    else "$label　$n / ${total}フレーム",
                                    n * 100 / total,
                                )
                            store.state(s)
                            manager.notify(ID, notification(s, true))
                        }
                    }
                    if (mode == "photo_detect") (store as PhotoStore).detect(check, progress)
                    else if (isPhoto) {
                        val output = (store as PhotoStore).export(check, progress)
                        JobState("done", "「Pictures/Bokashi」に写真を保存しました。", 100, output.toString())
                    } else {
                        val video = store as VideoStore
                        val p = requireNotNull(video.project())
                        val info = Clips.inspect(this, p.uri)
                        if (mode == "analysis") {
                            val plan =
                                MovieCodec.analyze(
                                    this,
                                    p.uri,
                                    info,
                                    p.anchors,
                                    p.faces,
                                    p.people,
                                    check,
                                    progress,
                                    p.smart,
                                    p.detail,
                                    p.confirmedEntries,
                                    p.minimumFaces,
                                    p.minimumPeople,
                                    p.entrySource,
                                )
                            check()
                            video.writePlan(p, plan)
                            JobState("ready", "解析完了。要確認 ${plan.ranges.size}区間。", 100)
                        } else {
                            val plan = requireNotNull(video.plan(p)) { "動画を再解析してください。" }
                            require(p.uncheckedAutomaticStart(plan) == null) {
                                "自動検出を始めたコマの範囲を確認してください。"
                            }
                            val out =
                                MovieCodec.export(
                                    this,
                                    p.uri,
                                    info,
                                    plan,
                                    p.strength,
                                    p.coverGaps,
                                    store::pending,
                                    check,
                                    progress,
                                )
                            JobState("done", "「Movies/Bokashi」に動画を保存しました。", 100, out.toString())
                        }
                    }
                } catch (e: CancellationException) {
                    JobState("cancelled", "キャンセルしました。保存済みの枠から再実行できます。")
                } catch (e: Exception) {
                    JobState("error", e.localizedMessage ?: "処理できませんでした。")
                } finally {
                    releaseCpu()
                }
            android.os.Handler(mainLooper).post {
                val finished =
                    if (timedOut && result.phase != "done")
                        JobState("interrupted", "Androidの処理時間上限に達しました。画面から再実行してください。")
                    else result
                store.finish(finished)
                activePhase = null
                working = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                manager.notify(ID + 1, notification(finished, false))
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    override fun onTimeout(startId: Int, fgsType: Int) {
        timedOut = true
        interrupt()
        releaseCpu()
        store.state(JobState("interrupted", "Androidの処理時間上限に達しました。画面から再実行してください。"))
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        if (working) interrupt()
        releaseCpu()
        worker.shutdown()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null
}
