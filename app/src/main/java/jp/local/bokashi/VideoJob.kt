package jp.local.bokashi

import android.app.*
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import java.util.concurrent.CancellationException
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

class VideoJob:Service() {
    companion object {
        private const val CHANNEL="local_processing"
        private const val ID=71
        @Volatile var active=false
            private set
        private val cancel=AtomicBoolean()
        fun start(ctx:Context,phase:String) {
            if(active) return
            require(phase=="analysis" || phase=="export")
            active=true;cancel.set(false)
            val store=VideoStore(ctx)
            store.state(JobState("queued","開始しています…"))
            try { ctx.startForegroundService(Intent(ctx,VideoJob::class.java).setAction(phase)) }
            catch(e:Exception) { active=false;store.state(JobState("error","処理を開始できませんでした。"));throw e }
        }
        fun interrupt() { cancel.set(true) }
    }
    private val worker=Executors.newSingleThreadExecutor()
    private val store by lazy { VideoStore(this) }
    private var working=false
    private val manager by lazy { getSystemService(NotificationManager::class.java) }
    private fun notification(s:JobState,ongoing:Boolean):Notification {
        val open=PendingIntent.getActivity(this,0,Intent(this,VideoActivity::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_app).setContentTitle("ぼかし手帖")
            .setContentIntent(open).setContentText(s.message).setOnlyAlertOnce(true).setOngoing(ongoing)
            .apply {
                if(ongoing) {
                    setProgress(100,s.percent,s.phase=="queued")
                    val stop=PendingIntent.getService(this@VideoJob,1,Intent(this@VideoJob,VideoJob::class.java).setAction("cancel"),PendingIntent.FLAG_IMMUTABLE)
                    addAction(Notification.Action.Builder(null,"キャンセル",stop).build())
                } else setAutoCancel(true)
            }.build()
    }
    override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int {
        val mode=intent?.action
        if(mode=="cancel") { interrupt();if(!working) stopSelf();return START_NOT_STICKY }
        if(working) return START_NOT_STICKY
        if(mode!="analysis" && mode!="export") { stopSelf();return START_NOT_STICKY }
        manager.createNotificationChannel(NotificationChannel(CHANNEL,"解析と書き出し",NotificationManager.IMPORTANCE_LOW))
        try {
            val type=if(Build.VERSION.SDK_INT>=35) ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROCESSING else ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            startForeground(ID,notification(store.state(),true),type)
        } catch(e:Exception) {
            active=false;store.state(JobState("error","バックグラウンド処理を開始できませんでした。画面を開いて再実行してください。"))
            stopSelf();return START_NOT_STICKY
        }
        active=true;working=true
        worker.execute {
            val result=try {
                val p=requireNotNull(store.project())
                val label=if(mode=="analysis") "動画を解析中" else "動画を書き出し中"
                store.state(JobState(mode,label))
                val info=Clips.inspect(this,p.uri)
                var last=0L
                val check={ if(cancel.get()) throw CancellationException() }
                val progress:Progress={ n,total ->
                    val now=SystemClock.elapsedRealtime()
                    if(now-last>400 || n==total) {
                        last=now
                        val s=JobState(mode,"$label　$n / ${total}フレーム",n*100/total)
                        store.state(s);manager.notify(ID,notification(s,true))
                    }
                }
                if(mode=="analysis") {
                    val plan=MovieCodec.analyze(this,p.uri,info,p.anchors,p.faces,p.people,check,progress)
                    check();store.writePlan(p,plan)
                    JobState("ready","解析完了。要確認 ${plan.ranges.size}区間。",100)
                } else {
                    val plan=requireNotNull(store.plan(p)) { "動画を再解析してください。" }
                    val out=MovieCodec.export(this,p.uri,info,plan,p.strength,p.coverGaps,store::pending,check,progress)
                    JobState("done","「Movies/Bokashi」に動画を保存しました。",100,out.toString())
                }
            } catch(e:CancellationException) { JobState("cancelled","キャンセルしました。保存済みの枠から再実行できます。") }
            catch(e:Exception) { JobState("error",e.localizedMessage ?: "処理できませんでした。") }
            android.os.Handler(mainLooper).post {
                store.state(result);active=false;working=false
                stopForeground(STOP_FOREGROUND_REMOVE)
                manager.notify(ID+1,notification(result,false))
                stopSelf()
            }
        }
        return START_NOT_STICKY
    }
    override fun onTimeout(startId:Int,fgsType:Int) {
        interrupt();store.state(JobState("interrupted","Androidの処理時間上限に達しました。画面から再実行してください。"))
        stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()
    }
    override fun onDestroy() { worker.shutdown();super.onDestroy() }
    override fun onBind(intent:Intent?):IBinder?=null
}
