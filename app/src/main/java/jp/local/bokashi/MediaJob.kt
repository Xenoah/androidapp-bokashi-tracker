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

        val importing
            get() = activePhase == "share"

        val photoActive
            get() = activePhase == "photo" || activePhase == "photo_detect"

        @Volatile private var shareCancellation: android.os.CancellationSignal? = null
        private val cancel = AtomicBoolean()

        @Synchronized
        internal fun startShare(ctx: Context, input: SharedMedia.Input, id: java.util.UUID) {
            if (active) throw SharedMedia.InputError("別の素材を処理中です。完了後にもう一度共有してください。")
            val transfer = SharedTransfer(ctx)
            transfer.begin(id)
            val service =
                Intent(ctx, MediaJob::class.java)
                    .setAction("share")
                    .setDataAndType(input.uri, input.declaredType)
                    .putExtra("share_id", id.toString())
                    .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            // The service keeps the sender's read grant when the chooser activity leaves.
            service.clipData = android.content.ClipData.newRawUri("共有された素材", input.uri)
            activePhase = "share"
            cancel.set(false)
            shareCancellation = android.os.CancellationSignal()
            try {
                ctx.startForegroundService(service)
            } catch (e: Exception) {
                shareCancellation = null
                activePhase = null
                transfer.finish(JobState("error", "取り込みを開始できません。もう一度共有してください。"))
                throw e
            }
        }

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
            shareCancellation?.cancel()
        }
    }

    private val worker = Executors.newSingleThreadExecutor()
    @Volatile private lateinit var store: JobStorage
    private var sharedId: String? = null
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
                if (sharedId != null) SharedTransfer(this).launcherIntent()
                else
                    Intent(
                            this,
                            if (isPhoto) MainActivity::class.java else VideoActivity::class.java,
                        )
                        .putExtra("restore_photo", isPhoto)
                        .addFlags(
                            Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                        ),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(R.drawable.ic_notification_mosaic)
            .setContentTitle("ぼかし手帖")
            .setContentIntent(open)
            .setContentText(s.message)
            .setOnlyAlertOnce(true)
            .setOngoing(ongoing)
            .apply {
                if (ongoing) {
                    setProgress(100, s.percent, s.phase == "queued" || s.percent < 0)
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
        val requested = intent?.action
        if (requested == "cancel") {
            interrupt()
            if (!working) stopSelf()
            return START_NOT_STICKY
        }
        if (working) return START_NOT_STICKY
        if (requested !in setOf("analysis", "export", "photo", "photo_detect", "share")) {
            stopSelf()
            return START_NOT_STICKY
        }
        isPhoto = requested == "photo" || requested == "photo_detect"
        sharedId = if (requested == "share") intent?.getStringExtra("share_id") else null
        store =
            if (requested == "share") SharedTransfer(this)
            else if (isPhoto) PhotoStore(this) else VideoStore(this)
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
            shareCancellation = null
            activePhase = null
            store.state(JobState("error", "バックグラウンド処理を開始できませんでした。画面を開いて再実行してください。"))
            stopSelf()
            return START_NOT_STICKY
        }
        activePhase = requested
        working = true
        worker.execute {
            val result =
                try {
                    val mode =
                        if (requested == "share") importShared(requireNotNull(intent))
                        else requireNotNull(requested)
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
                                    p.turnHeads,
                                )
                            check()
                            video.writePlan(p, plan)
                            JobState("ready", "解析完了。要確認 ${video.correctedPlan(p, plan).ranges.size}区間。", 100)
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
                } catch (e: android.os.OperationCanceledException) {
                    JobState("cancelled", "取り込みをキャンセルしました。")
                } catch (e: Exception) {
                    if (cancel.get()) JobState("cancelled", "処理をキャンセルしました。")
                    else
                        JobState(
                            "error",
                            if (store is SharedTransfer) SharedMedia.errorMessage(e)
                            else e.localizedMessage ?: "処理できませんでした。",
                        )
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
                shareCancellation = null
                working = false
                stopForeground(STOP_FOREGROUND_REMOVE)
                manager.notify(ID + 1, notification(finished, false))
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }

    private fun importShared(intent: Intent): String {
        val transfer = store as SharedTransfer
        val token = java.util.UUID.fromString(requireNotNull(sharedId))
        require(token.toString() == transfer.id)
        val signal =
            shareCancellation ?: android.os.CancellationSignal().also { shareCancellation = it }
        if (cancel.get()) signal.cancel()
        val input = SharedMedia.Input(requireNotNull(intent.data), intent.type)
        val copy =
            try {
                var lastUpdate = 0L
                SharedMedia.copy(this, input, token, signal) { bytes, total ->
                    keepCpuAwake()
                    val now = SystemClock.elapsedRealtime()
                    if (now - lastUpdate >= 400 || bytes == total) {
                        lastUpdate = now
                        val percent = if (total > 0) (100.0 * bytes / total).toInt().coerceIn(0, 100) else -1
                        val amount = if (percent >= 0) "$percent%" else "${bytes / 1024 / 1024} MiB"
                        val state = JobState("share", "共有された素材を読み込み中　$amount", percent)
                        transfer.state(state)
                        manager.notify(ID, notification(state, true))
                    }
                }
            } catch (_: OutOfMemoryError) {
                throw SharedMedia.InputError("この端末では素材が大きすぎます。サイズを小さくして共有してください。")
            }
        try {
            signal.throwIfCanceled()
            val target = if (copy.video) VideoStore(this) else PhotoStore(this)
            target.recover()
            target.requireOutputSlot()
            val phase =
                if (target is VideoStore) {
                    target.create(copy.uri, false).copy(faces = true).let(target::save)
                    "analysis"
                } else {
                    (target as PhotoStore).prepare(
                        copy.uri,
                        emptyList(),
                        5,
                        faces = true,
                        people = true,
                        signature = copy.photoSignature,
                    )
                    "photo_detect"
                }
            isPhoto = !copy.video
            store = target
            target.state(JobState(phase, "端末内で解析を開始しています…"))
            activePhase = phase
            transfer.ready(copy.video)
            return phase
        } finally {
            shareCancellation = null
            SharedMedia.removeIfUnused(this, copy.uri)
        }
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
